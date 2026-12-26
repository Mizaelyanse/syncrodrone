package com.syncronag.app

import androidx.compose.foundation.layout.fillMaxHeight
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.material3.TextButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.AlertDialog
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp


/** Ícone de gráfico de barras (desenhado aqui, o pacote básico de ícones não tem). */
internal val IconeGrafico: ImageVector by lazy {
    ImageVector.Builder("grafico", 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = androidx.compose.ui.graphics.SolidColor(Color.Black)) {
            moveTo(4f, 20f); lineTo(4f, 12f); lineTo(8f, 12f); lineTo(8f, 20f); close()
            moveTo(10f, 20f); lineTo(10f, 4f); lineTo(14f, 4f); lineTo(14f, 20f); close()
            moveTo(16f, 20f); lineTo(16f, 9f); lineTo(20f, 9f); lineTo(20f, 20f); close()
        }
    }.build()
}

private fun iconeDe(nome: String, caminho: String): ImageVector =
    ImageVector.Builder(nome, 24.dp, 24.dp, 24f, 24f).apply {
        addPath(androidx.compose.ui.graphics.vector.PathParser().parsePathString(caminho).toNodes(),
            fill = androidx.compose.ui.graphics.SolidColor(Color.Black))
    }.build()

/** Estoque: caixa de peças. */
internal val IconeEstoque: ImageVector by lazy {
    iconeDe("estoque", "M20,2H4C3,2 2,2.9 2,4v3.01c0,0.72 0.43,1.34 1,1.69V20c0,1.1 1.1,2 2,2h14c0.9,0 2,-0.9 2,-2V8.7c0.57,-0.35 1,-0.97 1,-1.69V4C22,2.9 21,2 20,2zM15,14H9v-2h6V14zM20,7H4V4h16V7z")
}

/** Relatórios: folha com linhas de texto. */
internal val IconeRelatorio: ImageVector by lazy {
    iconeDe("relatorio", "M14,2H6C4.9,2 4,2.9 4,4v16c0,1.1 0.89,2 1.99,2H18c1.1,0 2,-0.9 2,-2V8L14,2zM16,18H8v-2h8V18zM16,14H8v-2h8V14zM13,9V3.5L18.5,9H13z")
}

/** Plugins: peça de encaixe. */
internal val IconePlugins: ImageVector by lazy {
    iconeDe("plugins", "M20.5,11H19V7c0,-1.1 -0.9,-2 -2,-2h-4V3.5C13,2.12 11.88,1 10.5,1S8,2.12 8,3.5V5H4c-1.1,0 -1.99,0.9 -1.99,2v3.8H3.5c1.49,0 2.7,1.21 2.7,2.7s-1.21,2.7 -2.7,2.7H2V20c0,1.1 0.9,2 2,2h3.8v-1.5c0,-1.49 1.21,-2.7 2.7,-2.7 1.49,0 2.7,1.21 2.7,2.7V22H17c1.1,0 2,-0.9 2,-2v-4h1.5c1.38,0 2.5,-1.12 2.5,-2.5S21.88,11 20.5,11z")
}

/** Ícone de cifrão/moeda (desenhado aqui). */
internal val IconeFinanceiro: ImageVector by lazy {
    ImageVector.Builder("financeiro", 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = androidx.compose.ui.graphics.SolidColor(Color.Black)) {
            // Cédula: retângulo com um círculo no meio
            moveTo(2f, 6f); lineTo(22f, 6f); lineTo(22f, 18f); lineTo(2f, 18f); close()
            moveTo(4f, 8f); lineTo(4f, 16f); lineTo(20f, 16f); lineTo(20f, 8f); close()
            moveTo(12f, 9f); arcTo(3f, 3f, 0f, true, true, 12f, 15f); arcTo(3f, 3f, 0f, true, true, 12f, 9f); close()
        }
    }.build()
}


/** Tela com barra de título e botão de voltar. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TelaComVoltar(
    titulo: String,
    voltar: () -> Unit,
    conteudo: @Composable () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(titulo) },
                navigationIcon = {
                    IconButton(onClick = voltar) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Voltar")
                    }
                },
            )
        },
    ) { margens ->
        Column(
            Modifier
                .padding(margens)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
        ) { conteudo() }
    }
}

@Composable
fun TelaEmConstrucao(titulo: String, texto: String, voltar: () -> Unit) {
    TelaComVoltar(titulo, voltar) {
        Text("Em construção", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(8.dp))
        Text(texto, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
fun TelaConfiguracoes(
    sessao: Sessao,
    voltar: () -> Unit,
    abrirEquipe: () -> Unit,
    abrirRegras: () -> Unit,
    trocarLogo: (android.net.Uri) -> Boolean,
    /** Troca a própria senha (atual, nova, repetir): null = ok; senão, a mensagem de erro. */
    trocarSenha: (String, String, String) -> String?,
    pedirExclusao: (String, String) -> String?,
    sair: () -> Unit,
) {
    var vendoPolitica by remember { mutableStateOf(false) }
    var excluindo by remember { mutableStateOf(false) }
    var trocandoSenha by remember { mutableStateOf(false) }
    var avisoSenha by remember { mutableStateOf<String?>(null) }
    var versaoLogo by remember { mutableIntStateOf(0) }
    var avisoLogo by remember { mutableStateOf<String?>(null) }
    val escolherLogo = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            avisoLogo = if (trocarLogo(uri)) { versaoLogo++; "Logo atualizada." } else "Não foi possível usar essa imagem."
        }
    }
    TelaComVoltar("Configurações", voltar) {
        Row(Modifier.padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            LogoEmpresa(sessao.empresa, 64.dp, versao = versaoLogo)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(sessao.empresaNome, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    "Logo usada no app e nos PDFs.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        // Trocar a logo: pelo suporte SYNCRONAG (a logo na nuvem vale para todos os celulares da empresa)
        if (sessao.pode(Permissao.TECNICOS)) {
            Card(
                onClick = abrirEquipe,
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text("Técnicos e unidades", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text("Unidades, técnicos, senhas e bloqueio", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        if (sessao.pode(Permissao.REGRAS)) {
            Card(
                onClick = abrirRegras,
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text("Regras da oficina", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text("Prazos, categorias de problema e checklist", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        // Empresa, nome e usuário: definidos pela SYNCRONAG (o ADM não altera)
        Linha("Empresa", sessao.empresaNome)
        Linha("Nome", sessao.nome)
        if (sessao.adm) {
            val ctxN = LocalContext.current
            Text("Notificações neste celular", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 8.dp))
            Text("Desligados não apitam, mas continuam em Avisos.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            CategoriaAviso.entries.forEach { c ->
                var ligado by remember { mutableStateOf(PreferenciasAviso.ativo(ctxN, c)) }
                Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(c.rotulo + if (c.urgente) " · urgente" else "", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    androidx.compose.material3.Switch(checked = ligado, onCheckedChange = { ligado = it; PreferenciasAviso.definir(ctxN, c, it) })
                }
            }
            Spacer(Modifier.height(12.dp))
        }
        Linha("Usuário", sessao.login)
        Linha("Perfil", sessao.papel.rotulo)
        val ctx = LocalContext.current
        val versao = ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "-"
        Linha("Versão", versao)
        Spacer(Modifier.height(24.dp))
        avisoSenha?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
        OutlinedButton(onClick = { trocandoSenha = true }, modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
            Text("Trocar minha senha")
        }
        TextButton(onClick = { vendoPolitica = true }) { Text("Política de privacidade") }
        TextButton(onClick = { excluindo = true }) { Text("Solicitar exclusão da minha conta", color = MaterialTheme.colorScheme.error) }
        OutlinedButton(onClick = sair, modifier = Modifier.fillMaxWidth()) {
            Text("Sair da conta")
        }
    }
    if (vendoPolitica) TelaPrivacidade { vendoPolitica = false }
    if (excluindo) {
        DialogoExclusaoConta(sessao.adm, pedirExclusao) { enviado ->
            excluindo = false
            if (enviado) avisoSenha = "Pedido de exclusão enviado à SYNCRONAG."
        }
    }
    if (trocandoSenha) DialogoTrocarSenha(
        trocarSenha, nota = "A senha também é a sua assinatura nas ordens de serviço.",
        fechar = { trocandoSenha = false }, trocou = { trocandoSenha = false; avisoSenha = "Senha alterada." },
    )
}

/** Troca a própria senha, confirmando a atual. Usado pelos clientes e pelo suporte. */
@Composable
fun DialogoTrocarSenha(trocarSenha: (String, String, String) -> String?, nota: String?, fechar: () -> Unit, trocou: () -> Unit) {
    var trocando by remember { mutableStateOf(false) }
    val escopoSenha = rememberCoroutineScope()
    var atual by remember { mutableStateOf("") }
    var nova by remember { mutableStateOf("") }
    var repetir by remember { mutableStateOf("") }
    var erro by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = fechar,
        title = { Text("Trocar minha senha") },
        text = {
            Column {
                nota?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                listOf(
                    Triple("Senha atual", atual) { v: String -> atual = v },
                    Triple("Nova senha", nova) { v: String -> nova = v },
                    Triple("Repetir nova senha", repetir) { v: String -> repetir = v },
                ).forEach { (rotulo, valor, mudar) ->
                    OutlinedTextField(
                        value = valor, onValueChange = { mudar(it); erro = null },
                        label = { Text(rotulo) }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
                erro?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(enabled = !trocando, onClick = {
                trocando = true
                escopoSenha.launch {
                    erro = withContext(Dispatchers.IO) { trocarSenha(atual, nova, repetir) }
                    trocando = false
                    if (erro == null) trocou()
                }
            }) { Text(if (trocando) "Salvando…" else "Salvar") }
        },
        dismissButton = { TextButton(onClick = fechar) { Text("Cancelar") } },
    )
}

@Composable
fun Linha(rotulo: String, valor: String) {
    Column(Modifier.padding(vertical = 10.dp)) {
        Text(rotulo, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        Text(valor, style = MaterialTheme.typography.bodyLarge)
    }
    HorizontalDivider()
}

/** Linha de informação com o botão "Alterar". */
@Composable
fun LinhaEditavel(rotulo: String, valor: String, alterar: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
            Text(rotulo, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Text(valor, style = MaterialTheme.typography.bodyLarge)
        }
        TextButton(onClick = alterar) { Text("Alterar") }
    }
    HorizontalDivider()
}

/** Pede um texto e salva; [salvar] devolve null se deu certo ou a mensagem de erro. */
@Composable
fun DialogoTexto(titulo: String, inicial: String, explicacao: String, salvar: (String) -> String?, fechar: () -> Unit) {
    var texto by remember { mutableStateOf(inicial) }
    var erro by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = fechar,
        title = { Text(titulo) },
        text = {
            Column {
                Text(explicacao, style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    value = texto,
                    onValueChange = { texto = it; erro = null },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
                erro?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = { TextButton(onClick = { erro = salvar(texto); if (erro == null) fechar() }) { Text("Salvar") } },
        dismissButton = { TextButton(onClick = fechar) { Text("Cancelar") } },
    )
}

/** Avisos do ADM: o que os técnicos fizeram. Toque abre a OS. */
@Composable
fun TelaAvisos(servidor: Servidor, sessao: Sessao, voltar: () -> Unit, abrirOs: (Int) -> Unit) {
    val avisos = remember { servidor.avisos(sessao.empresa).sortedByDescending { it.em } }
    // Ao abrir a tela, todos ficam lidos
    androidx.compose.runtime.LaunchedEffect(Unit) { servidor.marcarAvisosLidos(sessao) }
    val dh = java.text.SimpleDateFormat("dd/MM 'às' HH:mm", java.util.Locale("pt", "BR"))
    val (urgentes, informativos) = avisos.partition { it.categoria.urgente }
    TelaComVoltar("Avisos", voltar) {
        if (avisos.isEmpty()) Text("Nenhum aviso ainda.")
        @Composable
        fun cartao(a: Aviso, urgente: Boolean) {
            Card(
                onClick = { if (a.numero > 0) abrirOs(a.numero) },
                colors = CardDefaults.cardColors(
                    containerColor = when {
                        urgente && !a.lido -> Color(0xFFFFF0D9)
                        urgente -> Color(0xFFFFF8EE)
                        else -> MaterialTheme.colorScheme.surfaceVariant
                    },
                ),
                modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
            ) {
                Row(Modifier.height(androidx.compose.foundation.layout.IntrinsicSize.Min)) {
                    // Marca laranja: precisa de atenção
                    if (urgente) Box(Modifier.width(5.dp).fillMaxHeight().background(Color(0xFFF47230)))
                    Column(Modifier.padding(14.dp).weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(a.titulo, fontWeight = if (a.lido) FontWeight.Normal else FontWeight.Bold, modifier = Modifier.weight(1f))
                            Text(dh.format(a.em), style = MaterialTheme.typography.bodySmall)
                        }
                        Text(a.texto, style = MaterialTheme.typography.bodyMedium,
                            color = if (urgente) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        if (urgentes.isNotEmpty()) {
            Text("Precisam de atenção", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                color = Color(0xFFB4521A), modifier = Modifier.padding(bottom = 8.dp))
            urgentes.forEach { cartao(it, true) }
        }
        if (informativos.isNotEmpty()) {
            Text("Dia a dia", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 12.dp, bottom = 8.dp))
            informativos.forEach { cartao(it, false) }
        }
    }
}
