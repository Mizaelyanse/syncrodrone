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
        tela.onAllNodesWithText(texto, substring = parcial)[0].apply { runCatching { performScrollTo() } }.performClick()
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
        adm(); abrir(); clica("OS em andamento"); print("02_andamento")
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
        adm(); abrir(); clica("Avisos"); print("09_avisos_urgentes_e_dia_a_dia")
    }

    @Test fun p10_configuracoes() {
        adm(); abrir(); clica("Mais opções"); clica("Configurações")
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
        clientesDemo(); adm(); abrir(); clica("Clientes e frota"); print("17_clientes_lista")
        clica("Cooperativa Vale"); print("18_cliente_ficha")
    }

    @Test fun p19_os_com_cliente() {
        clientesDemo(); tecnico(); abrir(); clica("Registrar OS")
        tela.onNodeWithText("Cliente (digite para buscar no cadastro)").performTextInput("Coop")
        tela.mainClock.advanceTimeBy(800)
        clica("Escolher"); print("19_os_escolher_cliente")
    }
}
