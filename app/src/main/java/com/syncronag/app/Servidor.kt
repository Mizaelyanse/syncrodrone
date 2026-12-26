package com.syncronag.app

import android.content.Context
import org.json.JSONObject

/**
 * "Servidor" do app: todas as regras (quem pode o quê, o que é obrigatório,
 * alertas, estoque, financeiro). As telas só chamam estas funções.
 *
 * Os dados ficam no [Armazenamento]. Hoje é o celular (modo de teste); no
 * Firebase, troca-se o armazenamento e as regras continuam as mesmas. Cada
 * assunto fica no seu arquivo: ServidorEquipe, ServidorOrdens, ServidorAvisos,
 * ServidorPlugins, ServidorEstoque, ServidorFinanceiro (e JsonOrdens).
 *
 * Organização dos dados (igual à do banco na nuvem):
 *   empresas/{codigo}                 nome, ativa
 *   empresas/{codigo}/usuarios/{id}   login, nome, papel, unidade, senha (hash)
 *   empresas/{codigo}/ordens/{numero} dados da OS
 * Cada empresa só enxerga a própria pasta.
 */
class Servidor(
    internal val dados: Armazenamento,
    /** Modo de teste: cria os dados de exemplo (null = começa vazio, usado nos testes). */
    semearExemplos: (Servidor.() -> Unit)? = null,
    /** Servidor na nuvem (Supabase). Null = tudo só no celular (testes automáticos). */
    internal val remoto: Remoto? = null,
) {
    init {
        // Quando a estrutura dos dados muda, os dados de exemplo são recriados
        if (dados.inteiro(K_VERSAO, 0) < VERSAO_DADOS) {
            dados.limpar()
            semearExemplos?.invoke(this)
            dados.gravar(K_VERSAO to VERSAO_DADOS)
        }
    }

    companion object {
        @Volatile private var doApp: Servidor? = null

        /** Prints automáticos: usa um servidor de demonstração no lugar da nuvem. */
        internal fun usarNosTestes(s: Servidor) { doApp = s }

        /** O servidor do app: dados no Supabase, com cópia criptografada no celular. Um só para o app inteiro. */
        fun doApp(context: Context): Servidor = doApp ?: synchronized(this) {
            doApp ?: run {
                val ctx = context.applicationContext
                val remoto = NuvemSupabase(ctx)
                val nuvem = ArmazenamentoNuvem(ArmazenamentoCelular(ctx, "nuvem_cache"), remoto)
                nuvem.lerArquivo = { nome -> Fotos.bytes(ctx, nome) }
                Servidor(nuvem, null, remoto).also { s ->
                    doApp = s
                    // Foto que não está neste celular: baixa da pasta da empresa só quando for vista
                    Fotos.baixarDaNuvem = { nome -> s.sessaoAtual()?.empresa?.let { remoto.baixarArquivo("$it/$nome") } }
                }
            }
        }
    }
}

// ---------- Login e permissões ----------

fun Servidor.sessaoAtual(): Sessao? {
    val emp = dados.texto(S_EMPRESA) ?: return null
    val id = dados.texto(S_USUARIO) ?: return null
    val empresa = empresa(emp) ?: return null
    val u = usuarios(emp).firstOrNull { it.id == id } ?: return null
    if (!empresa.ativa || empresa.excluida || !u.ativo) return null
    return sessaoDe(empresa, u)
}

fun Servidor.entrar(empresaDigitada: String, loginDigitado: String, senha: String, codigo: String? = null): Sessao {
    if (empresaDigitada.isBlank() || loginDigitado.isBlank() || senha.isEmpty())
        throw ErroServidor("Preencha empresa, usuário e senha.")
    remoto?.let { return entrarNaNuvem(it, empresaDigitada, loginDigitado, senha, codigo) }
    val empresa = empresaPorNomeOuCodigo(empresaDigitada)
        ?: throw ErroServidor("Empresa não encontrada.")
    val u = usuarios(empresa.codigo).firstOrNull { it.login == normalizar(loginDigitado) && !it.excluido }
        ?: throw ErroServidor("Usuário ou senha incorretos.")
    verificarSenha(empresa.codigo, u.id, senha)?.let {
        auditar(empresa.codigo, u.nome, u.papel.rotulo, "Tentativa de entrar com senha errada ($it)")
        throw ErroServidor(it)
    }
    if (!empresa.ativa) throw ErroServidor("Acesso da empresa suspenso. Fale com o suporte SYNCRONAG.")
    if (!u.ativo) throw ErroServidor("Usuário bloqueado. Fale com o administrador da empresa.")
    dados.gravar(S_EMPRESA to empresa.codigo, S_USUARIO to u.id)
    return sessaoDe(empresa, u).also { auditar(it, "Entrou no app") }
}

fun Servidor.sair(forcar: Boolean = false) {
    if (remoto != null && !forcar) {
        // Alterações feitas sem internet ainda na fila: sair agora apagaria tudo
        runCatching { nuvem?.enviar() }
        val n = nuvem?.pendentes() ?: 0
        if (n > 0 && nuvem?.sessaoVencida != true) throw ErroServidor(
            (if (n == 1) "1 alteração ainda não foi enviada" else "$n alterações ainda não foram enviadas") +
                ". Conecte-se à internet antes de sair para não perder nada.",
        )
    }
    sessaoAtual()?.let { auditar(it, "Saiu do app") }
    dados.gravar(S_EMPRESA to null, S_USUARIO to null)
    remoto?.let {
        // Tenta subir o que falta; depois apaga a cópia local (nada da empresa fica no celular)
        runCatching { nuvem?.enviar() }
        it.sair()
        dados.limpar()
        dados.gravar(K_VERSAO to VERSAO_DADOS)
    }
}

internal fun Servidor.sessaoDe(e: Empresa, u: Usuario) =
    Sessao(e.codigo, e.nome, u.id, u.login, u.nome, u.papel, u.unidadeId, u.permissoes)

/** ADM com a caixinha liberada pelo suporte (o suporte pode tudo). */
internal fun Servidor.exigePermissao(s: Sessao, p: Permissao) {
    if (s.suporte) return
    exigeAdm(s)
    if (!s.pode(p)) throw ErroServidor("Sem permissão para isso (${p.rotulo}). Fale com o suporte SYNCRONAG.")
}

internal fun Servidor.exigeSuporte(s: Sessao) {
    if (!s.suporte) throw ErroServidor("Só o suporte SYNCRONAG pode fazer isso.")
}

internal fun Servidor.exigeAdm(s: Sessao) {
    if (!s.adm) throw ErroServidor("Só o administrador da empresa pode fazer isso.")
}

internal fun Servidor.agora() = System.currentTimeMillis()

internal fun Servidor.empresa(codigo: String): Empresa? {
    val o = JSONObject((dados.texto(K_EMPRESAS) ?: "{}")).optJSONObject(codigo) ?: return null
    return Empresa(
        codigo, o.getString("nome"), o.optBoolean("ativa", true), o.optString("cnpj"), o.optString("responsavel"),
        o.optString("cargo"), o.optString("telefone"), o.optString("email"), o.optString("observacoes"), o.optBoolean("excluida"),
    )
}
