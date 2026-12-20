package com.syncronag.app

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.Executor

/** Servidor de mentira: tabelas em memória, com "sem internet" ligável. */
class ServidorFalso : Remoto {
    val tabelas = HashMap<String, MutableList<JSONObject>>()
    var semInternet = false
    var logadoComo: JSONObject? = null
    private var ultimaOs = 0
    val senhas = HashMap<String, String>() // id do perfil -> senha

    private fun t(nome: String) = tabelas.getOrPut(nome) { mutableListOf() }
    private fun rede() { if (semInternet) throw SemConexao("Sem conexão com o servidor. Verifique a internet.") }

    override val logado get() = logadoComo != null
    override fun sair() { logadoComo = null }

    override fun entrar(empresa: String, login: String, senha: String): JSONObject {
        rede()
        val p = t("perfis").firstOrNull { it.getString("empresa") == normalizar(empresa) && it.getString("login") == normalizar(login) }
            ?: throw ErroServidor("Usuário ou senha incorretos.")
        if (senhas[p.getString("id")] != senha) throw ErroServidor("Senha incorreta.")
        logadoComo = p
        return JSONObject().put("perfil", p).put("sessao", JSONObject())
    }

    override fun funcao(acao: String, corpo: JSONObject): JSONObject {
        rede()
        when (acao) {
            "conferir_senha" -> if (senhas[corpo.getString("usuario")] != corpo.getString("senha")) throw ErroServidor("Senha incorreta.")
            "criar_usuario" -> {
                val id = java.util.UUID.randomUUID().toString()
                t("perfis").add(JSONObject().put("id", id).put("empresa", logadoComo!!.getString("empresa")).put("login", corpo.getString("login"))
                    .put("nome", corpo.getString("nome")).put("papel", "TECNICO").put("unidade", corpo.getString("unidade")).put("ativo", true))
                senhas[id] = corpo.getString("senha")
            }
        }
        return JSONObject().put("ok", true)
    }

    override fun ler(tabela: String, filtro: String): JSONArray { rede(); return JSONArray(t(tabela).map { JSONObject(it.toString()) }) }

    override fun gravar(tabela: String, linhas: JSONArray, conflito: String?) {
        rede()
        for (i in 0 until linhas.length()) {
            val l = JSONObject(linhas.getJSONObject(i).toString())
            // Como o banco de verdade: a auditoria ganha hora e autor do próprio servidor
            if (tabela == "auditoria") l.put("em", System.currentTimeMillis()).put("por_nome", logadoComo?.optString("nome") ?: "")
            t(tabela).add(l)
        }
    }

    override fun atualizar(tabela: String, filtro: String, valores: JSONObject) {
        rede()
        val conds = filtro.split("&").map { it.substringBefore("=") to it.substringAfter("=eq.") }
        t(tabela).filter { l -> conds.all { (k, v) -> l.opt(k)?.toString() == v } }.forEach { l -> valores.keys().forEach { k -> l.put(k, valores.get(k)) } }
    }

    override fun proximaOs(): Int { rede(); return ++ultimaOs }
}

class NuvemTest {
    private val naHora = Executor { it.run() }
    private val u1 = "00000000-0000-0000-0000-0000000000a1"

    private fun servidorFalso() = ServidorFalso().apply {
        tabelas["empresas"] = mutableListOf(JSONObject().put("codigo", "oficinaa").put("nome", "Oficina A").put("ativa", true))
        tabelas["unidades"] = mutableListOf(JSONObject().put("id", u1).put("empresa", "oficinaa").put("nome", "Centro"))
        tabelas["perfis"] = mutableListOf(
            JSONObject().put("id", "adm-1").put("empresa", "oficinaa").put("login", "admin").put("nome", "Ana Admin").put("papel", "ADM").put("ativo", true).put("unidade", JSONObject.NULL)
                .put("permissoes", JSONObject().apply { Permissao.todas.forEach { put(it, true) } }),
            JSONObject().put("id", "tec-1").put("empresa", "oficinaa").put("login", "tec").put("nome", "Tiago Tecnico").put("papel", "TECNICO").put("ativo", true).put("unidade", u1),
        )
        senhas["adm-1"] = "admin123"; senhas["tec-1"] = "tec123"
    }

    /** Um celular: cópia local própria, mesmo servidor. */
    private fun celular(f: ServidorFalso) = Servidor(ArmazenamentoNuvem(ArmazenamentoMemoria(), f, naHora), null, f)

    private fun os(s: Sessao) = OrdemServico(
        numero = 0, data = System.currentTimeMillis(), aeronave = "DJI Agras T40", cliente = "Fazenda X",
        tipo = TipoManutencao.Corretiva, problema = "Motor falhando", pecas = listOf(Peca("Motor", 1)),
        tecnicoId = s.usuarioId, tecnicoNome = s.nome, registradaPorNome = s.nome, assinadaEm = System.currentTimeMillis(),
        fotos = listOf("foto.jpg"), serie = "SN-1", telefone = "16999990000", unidadeId = u1, categoria = "Motor",
    )

    @Test fun `o que um celular registra aparece no outro`() {
        val f = servidorFalso()
        val a = celular(f); val b = celular(f)
        val tec = a.entrar("Oficina A", "tec", "tec123")
        val n = a.salvarOrdem(tec, os(tec))
        assertEquals(1, n)
        assertEquals(1, f.tabelas["ordens"]!!.size)
        val adm = b.entrar("oficina a", "admin", "admin123")
        assertEquals("Fazenda X", b.ordens(adm).single().cliente)
        // ADM muda o status no celular B; o técnico vê no A depois de atualizar
        b.mudarStatus(adm, n, StatusOs.EmManutencao, "Trocando o motor")
        assertTrue(a.atualizarDaNuvem(tec))
        assertEquals(StatusOs.EmManutencao, a.ordens(tec).single().status)
        // Números nunca repetem entre celulares
        assertEquals(2, b.salvarOrdem(adm, os(adm)))
        // Auditoria subiu só como linhas novas
        assertTrue(f.tabelas["auditoria"]!!.any { it.getString("acao").startsWith("Registrou a OS") })
    }

    @Test fun `sem internet a alteracao espera na fila e sobe depois`() {
        val f = servidorFalso()
        val a = celular(f)
        val tec = a.entrar("Oficina A", "tec", "tec123")
        val n = a.salvarOrdem(tec, os(tec))
        f.semInternet = true
        a.mudarStatus(tec, n, StatusOs.EmDiagnostico, "Abrindo")
        assertTrue(a.pendentesDeEnvio() > 0)
        assertFalse(a.atualizarDaNuvem(tec)) // não apaga o que ainda não subiu
        assertEquals(StatusOs.EmDiagnostico, a.ordens(tec).single().status)
        f.semInternet = false
        assertTrue(a.atualizarDaNuvem(tec))
        assertEquals(0, a.pendentesDeEnvio())
        assertEquals("EmDiagnostico", f.tabelas["ordens"]!!.single().getString("status"))
    }

    @Test fun `assinatura e cadastro de tecnico passam pelo servidor`() {
        val f = servidorFalso()
        val a = celular(f)
        val adm = a.entrar("Oficina A", "admin", "admin123")
        assertEquals("Senha incorreta.", a.assinar(adm, "tec-1", "errada"))
        assertEquals(null, a.assinar(adm, "tec-1", "tec123"))
        a.criarTecnico(adm, "Pedro Novo", "pedro", "pedro123", u1)
        assertNotNull(a.usuarios("oficinaa").firstOrNull { it.login == "pedro" })
        assertEquals(null, f.tabelas["perfis"]!!.firstOrNull { it.getString("login") == "pedro" }?.optString("sal")?.takeIf { it.isNotEmpty() })
    }

    @Test fun `ida e volta mantem os dados iguais`() {
        val f = servidorFalso()
        val a = celular(f)
        val adm = a.entrar("Oficina A", "admin", "admin123")
        a.salvarOrdem(adm, os(adm))
        val antes = a.dados.texto(K_ORDENS + "oficinaa")
        val b = celular(f)
        b.entrar("Oficina A", "admin", "admin123")
        assertEquals(JSONArray(antes).getJSONObject(0).toString(), JSONArray(b.dados.texto(K_ORDENS + "oficinaa")).getJSONObject(0).toString())
    }
}
