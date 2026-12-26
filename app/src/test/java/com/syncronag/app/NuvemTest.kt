package com.syncronag.app

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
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

    /** id do perfil -> código do celular aceito (só o suporte tem). */
    val codigos = HashMap<String, String>()
    var sessaoNova: JSONObject? = null
    override fun trocarSessao(sessao: JSONObject) { sessaoNova = sessao }

    override fun entrar(empresa: String, login: String, senha: String, codigo: String?): JSONObject {
        rede()
        val p = t("perfis").firstOrNull { it.getString("empresa") == normalizar(empresa) && it.getString("login") == normalizar(login) }
            ?: throw ErroServidor("Usuário ou senha incorretos.")
        if (senhas[p.getString("id")] != senha) throw ErroServidor("Senha incorreta.")
        codigos[p.getString("id")]?.let { if (codigo != it) throw PrecisaCodigo(if (codigo == null) "Digite o código do celular." else "Código incorreto.") }
        logadoComo = p
        return JSONObject().put("perfil", p).put("sessao", JSONObject())
    }

    override fun funcao(acao: String, corpo: JSONObject): JSONObject {
        rede()
        when (acao) {
            "celular_lista" -> return JSONObject().put("celulares", JSONArray(listOf(JSONObject().put("id", "c1").put("nome", "Celular do suporte").put("desde", "2026-12-24"))))
            "celular_iniciar" -> return JSONObject().put("id", "c2").put("segredo", "JBSWY3DPEHPK3PXPJBSWY3DPEHPK3PXP").put("uri", "otpauth://totp/x")
            "celular_confirmar" -> return JSONObject().put("sessao", JSONObject().put("access_token", "novo")).put("codigos", JSONArray(listOf("AAAAA-BBBBB")))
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

    val arquivos = HashMap<String, ByteArray>()
    var leituras = 0 // linhas entregues (para conferir que a sincronia é incremental)
    private var relogio = 0L
    // Como o gatilho do banco: toda inserção/alteração carimba "alterado_em"
    private fun carimbo() = "2026-01-01T00:00:%012d".format(++relogio)

    override fun ler(tabela: String, filtro: String): JSONArray {
        rede()
        val desde = filtro.split("&").firstOrNull { it.startsWith("alterado_em=gte.") }
            ?.let { java.net.URLDecoder.decode(it.removePrefix("alterado_em=gte."), "UTF-8") }
        // Filtros "coluna=eq.valor" (como o PostgREST)
        val iguais = filtro.split("&").filter { it.contains("=eq.") }.map { it.substringBefore("=") to it.substringAfter("=eq.") }
        val r = t(tabela).filter { l -> (desde == null || l.optString("alterado_em") >= desde) && iguais.all { (k, v) -> l.opt(k)?.toString() == v } }
            .map { JSONObject(it.toString()) }
        leituras += r.size
        return JSONArray(r)
    }

    override fun enviarArquivo(caminho: String, bytes: ByteArray, tipo: String) { rede(); arquivos.putIfAbsent(caminho, bytes) }
    override fun baixarArquivo(caminho: String): ByteArray? { rede(); return arquivos[caminho] }

    override fun gravar(tabela: String, linhas: JSONArray, conflito: String?) {
        rede()
        for (i in 0 until linhas.length()) {
            val l = JSONObject(linhas.getJSONObject(i).toString())
            // Como o banco de verdade: a auditoria ganha hora e autor do próprio servidor
            if (tabela == "auditoria") l.put("em", System.currentTimeMillis()).put("por_nome", logadoComo?.optString("nome") ?: "")
            t(tabela).add(l.put("alterado_em", carimbo()))
        }
    }

    override fun atualizar(tabela: String, filtro: String, valores: JSONObject) {
        rede()
        val conds = filtro.split("&").map { it.substringBefore("=") to it.substringAfter("=eq.") }
        t(tabela).filter { l -> conds.all { (k, v) -> l.opt(k)?.toString() == v } }.forEach { l -> valores.keys().forEach { k -> l.put(k, valores.get(k)) }; l.put("alterado_em", carimbo()) }
    }

    override fun proximaOs(): Int { rede(); return ++ultimaOs }
}

class NuvemTest {
    private val naHora = Executor { it.run() }
    private val u1 = "00000000-0000-0000-0000-0000000000a1"

    private fun servidorFalso() = ServidorFalso().apply {
        tabelas["empresas"] = mutableListOf(JSONObject().put("codigo", "oficinaa").put("nome", "Oficina A").put("ativa", true))
        tabelas["unidades"] = mutableListOf(JSONObject().put("id", u1).put("empresa", "oficinaa").put("nome", "Centro"),
            JSONObject().put("id", "00000000-0000-0000-0000-0000000000a2").put("empresa", "oficinaa").put("nome", "Norte"))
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

    private fun comSuporte() = servidorFalso().apply {
        tabelas["empresas"]!!.add(JSONObject().put("codigo", "syncronag").put("nome", "SYNCRONAG").put("ativa", true))
        tabelas["perfis"]!!.add(JSONObject().put("id", "sup-1").put("empresa", "syncronag").put("login", "suporte").put("nome", "Suporte Teste").put("papel", "SUPORTE").put("ativo", true).put("unidade", JSONObject.NULL))
        senhas["sup-1"] = "suporte123"; codigos["sup-1"] = "123456"
    }

    @Test fun `suporte com codigo ativado nao entra so com a senha`() {
        val f = comSuporte()
        val a = celular(f)
        assertThrows(PrecisaCodigo::class.java) { a.entrar("SYNCRONAG", "suporte", "suporte123") }
        assertThrows(PrecisaCodigo::class.java) { a.entrar("SYNCRONAG", "suporte", "suporte123", "000000") }
        assertEquals(null, a.sessaoAtual())
        // Senha errada não revela que a conta usa código
        val e = assertThrows(ErroServidor::class.java) { a.entrar("SYNCRONAG", "suporte", "errada123", "123456") }
        assertFalse(e is PrecisaCodigo)
        assertTrue(a.entrar("SYNCRONAG", "suporte", "suporte123", "123456").suporte)
    }

    @Test fun `codigo no celular e so do suporte, e confirmar troca a sessao`() {
        val f = comSuporte()
        val a = celular(f); val b = celular(f)
        val adm = a.entrar("Oficina A", "admin", "admin123") // cliente entra como sempre, sem código
        assertThrows(ErroServidor::class.java) { a.confirmarCelular(adm, "x", "123456") }
        assertThrows(ErroServidor::class.java) { a.celulares(adm) }
        assertEquals(null, f.sessaoNova)
        val sup = b.entrar("SYNCRONAG", "suporte", "suporte123", "123456")
        assertEquals(listOf("AAAAA-BBBBB"), b.confirmarCelular(sup, "x", "123456"))
        assertEquals("novo", f.sessaoNova!!.getString("access_token"))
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

    @Test fun `sincronia baixa so o que mudou`() {
        val f = servidorFalso()
        val a = celular(f); val b = celular(f)
        val tec = a.entrar("Oficina A", "tec", "tec123")
        val adm = b.entrar("Oficina A", "admin", "admin123")
        val n = b.salvarOrdem(adm, os(adm))
        assertTrue(a.atualizarDaNuvem(tec))
        assertEquals(1, a.ordens(tec).size)
        // Nada mudou: não traz linha nenhuma nova (só as do próprio cursor)
        f.leituras = 0
        assertTrue(a.atualizarDaNuvem(tec))
        val semMudanca = f.leituras
        b.mudarStatus(adm, n, StatusOs.EmManutencao, "Trocando")
        f.leituras = 0
        assertTrue(a.atualizarDaNuvem(tec))
        assertTrue("leu ${f.leituras} linhas", f.leituras < 15)
        assertTrue(semMudanca < 15)
        assertEquals(StatusOs.EmManutencao, a.ordens(tec).single().status)
    }

    @Test fun `foto sobe para a pasta da empresa uma vez so`() {
        val f = servidorFalso()
        val nuvem = ArmazenamentoNuvem(ArmazenamentoMemoria(), f, naHora)
        var lidas = 0
        nuvem.lerArquivo = { nome -> lidas++; if (nome == "foto.jpg") byteArrayOf(1, 2, 3) else null }
        val a = Servidor(nuvem, null, f)
        val tec = a.entrar("Oficina A", "tec", "tec123")
        val n = a.salvarOrdem(tec, os(tec))
        assertArrayEquals(byteArrayOf(1, 2, 3), f.baixarArquivo("oficinaa/foto.jpg"))
        a.mudarStatus(tec, n, StatusOs.EmDiagnostico, "Abrindo")
        assertEquals(1, lidas) // já enviada: não lê nem envia de novo
        assertEquals(0, a.pendentesDeEnvio())
    }

    @Test fun `cliente cadastrado num celular aparece no outro`() {
        val f = servidorFalso()
        f.tabelas.getOrPut("plugins") { mutableListOf() }.add(JSONObject().put("empresa", "oficinaa").put("plugin", PLUGIN_CLIENTES).put("status", "Ativo"))
        val a = celular(f); val b = celular(f)
        val tec = a.entrar("Oficina A", "tec", "tec123")
        a.salvarOrdem(tec, os(tec))
        assertEquals(1, f.tabelas["clientes"]!!.size)
        val adm = b.entrar("Oficina A", "admin", "admin123")
        val c = b.clientes(adm).single()
        assertEquals("Fazenda X", c.nome)
        b.salvarClienteOficina(adm, c.copy(email = "x@y.com"))
        assertTrue(a.atualizarDaNuvem(tec))
        assertEquals("x@y.com", a.clientes(tec).single().email)
    }

    @Test fun `sair sem internet com alteracao pendente nao apaga nada`() {
        val f = servidorFalso()
        val a = celular(f)
        val tec = a.entrar("Oficina A", "tec", "tec123")
        val n = a.salvarOrdem(tec, os(tec))
        f.semInternet = true
        a.mudarStatus(tec, n, StatusOs.EmDiagnostico, "Abrindo")
        val e = assertThrows(ErroServidor::class.java) { a.sair() }
        assertTrue(e.message!!.contains("não"))
        assertEquals(StatusOs.EmDiagnostico, a.ordens(tec).single().status) // continua no celular
        f.semInternet = false
        a.sair() // com internet: envia e sai
        assertEquals("EmDiagnostico", f.tabelas["ordens"]!!.single().getString("status"))
    }

    @Test fun `dois celulares na mesma OS - um nao apaga o que o outro fez`() {
        val f = servidorFalso()
        val a = celular(f); val b = celular(f)
        val tec = a.entrar("Oficina A", "tec", "tec123")
        val n = a.salvarOrdem(tec, os(tec))
        val adm = b.entrar("Oficina A", "admin", "admin123")
        // Técnico sem internet muda a etapa; enquanto isso o ADM pede para o técnico voltar... (muda outra coisa)
        f.semInternet = true
        a.mudarStatus(tec, n, StatusOs.EmDiagnostico, "Abrindo o motor")
        f.semInternet = false
        b.transferirUnidade(adm, n, b.unidades("oficinaa").first { it.id != u1 }.id, "Bancada certa")
        // O técnico volta a ter internet: as duas mudanças ficam
        assertTrue(a.atualizarDaNuvem(tec))
        val final = osDe(f.tabelas["ordens"]!!.single().getJSONObject("dados"))
        assertEquals(StatusOs.EmDiagnostico, final.status)
        assertTrue(final.historico.any { it.obs.contains("Abrindo o motor") })
        assertTrue(final.historico.any { it.obs.contains("Bancada certa") })
    }
}
