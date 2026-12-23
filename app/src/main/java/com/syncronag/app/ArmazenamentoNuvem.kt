package com.syncronag.app

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.Executor
import java.util.concurrent.Executors

/**
 * Armazenamento ligado ao servidor (Supabase).
 *
 * As regras do app continuam lendo e gravando como antes; aqui:
 *  - a leitura vem da cópia local (criptografada), que é instantânea e funciona sem internet;
 *  - cada gravação vira operações para o servidor numa FILA que é enviada em segundo plano
 *    (sem internet, a fila espera e é enviada quando a conexão voltar);
 *  - [baixar] traz do servidor o que os outros celulares fizeram.
 */
class ArmazenamentoNuvem(
    private val local: Armazenamento,
    private val remoto: Remoto,
    private val enviarEm: Executor = Executors.newSingleThreadExecutor(),
) : Armazenamento {

    /** Lê do celular (já aberta) a foto/assinatura a enviar; null = não está neste celular. */
    var lerArquivo: (String) -> ByteArray? = { null }

    /** Chamado (fora da tela) quando o envio terminou com erro definitivo de uma operação. */
    var aoRecusar: (String) -> Unit = {}

    /** A última tentativa de envio parou porque o login venceu (aí sair é o único jeito de entrar de novo). */
    @Volatile var sessaoVencida = false

    override fun texto(chave: String) = local.texto(chave)
    override fun inteiro(chave: String, padrao: Int) = local.inteiro(chave, padrao)
    override fun conjunto(chave: String) = local.conjunto(chave)
    override fun limpar() = synchronized(this) { local.limpar() }

    override fun gravar(vararg pares: Pair<String, Any?>) {
        synchronized(this) {
            val ops = JSONArray()
            pares.forEach { (k, v) ->
                if (v == null || v is String) Sincronia.operacoes(k, local.texto(k), v as String?).forEach { ops.put(it) }
            }
            local.gravar(*pares)
            if (ops.length() > 0) {
                val fila = fila()
                for (i in 0 until ops.length()) fila.put(ops.get(i))
                local.gravar(K_FILA to fila.toString())
            }
        }
        enviarEm.execute { runCatching { enviar() } }
    }

    fun pendentes(): Int = fila().length()

    private fun fila() = JSONArray(local.texto(K_FILA) ?: "[]")

    /**
     * Envia a fila na ordem. Para no primeiro problema de conexão (tenta de novo depois).
     * Se o servidor RECUSAR uma operação (regra de segurança), ela sai da fila para não travar as outras.
     * Devolve true se a fila ficou vazia.
     */
    @Synchronized
    fun enviar(): Boolean {
        while (true) {
            val fila = fila()
            if (fila.length() == 0) { sessaoVencida = false; return true }
            val op = fila.getJSONObject(0)
            try {
                executar(op)
            } catch (e: SemConexao) {
                return false
            } catch (e: SessaoExpirada) {
                sessaoVencida = true
                return false // nada se perde enquanto o app estiver aberto
            } catch (e: ErroServidor) {
                aoRecusar("${op.optString("tabela")}: ${e.message}")
                // O celular ficou com algo que o servidor recusou: a próxima sincronização traz tudo de novo
                local.gravar(K_ULTIMO_COMPLETO to 0)
            }
            fila.remove(0)
            local.gravar(K_FILA to fila.toString())
        }
    }

    private fun executar(op: JSONObject) {
        val tabela = op.getString("tabela")
        when (op.getString("tipo")) {
            "insert" -> remoto.gravar(tabela, JSONArray().put(op.getJSONObject("linha")))
            "patch" -> {
                val linha = op.getJSONObject("linha")
                // OS: se outro celular mudou a mesma OS depois da nossa última leitura, junta as duas versões
                val base = op.optJSONObject("base")
                if (tabela == "ordens" && base != null && linha.has("dados")) {
                    val noServidor = remoto.ler("ordens", op.getString("filtro")).optJSONObject(0)?.optJSONObject("dados")
                    if (noServidor != null) {
                        val junta = Sincronia.mesclarOs(base, linha.getJSONObject("dados"), noServidor)
                        linha.put("dados", junta).put("status", junta.optString("status"))
                    }
                }
                remoto.atualizar(tabela, op.getString("filtro"), linha)
            }
            // Foto/assinatura: sobe uma vez só; se não está neste celular, outro já enviou
            "arquivo" -> {
                val nome = op.getString("nome")
                val enviados = local.conjunto(K_ENVIADOS)
                if (nome in enviados) return
                val bytes = lerArquivo(nome) ?: return
                remoto.enviarArquivo("${op.getString("empresa")}/$nome", bytes, if (nome.endsWith(".png")) "image/png" else "image/jpeg")
                local.gravar(K_ENVIADOS to enviados + nome)
            }
        }
    }

    /**
     * Sincronização inteligente: pede ao servidor só as linhas alteradas desde a última vez
     * (cada linha tem "alterado_em", que o banco atualiza sozinho). Guarda as linhas do servidor
     * e remonta a cópia local só se algo mudou. [completo] = baixa tudo de novo (ao entrar e a
     * cada 6 horas: cobre permissões novas e correções feitas direto no servidor).
     * Antes, envia o que está na fila (senão a cópia local perderia o que ainda não subiu).
     * Devolve false se não deu para falar com o servidor.
     */
    @Synchronized
    fun baixar(empresa: String, completo: Boolean = false): Boolean {
        if (!enviar()) return false
        val agora = System.currentTimeMillis()
        val tudo = completo || agora - local.inteiro(K_ULTIMO_COMPLETO, 0).toLong() * 1000 > 6 * 3_600_000L ||
            local.texto(K_EMPRESA_SYNC) != empresa
        var mudou = tudo
        val linhasPorTabela = HashMap<String, JSONObject>()
        try {
            Sincronia.TABELAS.forEach { t ->
                val guardadas = if (tudo) JSONObject() else JSONObject(local.texto(K_LINHAS + t) ?: "{}")
                val cursor = if (tudo) null else local.texto(K_CURSOR + t)
                // Margem de 10 s: uma gravação que terminou junto com a leitura anterior não fica de fora
                val desde = cursor?.let { Sincronia.recuar(it) }
                val filtro = (if (desde != null) "alterado_em=gte." + java.net.URLEncoder.encode(desde, "UTF-8") + "&" else "") + "order=alterado_em.asc"
                val novas = remoto.ler(t, filtro)
                var maior = cursor
                for (i in 0 until novas.length()) {
                    val l = novas.getJSONObject(i)
                    val k = Sincronia.chaveDaLinha(t, l)
                    if (guardadas.optJSONObject(k)?.toString() != l.toString()) { guardadas.put(k, l); mudou = true }
                    l.optString("alterado_em").takeIf { it.isNotEmpty() }?.let { if (maior == null || it > maior!!) maior = it }
                }
                linhasPorTabela[t] = guardadas
                local.gravar(K_LINHAS + t to guardadas.toString(), K_CURSOR + t to maior)
            }
        } catch (e: SemConexao) {
            return false
        }
        if (tudo) local.gravar(K_ULTIMO_COMPLETO to (agora / 1000).toInt(), K_EMPRESA_SYNC to empresa)
        if (!mudou) return true // nada novo: não remonta nada
        val novos = Sincronia.paraLocal(empresa) { t -> JSONArray(linhasPorTabela[t]!!.let { o -> o.keys().asSequence().map { o.get(it) }.toList() }) }
        // Direto na cópia local: o que veio do servidor não volta para a fila
        local.gravar(*novos.toList().toTypedArray())
        return true
    }

    private companion object {
        const val K_FILA = "__fila_nuvem"
        const val K_ENVIADOS = "__arquivos_enviados"
        const val K_LINHAS = "__linhas:"
        const val K_CURSOR = "__cursor:"
        const val K_ULTIMO_COMPLETO = "__ultimo_completo"
        const val K_EMPRESA_SYNC = "__empresa_sync"
    }
}

/** Tradução entre o formato do app (chaves com JSON) e as tabelas do servidor. */
internal object Sincronia {

    val TABELAS = listOf("empresas", "unidades", "perfis", "ordens", "estoque", "movimentos", "avisos",
        "auditoria", "config", "plugins", "pedidos_plugin", "pedidos_exclusao", "clientes")

    /** Cursor da sincronização alguns segundos para trás (texto inalterado se não for uma data). */
    fun recuar(cursor: String, segundos: Long = 10): String =
        runCatching { java.time.OffsetDateTime.parse(cursor).minusSeconds(segundos).toString() }.getOrDefault(cursor)

    /**
     * Junta duas versões da mesma OS: [base] = como estava quando este celular mudou, [local] = a mudança deste
     * celular, [servidor] = o que está na nuvem agora (talvez mudado por outro celular).
     * Campo mudado aqui vale o daqui; campo não mudado aqui fica o do servidor. O andamento (histórico) é a união dos dois.
     */
    fun mesclarOs(base: JSONObject, local: JSONObject, servidor: JSONObject): JSONObject {
        val r = JSONObject(servidor.toString())
        local.keys().forEach { k ->
            if (k == "historico") return@forEach
            val mudouAqui = base.opt(k)?.toString() != local.opt(k)?.toString()
            if (mudouAqui || !servidor.has(k)) r.put(k, local.opt(k))
        }
        fun chave(e: JSONObject) = e.optString("status") + "|" + e.optLong("em") + "|" + e.optString("por")
        val todos = LinkedHashMap<String, JSONObject>()
        listOf(servidor.optJSONArray("historico"), local.optJSONArray("historico")).forEach { a ->
            if (a != null) for (i in 0 until a.length()) a.optJSONObject(i)?.let { todos.putIfAbsent(chave(it), it) }
        }
        r.put("historico", JSONArray(todos.values.sortedBy { it.optLong("em") }))
        return r
    }

    /** Identidade de cada linha (para trocar a versão antiga pela nova). */
    fun chaveDaLinha(t: String, l: JSONObject): String = when (t) {
        "empresas" -> l.getString("codigo")
        "ordens" -> l.getString("empresa") + "|" + l.get("numero")
        "config" -> l.getString("empresa") + "|" + l.getString("chave")
        "plugins" -> l.getString("empresa") + "|" + l.getString("plugin")
        else -> l.opt("id")?.toString() ?: l.toString()
    }

    private fun op(tipo: String, tabela: String, linha: JSONObject, conflito: String? = null, filtro: String? = null) =
        JSONObject().put("tipo", tipo).put("tabela", tabela).put("linha", linha)
            .apply { conflito?.let { put("conflito", it) }; filtro?.let { put("filtro", it) } }

    /** Identificadores de unidade/estoque precisam ser UUID no servidor. */
    private fun uuidOuNulo(t: String): Any = runCatching { UUID.fromString(t).toString() }.getOrNull() ?: JSONObject.NULL

    /** Elementos novos ou alterados de uma lista JSON, identificados por [chave]. */
    private fun mudados(antigo: String?, novo: String?, chave: (JSONObject) -> String): List<JSONObject> {
        val velhos = HashMap<String, String>()
        JSONArray(antigo ?: "[]").let { a -> for (i in 0 until a.length()) a.getJSONObject(i).let { velhos[chave(it)] = it.toString() } }
        val n = JSONArray(novo ?: "[]")
        return (0 until n.length()).map { n.getJSONObject(it) }.filter { velhos[chave(it)] != it.toString() }
    }

    /** Novos (criar) e alterados (mudar só o que existe): o banco trata os dois com regras diferentes. */
    private fun mudadosComEstado(antigo: String?, novo: String?, chave: (JSONObject) -> String): List<Pair<JSONObject, Boolean>> {
        val existentes = JSONArray(antigo ?: "[]").let { a -> (0 until a.length()).map { chave(a.getJSONObject(it)) }.toSet() }
        return mudados(antigo, novo, chave).map { it to (chave(it) in existentes) }
    }

    /** Linha nova -> insert; linha existente -> patch pelo filtro (sem os campos de identificação). */
    private fun criarOuMudar(tabela: String, linha: JSONObject, existia: Boolean, filtro: String, fixos: List<String>): JSONObject =
        if (!existia) op("insert", tabela, linha)
        else op("patch", tabela, JSONObject(linha.toString()).apply { fixos.forEach { remove(it) } }, filtro = filtro)

    /** Entradas novas ou alteradas de um objeto JSON (mapa). */
    private fun mudadosMapa(antigo: String?, novo: String?): List<Pair<String, Any>> {
        val a = JSONObject(antigo ?: "{}")
        val n = JSONObject(novo ?: "{}")
        return n.keys().asSequence().filter { k -> a.opt(k)?.toString() != n.get(k).toString() }.map { it to n.get(it) }.toList()
    }

    fun operacoes(chave: String, antigo: String?, novo: String?): List<JSONObject> {
        if (novo == null || antigo == novo) return emptyList()
        fun emp(prefixo: String) = chave.removePrefix(prefixo)
        return when {
            chave.startsWith(K_ORDENS) -> mudadosComEstado(antigo, novo) { it.optInt("numero").toString() }.flatMap { (o, existia) ->
                val e = emp(K_ORDENS)
                val anterior = if (existia) JSONArray(antigo ?: "[]").let { a ->
                    (0 until a.length()).map { a.getJSONObject(it) }.firstOrNull { it.optInt("numero") == o.getInt("numero") }
                } else null
                // Fotos e assinatura da OS sobem para o cofre de arquivos (uma vez só)
                val arquivos = (o.optJSONArray("fotos")?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: emptyList()) +
                    listOfNotNull(o.optJSONObject("entrega")?.optString("assinatura")?.takeIf { it.isNotBlank() })
                listOf(criarOuMudar("ordens", JSONObject().put("empresa", e).put("numero", o.getInt("numero"))
                    .put("status", o.optString("status")).put("unidade", uuidOuNulo(o.optString("unidadeId")))
                    .put("serie", o.optString("serie")).put("cliente", o.optString("cliente")).put("dados", o),
                    existia, "empresa=eq.$e&numero=eq.${o.getInt("numero")}", listOf("empresa", "numero"))
                    .apply { if (anterior != null && optString("tipo") == "patch") put("base", anterior) }) +
                    arquivos.map { JSONObject().put("tipo", "arquivo").put("tabela", "fotos").put("empresa", e).put("nome", it) }
            }
            // Clientes e frota: uma linha por cliente (a frota vai junto, no JSON)
            chave.startsWith(K_CLIENTES) -> mudadosComEstado(antigo, novo) { it.optString("id") }.map { (c, existia) ->
                criarOuMudar("clientes", JSONObject().put("id", c.getString("id")).put("empresa", emp(K_CLIENTES))
                    .put("nome", c.optString("nome")).put("dados", c),
                    existia, "id=eq.${c.getString("id")}", listOf("id", "empresa"))
            }
            chave.startsWith(K_UNIDADES) -> mudadosComEstado(antigo, novo) { it.optString("id") }.map { (u, existia) ->
                criarOuMudar("unidades", JSONObject().put("id", u.getString("id")).put("empresa", emp(K_UNIDADES)).put("nome", u.getString("nome")),
                    existia, "id=eq.${u.getString("id")}", listOf("id", "empresa"))
            }
            // Perfis: só alterações (criar login é pela função do servidor); login/senha não passam por aqui
            chave.startsWith(K_USUARIOS) -> {
                val existentes = JSONArray(antigo ?: "[]").let { a -> (0 until a.length()).map { a.getJSONObject(it).optString("id") }.toSet() }
                mudados(antigo, novo) { it.optString("id") }.filter { it.optString("id") in existentes }.map { u ->
                    op("patch", "perfis", JSONObject().put("nome", u.getString("nome")).put("ativo", u.optBoolean("ativo", true))
                        .put("unidade", uuidOuNulo(u.optString("unidade"))).put("falhas", u.optInt("falhas"))
                        .put("espera_ate", u.optLong("esperaAte")).put("travado", u.optBoolean("travado"))
                        .put("excluido", u.optBoolean("excluido"))
                        .apply { u.optJSONObject("permissoes")?.let { put("permissoes", it) } }, filtro = "id=eq.${u.getString("id")}")
                }
            }
            chave.startsWith(K_ESTOQUE) -> mudadosComEstado(antigo, novo) { it.optString("id") }.map { (i, existia) ->
                criarOuMudar("estoque", JSONObject().put("id", i.getString("id")).put("empresa", emp(K_ESTOQUE))
                    .put("unidade", i.getString("unidade")).put("nome", i.getString("nome")).put("quantidade", i.getInt("qtd"))
                    .put("minimo", i.getInt("min")).put("custo", i.optDouble("custo", 0.0)).put("preco", i.optDouble("preco", 0.0)),
                    existia, "id=eq.${i.getString("id")}", listOf("id", "empresa"))
            }
            chave.startsWith(K_MOVIMENTOS) -> mudados(antigo, novo) { it.optString("id") }.map { m ->
                op("insert", "movimentos", JSONObject().put("id", m.getString("id")).put("empresa", emp(K_MOVIMENTOS))
                    .put("item", m.getString("item")).put("nome", m.getString("nome")).put("unidade", m.getString("unidade"))
                    .put("tipo", m.getString("tipo")).put("qtd", m.getInt("qtd")).put("saldo", m.getInt("saldo"))
                    .put("obs", m.optString("obs")).put("por", m.getString("por")).put("em", m.getLong("em")).put("os", m.optInt("os")))
            }
            chave.startsWith(K_AVISOS) -> mudadosComEstado(antigo, novo) { it.optString("id") }.map { (a, existia) ->
                if (!existia) op("insert", "avisos", JSONObject().put("id", a.getString("id")).put("empresa", emp(K_AVISOS)).put("numero", a.optInt("numero"))
                    .put("titulo", a.getString("titulo")).put("texto", a.getString("texto")).put("em", a.getLong("em"))
                    .put("notificado", a.optBoolean("notificado")).put("lido", a.optBoolean("lido"))
                    .put("categoria", a.optString("categoria", "andamento")))
                else op("patch", "avisos", JSONObject().put("notificado", a.optBoolean("notificado")).put("lido", a.optBoolean("lido")),
                    filtro = "id=eq.${a.getString("id")}")
            }
            // Auditoria: só linhas novas (quem fez e quando o próprio servidor confere)
            chave.startsWith(K_AUDITORIA) -> mudados(antigo, novo) { it.toString() }.map { r ->
                op("insert", "auditoria", JSONObject().put("empresa", emp(K_AUDITORIA)).put("acao", r.getString("acao")).put("os", r.optInt("os")))
            }
            chave.startsWith(K_REGRAS) -> listOf(config(emp(K_REGRAS), "regras", novo, antigo != null))
            chave.startsWith(K_VALOR_HORA) -> listOf(config(emp(K_VALOR_HORA), "valor_hora", novo, antigo != null))
            chave.startsWith(K_PLUGINS) -> {
                val e = emp(K_PLUGINS)
                val antes = JSONObject(antigo ?: "{}")
                mudadosMapa(antigo, novo).map { (plugin, st) ->
                    criarOuMudar("plugins", JSONObject().put("empresa", e).put("plugin", plugin).put("status", st.toString()),
                        antes.has(plugin), "empresa=eq.$e&plugin=eq.$plugin", listOf("empresa", "plugin"))
                }
            }
            chave == K_EMPRESAS -> mudadosMapa(antigo, novo).map { (codigo, e) ->
                val o = e as JSONObject
                op("patch", "empresas", JSONObject().put("nome", o.getString("nome")).put("ativa", o.optBoolean("ativa", true))
                    .put("cnpj", o.optString("cnpj")).put("responsavel", o.optString("responsavel")).put("cargo", o.optString("cargo"))
                    .put("telefone", o.optString("telefone")).put("email", o.optString("email")).put("observacoes", o.optString("observacoes"))
                    .put("excluida", o.optBoolean("excluida")), filtro = "codigo=eq.$codigo")
            }
            chave == K_PEDIDOS -> mudadosComEstado(antigo, novo) { idPedido(it) }.map { (p, existia) ->
                criarOuMudar("pedidos_plugin", JSONObject().put("id", idPedido(p)).put("empresa", p.getString("empresa"))
                    .put("empresa_nome", p.getString("empresaNome")).put("plugin", p.getString("plugin")).put("status", p.getString("status"))
                    .put("pedido_por", p.getString("pedidoPor")).put("em", p.getLong("em"))
                    .put("respondido_por", p.optString("respondidoPor")).put("respondido_em", p.optLong("respondidoEm")),
                    existia, "id=eq.${idPedido(p)}", listOf("id", "empresa", "empresa_nome", "plugin", "pedido_por", "em"))
            }
            chave == K_EXCLUSOES -> mudadosComEstado(antigo, novo) { it.optString("id") }.map { (p, existia) ->
                criarOuMudar("pedidos_exclusao", JSONObject().put("id", p.getString("id")).put("empresa", p.getString("empresa"))
                    .put("empresa_nome", p.getString("empresaNome")).put("usuario", p.getString("usuario")).put("nome", p.getString("nome"))
                    .put("contato", p.getString("contato")).put("motivo", p.optString("motivo")).put("em", p.getLong("em"))
                    .put("concluido_em", p.optLong("concluidoEm")).put("concluido_por", p.optString("concluidoPor")),
                    existia, "id=eq.${p.getString("id")}", listOf("id", "empresa", "empresa_nome", "usuario", "nome", "em"))
            }
            else -> emptyList() // sessão, contadores locais, controles do app
        }
    }

    private fun config(empresa: String, chave: String, valor: String, existia: Boolean) =
        criarOuMudar("config", JSONObject().put("empresa", empresa).put("chave", chave).put("valor", JSONObject(valor)),
            existia, "empresa=eq.$empresa&chave=eq.$chave", listOf("empresa", "chave"))

    /** O pedido de plugin não tem id no app: o mesmo pedido gera sempre o mesmo id. */
    private fun idPedido(p: JSONObject) =
        UUID.nameUUIDFromBytes("${p.optString("empresa")}|${p.optString("plugin")}|${p.optLong("em")}".toByteArray()).toString()

    /**
     * Lê as tabelas (via [ler]) e monta as chaves locais. As chaves da própria [empresa]
     * sempre são escritas (mesmo vazias), para não sobrar nada antigo na cópia local.
     */
    fun paraLocal(empresa: String, ler: (String) -> JSONArray): Map<String, String> {
        val r = LinkedHashMap<String, String>()
        fun linhas(t: String) = ler(t).let { a -> (0 until a.length()).map { a.getJSONObject(it) } }
        fun porEmpresa(prefixo: String, lista: List<JSONObject>, conv: (JSONObject) -> Any) {
            val grupos = lista.groupBy { it.getString("empresa") }.toMutableMap()
            grupos.putIfAbsent(empresa, emptyList())
            grupos.forEach { (e, l) -> r[prefixo + e] = JSONArray(l.map(conv)).toString() }
        }
        fun texto(o: JSONObject, k: String) = if (o.isNull(k)) "" else o.optString(k)

        r[K_EMPRESAS] = JSONObject().apply {
            linhas("empresas").forEach {
                put(it.getString("codigo"), JSONObject().put("nome", it.getString("nome")).put("ativa", it.optBoolean("ativa", true))
                    .put("cnpj", texto(it, "cnpj")).put("responsavel", texto(it, "responsavel")).put("cargo", texto(it, "cargo"))
                    .put("telefone", texto(it, "telefone")).put("email", texto(it, "email")).put("observacoes", texto(it, "observacoes"))
                    .put("excluida", it.optBoolean("excluida")))
            }
        }.toString()
        porEmpresa(K_UNIDADES, linhas("unidades")) { JSONObject().put("id", it.getString("id")).put("nome", it.getString("nome")) }
        porEmpresa(K_USUARIOS, linhas("perfis")) {
            JSONObject().put("id", it.getString("id")).put("login", it.getString("login")).put("nome", it.getString("nome"))
                .put("papel", it.getString("papel")).put("ativo", it.optBoolean("ativo", true)).put("sal", "").put("hash", "")
                .put("unidade", texto(it, "unidade")).put("falhas", it.optInt("falhas")).put("esperaAte", it.optLong("espera_ate"))
                .put("travado", it.optBoolean("travado")).put("excluido", it.optBoolean("excluido"))
                .put("permissoes", it.optJSONObject("permissoes") ?: JSONObject())
        }
        porEmpresa(K_CLIENTES, linhas("clientes")) { it.getJSONObject("dados") }
        porEmpresa(K_ORDENS, linhas("ordens").sortedBy { it.optInt("numero") }) { it.getJSONObject("dados") }
        porEmpresa(K_ESTOQUE, linhas("estoque")) {
            JSONObject().put("id", it.getString("id")).put("unidade", it.getString("unidade")).put("nome", it.getString("nome"))
                .put("qtd", it.getInt("quantidade")).put("min", it.getInt("minimo")).put("custo", it.optDouble("custo", 0.0)).put("preco", it.optDouble("preco", 0.0))
        }
        porEmpresa(K_MOVIMENTOS, linhas("movimentos").sortedBy { it.optLong("em") }) {
            JSONObject().put("id", it.getString("id")).put("item", it.getString("item")).put("nome", it.getString("nome"))
                .put("unidade", it.getString("unidade")).put("tipo", it.getString("tipo")).put("qtd", it.getInt("qtd"))
                .put("saldo", it.getInt("saldo")).put("obs", it.optString("obs")).put("por", it.getString("por"))
                .put("em", it.getLong("em")).put("os", it.optInt("os"))
        }
        porEmpresa(K_AVISOS, linhas("avisos").sortedBy { it.optLong("em") }) {
            JSONObject().put("id", it.getString("id")).put("numero", it.optInt("numero")).put("titulo", it.getString("titulo"))
                .put("texto", it.getString("texto")).put("em", it.getLong("em")).put("notificado", it.optBoolean("notificado"))
                .put("lido", it.optBoolean("lido")).put("categoria", if (it.isNull("categoria")) "andamento" else it.optString("categoria"))
        }
        porEmpresa(K_AUDITORIA, linhas("auditoria").sortedBy { it.optLong("em") }) {
            JSONObject().put("em", it.optLong("em")).put("por", it.optString("por_nome")).put("papel", it.optString("papel"))
                .put("acao", it.getString("acao")).put("os", it.optInt("os"))
        }
        linhas("config").forEach {
            when (it.getString("chave")) {
                "regras" -> r[K_REGRAS + it.getString("empresa")] = it.getJSONObject("valor").toString()
                "valor_hora" -> r[K_VALOR_HORA + it.getString("empresa")] = it.getJSONObject("valor").toString()
            }
        }
        val plugins = HashMap<String, JSONObject>().apply { put(empresa, JSONObject()) }
        linhas("plugins").forEach { plugins.getOrPut(it.getString("empresa")) { JSONObject() }.put(it.getString("plugin"), it.getString("status")) }
        plugins.forEach { (e, o) -> r[K_PLUGINS + e] = o.toString() }
        r[K_PEDIDOS] = JSONArray(linhas("pedidos_plugin").map {
            JSONObject().put("empresa", it.getString("empresa")).put("empresaNome", it.getString("empresa_nome")).put("plugin", it.getString("plugin"))
                .put("status", it.getString("status")).put("pedidoPor", it.getString("pedido_por")).put("em", it.getLong("em"))
                .put("respondidoPor", it.optString("respondido_por")).put("respondidoEm", it.optLong("respondido_em"))
        }).toString()
        r[K_EXCLUSOES] = JSONArray(linhas("pedidos_exclusao").map {
            JSONObject().put("id", it.getString("id")).put("empresa", it.getString("empresa")).put("empresaNome", it.getString("empresa_nome"))
                .put("usuario", it.getString("usuario")).put("nome", it.getString("nome")).put("contato", it.getString("contato"))
                .put("motivo", it.optString("motivo")).put("em", it.getLong("em")).put("concluidoEm", it.optLong("concluido_em"))
                .put("concluidoPor", it.optString("concluido_por"))
        }).toString()
        return r
    }
}
