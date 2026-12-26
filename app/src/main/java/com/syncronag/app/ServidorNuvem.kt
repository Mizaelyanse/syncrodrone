package com.syncronag.app

import org.json.JSONObject

/*
 * O que precisa do servidor de verdade (senha, criar login, número de OS) quando o app
 * está ligado ao Supabase. Tudo aqui faz rede: chamar FORA da thread da tela.
 */

internal val Servidor.nuvem get() = dados as? ArmazenamentoNuvem

/** Login pelo servidor (com o limite de tentativas lá) e depois baixa os dados da empresa. */
internal fun Servidor.entrarNaNuvem(r: Remoto, empresa: String, login: String, senha: String, codigo: String? = null): Sessao {
    val resp = r.entrar(empresa, login, senha, codigo)
    val perfil = resp.getJSONObject("perfil")
    val codigo = perfil.getString("empresa")
    val n = nuvem ?: throw ErroServidor("Armazenamento sem servidor.")
    if (!n.baixar(codigo, completo = true)) throw SemConexao("Sem conexão com o servidor. Verifique a internet.")
    val e = empresa(codigo) ?: throw ErroServidor("Empresa não encontrada.")
    val u = usuarios(codigo).firstOrNull { it.id == perfil.getString("id") } ?: throw ErroServidor("Usuário não encontrado.")
    dados.gravar(S_EMPRESA to codigo, S_USUARIO to u.id)
    return sessaoDe(e, u)
}

/** Traz do servidor o que os outros celulares fizeram. false = sem conexão agora. */
fun Servidor.atualizarDaNuvem(s: Sessao): Boolean = nuvem?.baixar(s.empresa) ?: true

/** Quantas alterações ainda não subiram (sem internet). */
fun Servidor.pendentesDeEnvio(): Int = nuvem?.pendentes() ?: 0

/** Suporte: cria a empresa cliente (com CNPJ e responsável), o login do ADM com as permissões e a primeira unidade. */
fun Servidor.criarEmpresa(
    s: Sessao, nomeEmpresa: String, unidade: String, nomeAdm: String, loginAdm: String, senhaAdm: String,
    cnpj: String = "", responsavel: String = "", cargo: String = "", telefone: String = "", email: String = "",
    permissoes: Set<String> = Permissao.todas,
) {
    if (!s.suporte) throw ErroServidor("Só o suporte SYNCRONAG cria empresas.")
    val n = cnpj.filter { it.isDigit() }
    if (n.isNotEmpty() && !cnpjValido(n)) throw ErroServidor("CNPJ inválido.")
    val r = remoto ?: throw ErroServidor("Disponível só com o servidor.")
    r.funcao("criar_empresa", JSONObject().put("empresa_nome", nomeEmpresa).put("unidade_nome", unidade)
        .put("nome", nomeAdm).put("login", loginAdm).put("senha", senhaAdm)
        .put("cnpj", if (n.isEmpty()) "" else formatarCnpj(n)).put("responsavel", responsavel).put("cargo", cargo)
        .put("telefone", telefone).put("email", email)
        .put("permissoes", JSONObject().apply { Permissao.todas.forEach { put(it, it in permissoes) } }))
    atualizarDaNuvem(s)
}

/** Empresas clientes (para o suporte). */
fun Servidor.empresasClientes(): List<Empresa> {
    val o = JSONObject(dados.texto(K_EMPRESAS) ?: "{}")
    return o.keys().asSequence().filter { it != EMPRESA_SUPORTE }.mapNotNull { empresa(it) }.sortedBy { it.nome.lowercase() }.toList()
}
