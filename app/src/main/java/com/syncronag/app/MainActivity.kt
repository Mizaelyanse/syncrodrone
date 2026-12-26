package com.syncronag.app

import android.Manifest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.runtime.rememberCoroutineScope
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen

/** Telas do app. Novos menus entram aqui. */
enum class Tela { Inicio, OrdemServico, Andamento, Registros, Graficos, Financeiro, Estoque, Plugins, Configuracoes, Equipe, Regras, Avisos, Auditoria, Clientes, Relatorios, Mais }

class MainActivity : ComponentActivity() {
    // OS pedida pela notificação tocada
    private val osParaAbrir = mutableStateOf<Int?>(null)
    // Conta as voltas ao app, para checar avisos novos
    private val retomadas = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        lerIntent(intent)
        Thread { runCatching { Pdf.limparAntigos(this) } }.start()
        setContent {
            TemaSyncronag {
                // Abertura: logo SYNCRONAG no fundo branco ("Criado por SYNCRONAG" só na primeira vez)
                val primeiraVez = rememberSaveable { !Abertura.jaVista(this) }
                var abertura by rememberSaveable { mutableStateOf(true) }
                if (abertura) {
                    AberturaApp(primeiraVez) { Abertura.marcarVista(this); abertura = false }
                } else {
                    App(osParaAbrir.value, { osParaAbrir.value = null }, retomadas.intValue)
                    VerificarAtualizacao(retomadas.intValue) // pop-up se houver versão nova (ao abrir e ao voltar ao app)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        lerIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        retomadas.intValue++
    }

    private fun lerIntent(i: Intent?) {
        val n = i?.getIntExtra(Notificacoes.EXTRA_OS, -1) ?: -1
        if (n > 0) osParaAbrir.value = n
    }
}

@Composable
fun App(osParaAbrir: Int? = null, consumirOs: () -> Unit = {}, retomadas: Int = 0) {
    val context = LocalContext.current
    val servidor = remember { Servidor.doApp(context) }
    var sessao by remember { mutableStateOf(servidor.sessaoAtual()) }
    var tela by rememberSaveable { mutableStateOf(Tela.Inicio) }
    // Guarda o que foi digitado numa tela enquanto se vai a outra
    val estados = rememberSaveableStateHolder()

    val escopo = rememberCoroutineScope()
    val s = sessao
    if (s == null) {
        TelaLogin(servidor) {
            tela = Tela.Inicio
            sessao = it
        }
        return
    }

    // ---------- Sincronia com o servidor: ao entrar, ao voltar ao app e a cada minuto ----------
    var versaoDados by remember { mutableIntStateOf(0) }
    var semInternet by remember { mutableStateOf(false) }
    LaunchedEffect(s.usuarioId, retomadas) {
        while (true) {
            val ok = withContext(Dispatchers.IO) { runCatching { servidor.atualizarDaNuvem(s) }.getOrDefault(false) }
            semInternet = !ok
            // Conta bloqueada/excluída no servidor: sai na hora
            if (ok && servidor.sessaoAtual() == null) {
                withContext(Dispatchers.IO) { runCatching { servidor.sair(forcar = true) } }
                sessao = null
                return@LaunchedEffect
            }
            versaoDados++
            delay(60_000)
        }
    }
    val faixaConexao = if (semInternet) {
        val n = servidor.pendentesDeEnvio()
        "Sem internet" + if (n > 0) ": " + plural(n, "alteração aguardando envio", "alterações aguardando envio") else ": mostrando os dados guardados no celular"
    } else null

    // Suporte SYNCRONAG: empresas clientes, pedidos de plugins, exclusões e ADMs travados
    if (s.suporte) {
        TelaSuporte(servidor, s) {
            escopo.launch {
                val r = withContext(Dispatchers.IO) { runCatching { servidor.sair() } }
                val erro = r.exceptionOrNull()
                if (erro is ErroServidor && erro !is SemConexao) {
                    android.widget.Toast.makeText(context, erro.message, android.widget.Toast.LENGTH_LONG).show()
                } else sessao = null
            }
        }
        return
    }
    var versaoPlugins by remember { mutableIntStateOf(0) }
    val estoqueAtivo = remember(versaoPlugins, tela, versaoDados) { servidor.pluginAtivo(s.empresa, "estoque") }
    val clientesAtivo = remember(versaoPlugins, tela, versaoDados) { servidor.clientesAtivo(s.empresa) }

    // ---------- Notificações do ADM ----------
    var avisosNovos by remember { mutableIntStateOf(0) }
    fun checarAvisos() {
        if (!s.adm) return
        servidor.verificarAtrasos(s)
        if (Notificacoes.permitido(context)) {
            // Só os tipos ligados apitam (os outros ficam só na lista de Avisos)
            Notificacoes.mostrar(context, servidor.avisosParaNotificar(s).filter { PreferenciasAviso.ativo(context, it.categoria) }, s.empresaNome)
        }
        avisosNovos = servidor.avisos(s.empresa).count { !it.lido }
    }
    val pedirPermissao = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { checarAvisos() }
    LaunchedEffect(s.usuarioId) {
        if (s.adm && Build.VERSION.SDK_INT >= 33 && !Notificacoes.permitido(context)) {
            pedirPermissao.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    LaunchedEffect(s.usuarioId, retomadas, tela, versaoDados) { checarAvisos() }
    // Pedido de avaliação na Play Store: só ADM, na tela inicial, depois de um bom uso
    LaunchedEffect(s.usuarioId, tela) {
        if (s.adm && tela == Tela.Inicio) {
            val activity = context as? android.app.Activity
            if (activity != null) {
                runCatching {
                    Avaliacao.talvezPedir(activity, servidor.ordens(s).count { it.status == StatusOs.Entregue })
                }
            }
        }
    }

    // Notificação tocada: abre a OS nos Registros
    var abrirNosRegistros by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(osParaAbrir) {
        if (osParaAbrir != null) {
            abrirNosRegistros = osParaAbrir
            estados.removeState(Tela.Registros.name)
            tela = Tela.Registros
            consumirOs()
        }
    }

    fun sairDaConta() {
        escopo.launch {
            val r = withContext(Dispatchers.IO) { runCatching { servidor.sair() } }
            val erro = r.exceptionOrNull()
            if (erro is ErroServidor && erro !is SemConexao) {
                android.widget.Toast.makeText(context, erro.message, android.widget.Toast.LENGTH_LONG).show()
                return@launch
            }
            // Nada do que foi digitado (buscas, formulários) passa para o próximo login
            Tela.entries.forEach { estados.removeState(it.name) }
            sessao = null
        }
    }

    fun ir(destino: Tela) {
        abrirNosRegistros = null
        // Voltando ao início, a OS começa limpa da próxima vez
        if (destino == Tela.Inicio) estados.removeState(Tela.OrdemServico.name)
        tela = destino
    }
    val voltar = { ir(if (tela == Tela.Equipe || tela == Tela.Regras) Tela.Configuracoes else Tela.Inicio) }
    BackHandler(enabled = tela != Tela.Inicio) { voltar() }

    // Regras da oficina (prazos, categorias, checklist) para todas as telas
    var versaoRegras by remember { mutableIntStateOf(0) }
    val regras = remember(s.empresa, versaoRegras) { servidor.regras(s.empresa) }
    var ferramentas by remember { mutableStateOf(false) }
    var vendoPolitica by remember { mutableStateOf(false) }
    val abertasAgora = servidor.ordens(s).filter { it.status.aberta && versaoDados >= 0 }
    CompositionLocalProvider(LocalRegras provides regras) {
      Box(Modifier.fillMaxSize()) {
        // Telas com a barra de baixo deixam o espaço dela livre
        Box(if (mostraBarra(tela)) Modifier.fillMaxSize().navigationBarsPadding().padding(bottom = ALTURA_BARRA) else Modifier.fillMaxSize()) {
        estados.SaveableStateProvider(tela.name) {
            when (tela) {
                Tela.Inicio -> TelaInicio(
                    s,
                    pendentes = if (s.adm && versaoDados >= 0) servidor.ordens(s).count { it.pendente || it.pedidoVolta != null } else 0,
                    abertas = abertasAgora,
                    faixaConexao = faixaConexao,
                    avisosNovos = avisosNovos,
                    abrir = { ir(it) },
                    abrirOs = { n ->
                        abrirNosRegistros = n
                        estados.removeState(Tela.Registros.name)
                        tela = Tela.Registros
                    },
                )
                Tela.Mais -> TelaMais(s, estoqueAtivo, clientesAtivo, avisosNovos, abrir = { ir(it) }, verPolitica = { vendoPolitica = true }, sair = { sairDaConta() })
                Tela.OrdemServico -> TelaOrdemServico(servidor, s, voltar)
                Tela.Andamento -> TelaRegistros(servidor, s, voltar, abaInicial = "andamento")
                Tela.Registros -> TelaRegistros(servidor, s, voltar, abrirInicial = abrirNosRegistros)
                Tela.Graficos -> TelaGraficos(servidor, s, voltar)
                Tela.Relatorios -> TelaRelatorios(servidor, s, voltar)
                Tela.Regras -> TelaRegras(servidor, s, { ir(Tela.Configuracoes) }) { versaoRegras++ }
                Tela.Plugins -> TelaPlugins(servidor, s, voltar) { versaoPlugins++ }
                Tela.Estoque -> TelaEstoque(servidor, s, voltar)
                Tela.Clientes -> TelaClientes(servidor, s, voltar) { n ->
                    abrirNosRegistros = n
                    estados.removeState(Tela.Registros.name)
                    tela = Tela.Registros
                }
                Tela.Financeiro -> TelaFinanceiro(servidor, s, voltar) { n ->
                    abrirNosRegistros = n
                    estados.removeState(Tela.Registros.name)
                    tela = Tela.Registros
                }
                Tela.Auditoria -> TelaAuditoria(servidor, s, voltar) { n ->
                    abrirNosRegistros = n
                    estados.removeState(Tela.Registros.name)
                    tela = Tela.Registros
                }
                Tela.Avisos -> TelaAvisos(servidor, s, voltar) { n ->
                    abrirNosRegistros = n
                    estados.removeState(Tela.Registros.name)
                    tela = Tela.Registros
                }
                Tela.Configuracoes -> TelaConfiguracoes(
                    sessao = s,
                    voltar = voltar,
                    abrirEquipe = { ir(Tela.Equipe) },
                    abrirRegras = { ir(Tela.Regras) },
                    trocarLogo = { servidor.definirLogo(context, s, it) },
                    pedirExclusao = { contato, motivo ->
                        try { servidor.pedirExclusaoConta(s, contato, motivo); null } catch (e: ErroServidor) { e.message }
                    },
                    trocarSenha = { atual, nova, repetir ->
                        try { servidor.trocarMinhaSenha(s, atual, nova, repetir); null } catch (e: ErroServidor) { e.message }
                    },
                    sair = { sairDaConta() },
                )
                Tela.Equipe -> TelaEquipe(servidor, s, voltar)
            }
        }
        }
        if (mostraBarra(tela)) BarraInferior(s, tela, abrir = { ir(it) }, abrirFerramentas = { ferramentas = true }, modifier = Modifier.align(Alignment.BottomCenter))
        if (ferramentas) FolhaFerramentas(
            s, abertas = abertasAgora.size, prontas = abertasAgora.count { it.status == StatusOs.Pronto },
            estoqueAtivo = estoqueAtivo, clientesAtivo = clientesAtivo, fechar = { ferramentas = false }, abrir = { ir(it) },
        )
        if (vendoPolitica) TelaPrivacidade { vendoPolitica = false }
      }
    }
}
