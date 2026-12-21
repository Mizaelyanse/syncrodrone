package com.syncronag.app

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/* Plugin Clientes e frota: cadastro de clientes com os equipamentos de cada um. */

fun Servidor.clientesAtivo(empresa: String) = pluginAtivo(empresa, PLUGIN_CLIENTES)
fun Servidor.fotosAtivo(empresa: String) = pluginAtivo(empresa, PLUGIN_FOTOS)

internal fun clienteJson(c: Cliente): JSONObject = JSONObject()
    .put("id", c.id).put("nome", c.nome).put("documento", c.documento).put("telefone", c.telefone)
    .put("email", c.email).put("endereco", c.endereco).put("obs", c.obs).put("ativo", c.ativo).put("criadoEm", c.criadoEm)
    .put("frota", JSONArray().apply {
        c.frota.forEach { put(JSONObject().put("id", it.id).put("modelo", it.modelo).put("serie", it.serie).put("ano", it.ano).put("obs", it.obs)) }
    })

internal fun clienteDe(o: JSONObject): Cliente {
    val f = o.optJSONArray("frota") ?: JSONArray()
    return Cliente(
        o.getString("id"), o.optString("nome"), o.optString("documento"), o.optString("telefone"), o.optString("email"),
        o.optString("endereco"), o.optString("obs"), o.optBoolean("ativo", true), o.optLong("criadoEm"),
        (0 until f.length()).map { f.getJSONObject(it) }.map {
            EquipamentoCliente(it.optString("id"), it.optString("modelo"), it.optString("serie"), it.optString("ano"), it.optString("obs"))
        },
    )
}

/** Clientes ativos da empresa, em ordem alfabética. */
fun Servidor.clientes(s: Sessao): List<Cliente> = todosClientes(s.empresa).filter { it.ativo }.sortedBy { it.nome.lowercase() }

private fun Servidor.todosClientes(empresa: String): List<Cliente> {
    val a = JSONArray(dados.texto(K_CLIENTES + empresa) ?: "[]")
    return (0 until a.length()).map { clienteDe(a.getJSONObject(it)) }
}

private fun Servidor.gravarClientes(empresa: String, l: List<Cliente>) {
    dados.gravar(K_CLIENTES + empresa to JSONArray(l.map { clienteJson(it) }).toString())
}

private fun exigeClientes(s: Sessao, servidor: Servidor) {
    if (!servidor.clientesAtivo(s.empresa)) throw ErroServidor("O plugin Clientes e frota não está ativo.")
}

private fun soDigitos(t: String) = t.filter { it.isDigit() }

/** Busca por nome, CPF/CNPJ, telefone ou frota / nº de série. */
fun filtrarClientesOficina(lista: List<Cliente>, busca: String): List<Cliente> {
    val b = normalizar(busca)
    val d = soDigitos(busca)
    if (b.isEmpty()) return lista
    return lista.filter { c ->
        normalizar(c.nome).contains(b) || (d.length >= 3 && (soDigitos(c.documento).contains(d) || soDigitos(c.telefone).contains(d))) ||
            c.frota.any { normalizar(it.serie).contains(b) || normalizar(it.modelo).contains(b) }
    }
}

/** Cria ou atualiza o cliente (dados de contato). Devolve o cliente salvo. */
fun Servidor.salvarClienteOficina(s: Sessao, c: Cliente): Cliente {
    exigeClientes(s, this)
    val nome = c.nome.trim()
    if (nome.length < 2) throw ErroServidor("Digite o nome do cliente.")
    val doc = soDigitos(c.documento)
    if (doc.isNotEmpty() && !(doc.length == 11 && cpfValido(doc)) && !(doc.length == 14 && cnpjValido(doc)))
        throw ErroServidor("CPF ou CNPJ inválido.")
    if (c.telefone.isNotBlank() && soDigitos(c.telefone).length < 10) throw ErroServidor("Informe o telefone com DDD.")
    val todos = todosClientes(s.empresa)
    val outros = todos.filter { it.id != c.id && it.ativo }
    if (doc.isNotEmpty() && outros.any { soDigitos(it.documento) == doc }) throw ErroServidor("Já existe um cliente com esse CPF/CNPJ.")
    if (outros.any { normalizar(it.nome) == normalizar(nome) }) throw ErroServidor("Já existe um cliente com esse nome.")
    val existente = todos.firstOrNull { it.id == c.id }
    val novo = c.copy(
        id = existente?.id ?: UUID.randomUUID().toString(), nome = nome,
        documento = when (doc.length) { 11 -> formatarCpf(doc); 14 -> formatarCnpj(doc); else -> "" },
        telefone = c.telefone.trim(), email = c.email.trim(), endereco = c.endereco.trim(), obs = c.obs.trim(),
        criadoEm = existente?.criadoEm ?: agora(), frota = existente?.frota ?: c.frota,
    )
    gravarClientes(s.empresa, if (existente == null) todos + novo else todos.map { if (it.id == novo.id) novo else it })
    auditar(s, (if (existente == null) "Cadastrou o cliente " else "Alterou os dados do cliente ") + nome)
    return novo
}

/** Adiciona (ou corrige) um equipamento na frota do cliente. A frota / nº de série não se repete na empresa. */
fun Servidor.salvarEquipamento(s: Sessao, clienteId: String, e: EquipamentoCliente) {
    exigeClientes(s, this)
    if (e.modelo.isBlank()) throw ErroServidor("Informe o modelo do equipamento.")
    if (e.serie.isBlank()) throw ErroServidor("Informe a frota / nº de série.")
    val todos = todosClientes(s.empresa)
    val c = todos.firstOrNull { it.id == clienteId } ?: throw ErroServidor("Cliente não encontrado.")
    todos.filter { it.ativo }.forEach { o ->
        o.frota.firstOrNull { it.id != e.id && normalizar(it.serie) == normalizar(e.serie) }?.let {
            throw ErroServidor("A frota / nº de série ${e.serie.trim()} já está com ${o.nome}.")
        }
    }
    val eq = e.copy(id = e.id.ifBlank { UUID.randomUUID().toString() }, modelo = e.modelo.trim(), serie = e.serie.trim(), ano = e.ano.trim(), obs = e.obs.trim())
    val frota = if (c.frota.any { it.id == eq.id }) c.frota.map { if (it.id == eq.id) eq else it } else c.frota + eq
    gravarClientes(s.empresa, todos.map { if (it.id == c.id) it.copy(frota = frota) else it })
    auditar(s, "Salvou o equipamento ${eq.modelo} (${eq.serie}) do cliente ${c.nome}")
}

/** Some da lista (o histórico continua). */
fun Servidor.desativarCliente(s: Sessao, clienteId: String) {
    exigeClientes(s, this)
    exigeAdm(s)
    val todos = todosClientes(s.empresa)
    val c = todos.firstOrNull { it.id == clienteId } ?: throw ErroServidor("Cliente não encontrado.")
    gravarClientes(s.empresa, todos.map { if (it.id == clienteId) it.copy(ativo = false) else it })
    auditar(s, "Desativou o cliente ${c.nome}")
}

/** Dono de uma frota / nº de série (para preencher a OS). */
fun Servidor.clienteDaSerie(s: Sessao, serie: String): Pair<Cliente, EquipamentoCliente>? {
    if (serie.isBlank()) return null
    clientes(s).forEach { c -> c.frota.firstOrNull { normalizar(it.serie) == normalizar(serie) }?.let { return c to it } }
    return null
}

/** OS do cliente: pelo nome e pelos equipamentos da frota. */
fun Servidor.ordensDoCliente(s: Sessao, c: Cliente): List<OrdemServico> {
    val series = c.frota.map { normalizar(it.serie) }.toSet()
    return ordens(s).filter { normalizar(it.cliente) == normalizar(c.nome) || normalizar(it.serie) in series }
}

/**
 * Ao registrar a OS com o plugin ativo: cliente e equipamento novos entram no cadastro sozinhos
 * (cliente pelo nome ou telefone; equipamento pela frota / nº de série).
 */
internal fun Servidor.cadastrarDaOs(s: Sessao, os: OrdemServico) {
    if (!clientesAtivo(s.empresa) || os.cliente.isBlank()) return
    val todos = todosClientes(s.empresa)
    val tel = soDigitos(os.telefone)
    val dono = todos.filter { it.ativo }.firstOrNull { c -> c.frota.any { normalizar(it.serie) == normalizar(os.serie) } }
    var c = dono ?: todos.filter { it.ativo }.firstOrNull { normalizar(it.nome) == normalizar(os.cliente) || (tel.length >= 10 && soDigitos(it.telefone) == tel) }
    val lista = todos.toMutableList()
    if (c == null) {
        c = Cliente(UUID.randomUUID().toString(), os.cliente.trim(), telefone = os.telefone.trim(), criadoEm = agora())
        lista += c
        auditar(s, "Cadastrou o cliente ${c.nome} (pela OS)")
    }
    if (os.serie.isNotBlank() && c.frota.none { normalizar(it.serie) == normalizar(os.serie) } && dono == null) {
        val eq = EquipamentoCliente(UUID.randomUUID().toString(), os.aeronave.trim(), os.serie.trim())
        c = c.copy(frota = c.frota + eq)
        auditar(s, "Adicionou ${eq.modelo} (${eq.serie}) à frota de ${c.nome} (pela OS)")
    }
    val final = c
    gravarClientes(s.empresa, if (lista.any { it.id == final.id }) lista.map { if (it.id == final.id) final else it } else lista + final)
}

