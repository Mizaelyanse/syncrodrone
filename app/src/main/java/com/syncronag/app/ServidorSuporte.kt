package com.syncronag.app

import org.json.JSONArray
import org.json.JSONObject

/*
 * Painel do suporte SYNCRONAG: os clientes são cadastrados e controlados por nós.
 * Nada é apagado: "excluir" um cliente encerra o acesso e guarda tudo (auditoria).
 */

/** Clientes (todas as empresas menos a própria SYNCRONAG), os excluídos no fim. */
fun Servidor.clientes(): List<Empresa> {
    val o = JSONObject(dados.texto(K_EMPRESAS) ?: "{}")
    return o.keys().asSequence().filter { it != EMPRESA_SUPORTE }.mapNotNull { empresa(it) }
        .sortedWith(compareBy<Empresa> { it.excluida }.thenBy { it.nome.lowercase() }).toList()
}

/** Busca por nome ou CNPJ (só os números). */
fun filtrarClientes(lista: List<Empresa>, busca: String): List<Empresa> {
    val b = normalizar(busca)
    val numeros = busca.filter { it.isDigit() }
    if (b.isEmpty() && numeros.isEmpty()) return lista
    return lista.filter { e ->
        (b.isNotEmpty() && normalizar(e.nome).contains(b)) || (numeros.length >= 3 && e.cnpj.filter { it.isDigit() }.contains(numeros))
    }
}

private fun Servidor.gravarEmpresa(e: Empresa) {
    val todas = JSONObject(dados.texto(K_EMPRESAS) ?: "{}")
    todas.put(
        e.codigo,
        JSONObject().put("nome", e.nome).put("ativa", e.ativa).put("cnpj", e.cnpj).put("responsavel", e.responsavel)
            .put("cargo", e.cargo).put("telefone", e.telefone).put("email", e.email).put("observacoes", e.observacoes)
            .put("excluida", e.excluida),
    )
    dados.gravar(K_EMPRESAS to todas.toString())
}

/** Registra na auditoria DO CLIENTE (ele vê o que o suporte fez na empresa dele). */
private fun Servidor.auditarCliente(s: Sessao, codigo: String, acao: String) =
    auditar(codigo, s.nome, s.papel.rotulo, acao)

/** Suporte corrige os dados do cliente (nome, CNPJ, responsável, contatos). */
fun Servidor.salvarCliente(s: Sessao, e: Empresa) {
    exigeSuporte(s)
    val atual = empresa(e.codigo) ?: throw ErroServidor("Cliente não encontrado.")
    if (e.nome.trim().length < 3) throw ErroServidor("O nome da empresa precisa ter pelo menos 3 letras.")
    val cnpj = e.cnpj.filter { it.isDigit() }
    if (cnpj.isNotEmpty() && !cnpjValido(cnpj)) throw ErroServidor("CNPJ inválido.")
    val novo = atual.copy(
        nome = e.nome.trim(), cnpj = if (cnpj.isEmpty()) "" else formatarCnpj(cnpj), responsavel = e.responsavel.trim(),
        cargo = e.cargo.trim(), telefone = e.telefone.trim(), email = e.email.trim(), observacoes = e.observacoes.trim(),
    )
    gravarEmpresa(novo)
    auditarCliente(s, e.codigo, "Suporte atualizou os dados da empresa")
}

/** Bloqueia (ninguém da empresa entra) ou libera de novo. */
fun Servidor.bloquearCliente(s: Sessao, codigo: String, bloquear: Boolean) {
    exigeSuporte(s)
    val e = empresa(codigo) ?: throw ErroServidor("Cliente não encontrado.")
    gravarEmpresa(e.copy(ativa = !bloquear))
    auditarCliente(s, codigo, if (bloquear) "Suporte bloqueou o acesso da empresa" else "Suporte liberou o acesso da empresa")
}

/** "Excluir": encerra o acesso de vez. Os dados ficam guardados (auditoria, defesa legal). */
fun Servidor.excluirCliente(s: Sessao, codigo: String) {
    exigeSuporte(s)
    val e = empresa(codigo) ?: throw ErroServidor("Cliente não encontrado.")
    gravarEmpresa(e.copy(ativa = false, excluida = true))
    auditarCliente(s, codigo, "Suporte encerrou o contrato da empresa (acesso excluído; dados guardados)")
}

/** Mensagem do suporte que aparece nos avisos (e notificação) do ADM da empresa. */
fun Servidor.notificarCliente(s: Sessao, codigo: String, titulo: String, texto: String) {
    exigeSuporte(s)
    if (titulo.isBlank() || texto.isBlank()) throw ErroServidor("Escreva o título e a mensagem.")
    novoAviso(codigo, 0, "SYNCRONAG: ${titulo.trim()}", texto.trim(), CategoriaAviso.SYNCRONAG)
    auditarCliente(s, codigo, "Suporte enviou o aviso \"${titulo.trim()}\"")
}

/** Suporte cria ADM ou técnico em qualquer cliente (pela função do servidor). */
fun Servidor.criarUsuarioCliente(
    s: Sessao, codigo: String, papel: Papel, nome: String, login: String, senha: String,
    unidadeId: String, permissoes: Set<String>,
) {
    exigeSuporte(s)
    val r = remoto ?: throw ErroServidor("Disponível só com o servidor.")
    r.funcao("criar_usuario", JSONObject().put("empresa", codigo).put("papel", papel.name).put("nome", nome.trim())
        .put("login", normalizar(login)).put("senha", senha).put("unidade", unidadeId)
        .put("permissoes", JSONObject().apply { Permissao.todas.forEach { put(it, it in permissoes) } }))
    atualizarDaNuvem(s)
}

/** Caixinhas do ADM (o que ele pode fazer no app). */
fun Servidor.definirPermissoes(s: Sessao, codigo: String, usuarioId: String, permissoes: Set<String>) {
    exigeSuporte(s)
    val lista = usuarios(codigo)
    val u = lista.firstOrNull { it.id == usuarioId } ?: throw ErroServidor("Usuário não encontrado.")
    if (u.papel != Papel.ADM) throw ErroServidor("Permissões são só para administradores.")
    salvarUsuarios(codigo, lista.map { if (it.id == usuarioId) it.copy(permissoes = permissoes) else it })
    auditarCliente(s, codigo, "Suporte alterou as permissões de ${u.nome}: " +
        Permissao.entries.filter { it.chave in permissoes }.joinToString { it.rotulo }.ifEmpty { "nenhuma" })
}

/** Senha nova para qualquer pessoa do cliente (também destrava). */
fun Servidor.novaSenhaUsuario(s: Sessao, codigo: String, usuarioId: String, senha: String) {
    exigeSuporte(s)
    validaSenha(senha)
    val r = remoto ?: throw ErroServidor("Disponível só com o servidor.")
    r.funcao("nova_senha", JSONObject().put("usuario", usuarioId).put("senha", senha))
    atualizarDaNuvem(s)
}

/** Bloqueia/libera uma pessoa do cliente (ADM ou técnico) e destrava a senha. */
fun Servidor.bloquearUsuario(s: Sessao, codigo: String, usuarioId: String, bloquear: Boolean) {
    exigeSuporte(s)
    val lista = usuarios(codigo)
    val u = lista.firstOrNull { it.id == usuarioId } ?: throw ErroServidor("Usuário não encontrado.")
    salvarUsuarios(codigo, lista.map { if (it.id == usuarioId) it.copy(ativo = !bloquear, falhas = 0, esperaAte = 0, travado = false) else it })
    auditarCliente(s, codigo, (if (bloquear) "Suporte bloqueou " else "Suporte liberou ") + u.nome)
}

/** Liga/desliga um plugin direto para o cliente (sem esperar pedido). */
fun Servidor.definirPluginCliente(s: Sessao, codigo: String, plugin: String, ativo: Boolean) {
    exigeSuporte(s)
    val nome = PLUGINS.firstOrNull { it.id == plugin }?.nome ?: plugin
    definirStatusPlugin(codigo, plugin, if (ativo) StatusPlugin.Ativo else StatusPlugin.Disponivel)
    novoAviso(codigo, 0, if (ativo) "Plugin liberado: $nome" else "Plugin desligado: $nome",
        if (ativo) "A SYNCRONAG liberou o plugin. O menu já está disponível." else "Fale com a SYNCRONAG para saber mais.",
        CategoriaAviso.SYNCRONAG)
    auditarCliente(s, codigo, (if (ativo) "Suporte liberou o plugin " else "Suporte desligou o plugin ") + nome)
}

/** Auditoria de um cliente (só leitura). */
fun Servidor.auditoriaDe(s: Sessao, codigo: String): List<RegistroAuditoria> {
    exigeSuporte(s)
    val arr = JSONArray(dados.texto(K_AUDITORIA + codigo) ?: "[]")
    return (0 until arr.length()).map {
        val o = arr.getJSONObject(it)
        RegistroAuditoria(o.optLong("em"), o.optString("por"), o.optString("papel"), o.getString("acao"), o.optInt("os"))
    }.reversed()
}

// ---------- CNPJ ----------

fun cnpjValido(cnpj: String): Boolean {
    val d = cnpj.filter { it.isDigit() }.map { it - '0' }
    if (d.size != 14 || d.all { it == d[0] }) return false
    fun dv(n: Int): Int {
        val pesos = if (n == 12) listOf(5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2) else listOf(6, 5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2)
        val r = (0 until n).sumOf { d[it] * pesos[it] } % 11
        return if (r < 2) 0 else 11 - r
    }
    return dv(12) == d[12] && dv(13) == d[13]
}

fun formatarCnpj(cnpj: String): String {
    val n = cnpj.filter { it.isDigit() }
    return if (n.length != 14) cnpj else "${n.substring(0, 2)}.${n.substring(2, 5)}.${n.substring(5, 8)}/${n.substring(8, 12)}-${n.substring(12)}"
}
