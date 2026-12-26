package com.syncronag.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Prints das telas, desenhadas no computador (sem emulador), com os dados de demonstração.
 * Só roda quando pedido: gradle -Dprints=/pasta testDebugUnitTest --tests "*PrintsTest*"
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class PrintsTest {
    @get:Rule val tela = createAndroidComposeRule<ComponentActivity>()
    private val pasta = System.getProperty("prints").orEmpty()
    private lateinit var servidor: Servidor
    private val emp = "oficinademo"

    @Before fun preparar() {
        assumeTrue(pasta.isNotEmpty())
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        servidor = Servidor(ArmazenamentoMemoria(), { semear(ctx) }, null)
        // ADM da demonstração com todas as caixinhas liberadas
        servidor.salvarUsuarios(emp, servidor.usuarios(emp).map { if (it.papel == Papel.ADM) it.copy(permissoes = Permissao.todas) else it })
        Servidor.usarNosTestes(servidor)
        tela.activity.actionBar?.hide()
    }

    /** Desenha todas as janelas abertas (tela, menus e diálogos), como o print do celular. */
    private fun print(nome: String) {
        tela.mainClock.advanceTimeBy(800)
        val raiz = tela.activity.window.decorView
        val bmp = Bitmap.createBitmap(raiz.width, raiz.height, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val wmg = Class.forName("android.view.WindowManagerGlobal")
        val global = wmg.getMethod("getInstance").invoke(null)
        @Suppress("UNCHECKED_CAST")
        val janelas = wmg.getDeclaredField("mViews").apply { isAccessible = true }.get(global) as List<View>
        janelas.filter { it.isShown || it == raiz }.forEach { v ->
            val lp = v.layoutParams as? WindowManager.LayoutParams
            val dialogo = v != raiz && lp != null && lp.flags and WindowManager.LayoutParams.FLAG_DIM_BEHIND != 0
            if (dialogo) c.drawColor(Color.argb((lp!!.dimAmount * 255).toInt(), 0, 0, 0))
            // Diálogo: no meio da tela, como no celular
            val xy = if (dialogo) intArrayOf((raiz.width - v.width) / 2, (raiz.height - v.height) / 2)
                else IntArray(2).also { v.getLocationOnScreen(it) }
            c.save(); c.translate(xy[0].toFloat(), xy[1].toFloat()); v.draw(c); c.restore()
        }
        File(pasta).mkdirs()
        File(pasta, "$nome.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun clica(texto: String, parcial: Boolean = false) {
        // Relógio automático durante o toque (as versões novas do Compose esperam o gesto terminar)
        tela.mainClock.autoAdvance = true
        tela.onAllNodesWithText(texto, substring = parcial)[0].apply { runCatching { performScrollTo() } }.performClick()
        runCatching { tela.waitForIdle() }
        tela.mainClock.autoAdvance = false
        repeat(5) { tela.mainClock.advanceTimeByFrame() }
        tela.mainClock.advanceTimeBy(800)
    }

    private fun abrir(osParaAbrir: Int? = null, atualizacao: Boolean = false) {
        tela.setContent { TemaSyncronag { App(osParaAbrir = osParaAbrir); if (atualizacao) VerificarAtualizacao() } }
        tela.waitForIdle()
        // Relógio manual: cursor piscando e animações não travam o print
        tela.mainClock.autoAdvance = false
    }

    private fun adm() = servidor.entrar("Oficina Demo", "admin", "admin123")
    private fun tecnico() = servidor.entrar("Oficina Demo", "carlos", "carlos123")

    /** Uma OS aberta, do técnico Carlos, na etapa pedida. */
    private fun osNaEtapa(status: StatusOs): Int {
        val s = tecnico()
        val os = servidor.ordens(s).first { it.status.aberta && it.tecnicoId == s.usuarioId && it.status != StatusOs.Pronto }
        if (os.status != status) servidor.dados.let {
            val a = adm()
            servidor.mudarStatus(a, os.numero, status, "Andamento normal")
        }
        return os.numero
    }

    @Test fun p01_inicio() {
        adm(); abrir(); print("01_inicio_adm")
    }

    @Test fun p02_andamento() {
        adm(); abrir(); clica("Ver todas"); print("02_andamento")
        clica("Aguardando"); print("02b_andamento_aguardando")
    }

    @Test fun p03_os_etapas_e_avancar() {
        val n = osNaEtapa(StatusOs.EmDiagnostico)
        tecnico(); abrir(n)
        print("03_os_linha_de_etapas")
        clica("Avançar:", parcial = true); print("04_confirmar_avancar")
    }

    @Test fun p05_tecnico_pede_volta() {
        val n = osNaEtapa(StatusOs.EmManutencao)
        tecnico(); abrir(n)
        clica("‹ Pedir para voltar etapa"); print("05_tecnico_pede_voltar_etapa")
    }

    @Test fun p06_adm_autoriza_volta() {
        val n = osNaEtapa(StatusOs.EmManutencao)
        servidor.pedirVoltaEtapa(tecnico(), n, "Cliente pediu novo diagnóstico da bateria")
        adm(); abrir(n); print("06_adm_autoriza_ou_recusa")
    }

    @Test fun p07_menu_acompanhamento() {
        servidor.definirPluginCliente(servidor.entrar("SYNCRONAG", "suporte", "syncro123"), emp, PLUGIN_ACOMPANHAMENTO, true)
        val n = osNaEtapa(StatusOs.EmManutencao)
        adm(); abrir(n)
        tela.mainClock.autoAdvance = true
        tela.onNodeWithContentDescription("Mais opções da OS").performClick(); tela.waitForIdle(); print("07_menu_enviar_acompanhamento")
    }

    @Test fun p08_os_registrada() {
        val s = tecnico()
        val os = servidor.ordens(s).first()
        tela.setContent { TemaSyncronag { OsSalva(os, s, {}, {}) } }
        tela.waitForIdle()
        print("08_os_registrada_com_sucesso")
    }

    @Test fun p09_avisos() {
        val n = osNaEtapa(StatusOs.EmManutencao)
        servidor.pedirVoltaEtapa(tecnico(), n, "Cliente pediu novo diagnóstico")
        adm(); abrir(); clica("Mais"); clica("Avisos", parcial = true); print("09_avisos_urgentes_e_dia_a_dia")
    }

    @Test fun p10_configuracoes() {
        adm(); abrir(); clica("Mais"); clica("Configurações")
        runCatching { tela.onNodeWithText("Notificações neste celular").performScrollTo() }
        print("10_config_notificacoes")
    }

    @Config(qualifiers = "w411dp-h2400dp-xxhdpi")
    @Test fun p11_graficos() {
        adm(); abrir(); clica("Gráficos"); print("11_graficos")
    }

    @Test fun p13_suporte() {
        servidor.entrar("SYNCRONAG", "suporte", "syncro123"); abrir(); print("13_suporte_inicio")
        clica("Clientes", parcial = true); print("14_suporte_clientes")
        clica("Oficina Demo"); print("15_suporte_ficha_cliente")
    }

    /** Suporte com o código no celular: entrada, lista de celulares e ativação (servidor de mentira). */
    @Test fun p15_codigo_celular() {
        val f = ServidorFalso().apply {
            tabelas["empresas"] = mutableListOf(org.json.JSONObject().put("codigo", "syncronag").put("nome", "SYNCRONAG").put("ativa", true))
            tabelas["perfis"] = mutableListOf(org.json.JSONObject().put("id", "sup-1").put("empresa", "syncronag").put("login", "suporte").put("nome", "Suporte").put("papel", "SUPORTE").put("ativo", true).put("unidade", org.json.JSONObject.NULL))
            senhas["sup-1"] = "suporte123"; codigos["sup-1"] = "123456"
        }
        val s = Servidor(ArmazenamentoNuvem(ArmazenamentoMemoria(), f, { it.run() }), null, f)
        val sup = s.entrar("SYNCRONAG", "suporte", "suporte123", "123456")
        tela.setContent { TemaSyncronag { TelaCelular(s, sup) {} } }
        tela.waitForIdle(); Thread.sleep(300); tela.waitForIdle(); print("15b_codigo_celulares")
        clica("Adicionar"); Thread.sleep(300); tela.waitForIdle(); print("15c_codigo_ativar")
    }
    @Test fun p16_atualizacao() {
        Atualizacao.simulada = Atualizacao.Nova(56, "v56", "Sincronização inteligente e fotos na nuvem", "")
        try { adm(); abrir(atualizacao = true); tela.mainClock.autoAdvance = true; tela.waitForIdle(); print("16_popup_atualizacao") } finally { Atualizacao.simulada = null }
    }

    private fun clientesDemo() {
        val a = adm()
        val c1 = servidor.salvarClienteOficina(a, Cliente("", "Cooperativa Vale", documento = "11.222.333/0001-81", telefone = "(17) 98888-1212"))
        servidor.salvarEquipamento(a, c1.id, EquipamentoCliente("", "DJI Mavic 3M", "M3M-5521", "2023"))
        servidor.salvarEquipamento(a, c1.id, EquipamentoCliente("", "DJI Agras T40", "1581F45"))
        val c2 = servidor.salvarClienteOficina(a, Cliente("", "Agropecuária Rio Verde", telefone = "(34) 99777-0000"))
        servidor.salvarEquipamento(a, c2.id, EquipamentoCliente("", "XAG P100", "7781XP"))
        servidor.salvarClienteOficina(a, Cliente("", "Fazenda Boa Vista", documento = "529.982.247-25", telefone = "(16) 99999-0000"))
    }

    @Test fun p17_clientes() {
        clientesDemo(); adm(); abrir(); clica("Mais"); clica("Clientes e frota"); print("17_clientes_lista")
        clica("Cooperativa Vale"); print("18_cliente_ficha")
    }

    @Test fun p19_os_com_cliente() {
        clientesDemo(); tecnico(); abrir(); clica("Registrar OS")
        tela.onAllNodes(androidx.compose.ui.test.hasSetTextAction())[1].performTextInput("Coop")
        repeat(20) { tela.mainClock.advanceTimeByFrame() }
        tela.mainClock.advanceTimeBy(800)
        clica("Escolher"); print("19_os_escolher_cliente")
    }

    // ---------- Auditoria visual: telas inteiras (altura grande) ----------
    private fun ligarPlugins(vararg ids: String) {
        val sup = servidor.entrar("SYNCRONAG", "suporte", "syncro123")
        ids.forEach { servidor.definirPluginCliente(sup, emp, it, true) }
    }
    private fun volta() { tela.activity.onBackPressedDispatcher.onBackPressed(); tela.mainClock.advanceTimeBy(800) }

    @Config(qualifiers = "w411dp-h1800dp-xxhdpi")
    @Test fun v01_login() { tela.setContent { TemaSyncronag { App() } }; tela.waitForIdle(); tela.mainClock.autoAdvance = false; print("v01_login") }

    @Config(qualifiers = "w411dp-h1800dp-xxhdpi")
    @Test fun v02_inicio_tecnico() { ligarPlugins("estoque", "clientes"); tecnico(); abrir(); print("v02_inicio_tecnico") }

    @Config(qualifiers = "w411dp-h1800dp-xxhdpi")
    @Test fun v03_inicio_adm_todos() { ligarPlugins("estoque", "clientes", "acompanhamento", "fotos"); adm(); abrir(); clica("Mais"); print("v03_inicio_adm_plugins") }

    @Config(qualifiers = "w411dp-h2600dp-xxhdpi")
    @Test fun v04_registrar() { ligarPlugins("fotos"); tecnico(); abrir(); clica("Registrar OS"); print("v04_registrar_os") }

    @Config(qualifiers = "w411dp-h2600dp-xxhdpi")
    @Test fun v05_os_pronta_e_entregue() {
        val s = adm()
        val pronta = servidor.ordens(s).first { it.status == StatusOs.Pronto }
        abrir(pronta.numero); print("v05_os_pronta")
    }

    @Config(qualifiers = "w411dp-h2600dp-xxhdpi")
    @Test fun v07_finalizar() {
        val n = osNaEtapa(StatusOs.EmManutencao); tecnico(); abrir(n)
        clica("Avançar:", parcial = true); clica("Sim, avançar"); print("v07_finalizar")
    }

    @Config(qualifiers = "w411dp-h2600dp-xxhdpi")
    @Test fun v08_entregar() {
        val s = adm(); val pronta = servidor.ordens(s).first { it.status == StatusOs.Pronto }
        abrir(pronta.numero); clica("Avançar:", parcial = true); clica("Sim, avançar"); print("v08_entregar")
    }

    @Config(qualifiers = "w411dp-h1800dp-xxhdpi")
    @Test fun v23_relatorios_periodo() { adm(); abrir(); clica("Mais"); clica("Relatórios"); print("v23_relatorios_periodo") }
    @Test fun v24_relatorios_cliente() {
        val cliente = servidor.ordens(adm()).groupBy { it.cliente }.maxBy { it.value.size }.key
        adm(); abrir(); clica("Mais"); clica("Relatórios"); clica("Por cliente")
        tela.mainClock.autoAdvance = true
        tela.onAllNodes(androidx.compose.ui.test.hasSetTextAction())[0].performTextInput(cliente.take(4))
        tela.waitForIdle(); tela.mainClock.autoAdvance = false
        clica(cliente); print("v24_relatorios_cliente")
    }
    @Test fun v25_abertura() {
        tela.mainClock.autoAdvance = false
        tela.setContent { TemaSyncronag { AberturaApp(primeiraVez = true) {} } }
        tela.mainClock.advanceTimeBy(250); print("v25a_abertura_inicio")
        tela.mainClock.advanceTimeBy(2500); print("v25_abertura")
    }
    @Test fun v26_ferramentas() {
        adm(); abrir()
        tela.mainClock.autoAdvance = true
        tela.onNodeWithContentDescription("Ferramentas da OS").performClick(); tela.waitForIdle()
        tela.mainClock.autoAdvance = false; tela.mainClock.advanceTimeBy(800); print("v26_ferramentas")
    }
    @Test fun v09_registros() { adm(); abrir(); clica("Histórico"); print("v09_registros") }

    @Config(qualifiers = "w411dp-h2200dp-xxhdpi")
    @Test fun v10_config() { adm(); abrir(); clica("Mais"); clica("Configurações"); print("v10_configuracoes") }

    @Config(qualifiers = "w411dp-h2200dp-xxhdpi")
    @Test fun v11_equipe_regras() {
        adm(); abrir(); clica("Mais"); clica("Configurações"); clica("Técnicos e unidades"); print("v11_equipe")

    }

    @Config(qualifiers = "w411dp-h2200dp-xxhdpi")
    @Test fun v12_regras() { adm(); abrir(); clica("Mais"); clica("Configurações"); clica("Regras da oficina"); print("v12_regras") }

    @Config(qualifiers = "w411dp-h1800dp-xxhdpi")
    @Test fun v13_plugins() { adm(); abrir(); clica("Mais"); clica("Plugins"); print("v13_plugins") }

    @Config(qualifiers = "w411dp-h2200dp-xxhdpi")
    @Test fun v14_estoque_financeiro() {
        ligarPlugins("estoque"); adm(); abrir(); clica("Mais"); clica("Financeiro"); print("v15_financeiro")
    }

    @Config(qualifiers = "w411dp-h1800dp-xxhdpi")
    @Test fun v16_auditoria() { adm(); abrir(); clica("Mais"); clica("Auditoria"); print("v16_auditoria") }

    @Config(qualifiers = "w411dp-h1800dp-night-xxhdpi")
    @Test fun v17_escuro() { adm(); abrir(); print("v17_inicio_escuro") }

    @Config(qualifiers = "w411dp-h1800dp-night-xxhdpi")
    @Test fun v18_escuro_os() { val n = osNaEtapa(StatusOs.EmManutencao); adm(); abrir(n); print("v18_os_escuro") }

    @Config(qualifiers = "w411dp-h2200dp-night-xxhdpi")
    @Test fun v19_escuro_graficos() { adm(); abrir(); clica("Gráficos"); print("v19_graficos_escuro") }

    @Config(qualifiers = "w320dp-h1400dp-xhdpi")
    @Test fun v20_tela_pequena() { val n = osNaEtapa(StatusOs.EmManutencao); tecnico(); abrir(n); print("v20_os_tela_pequena") }

    @Config(qualifiers = "w411dp-h1800dp-xxhdpi")
    @Test fun v21_suporte_ficha() {
        servidor.entrar("SYNCRONAG", "suporte", "syncro123"); abrir(); clica("Clientes", parcial = true); clica("Oficina Demo")
        clica("Usuários"); print("v21_suporte_usuarios"); clica("Plugins"); print("v22_suporte_plugins")
    }
}
