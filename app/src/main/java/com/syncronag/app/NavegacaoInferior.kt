package com.syncronag.app

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/* Navegação no estilo "barra de baixo": Início · Histórico · [ferramentas] · Gráficos/Andamento · Mais. */

/** Altura da barra (sem a faixa de navegação do celular): o conteúdo das abas deixa esse espaço livre. */
val ALTURA_BARRA = 72.dp

/** Telas que mostram a barra de baixo (as abas). As outras ocupam a tela toda, com "voltar". */
fun mostraBarra(tela: Tela) = tela in setOf(Tela.Inicio, Tela.Registros, Tela.Graficos, Tela.Andamento, Tela.Mais)

/** Terceira aba: Gráficos para quem tem a permissão; para os outros, OS em andamento. */
private fun terceiraAba(sessao: Sessao) =
    if (sessao.pode(Permissao.GRAFICOS)) Triple(Tela.Graficos, "Gráficos", IconeGrafico) else Triple(Tela.Andamento, "Andamento", Icons.Filled.Build)

@Composable
fun BarraInferior(sessao: Sessao, tela: Tela, abrir: (Tela) -> Unit, abrirFerramentas: () -> Unit, modifier: Modifier = Modifier) {
    val (t3, r3, i3) = terceiraAba(sessao)
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
        Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 12.dp, modifier = Modifier.fillMaxWidth()) {
            Row(
                Modifier.fillMaxWidth().navigationBarsPadding().height(ALTURA_BARRA).padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ItemBarra("Início", Icons.Filled.Home, tela == Tela.Inicio, Modifier.weight(1f)) { abrir(Tela.Inicio) }
                ItemBarra("Histórico", Icons.AutoMirrored.Filled.List, tela == Tela.Registros, Modifier.weight(1f)) { abrir(Tela.Registros) }
                Spacer(Modifier.weight(1f)) // lugar do botão central
                ItemBarra(r3, i3, tela == t3, Modifier.weight(1f)) { abrir(t3) }
                ItemBarra("Mais", Icons.Filled.Menu, tela == Tela.Mais, Modifier.weight(1f)) { abrir(Tela.Mais) }
            }
        }
        // Botão central, maior e saltado para cima: abre as ferramentas da OS
        Box(
            Modifier
                .navigationBarsPadding()
                .padding(bottom = ALTURA_BARRA - 40.dp)
                .size(68.dp)
                .shadow(10.dp, CircleShape)
                .background(AzulMarca, CircleShape)
                .clickable(role = Role.Button, onClickLabel = "Abrir ferramentas") { abrirFerramentas() }
                .semantics { contentDescription = "Ferramentas da OS" },
            contentAlignment = Alignment.Center,
        ) {
            Image(painterResource(R.drawable.ic_logo_desenho), contentDescription = null, modifier = Modifier.size(74.dp))
        }
    }
}

@Composable
private fun ItemBarra(rotulo: String, icone: ImageVector, ativo: Boolean, modifier: Modifier, abrir: () -> Unit) {
    val cor = if (ativo) AzulMarca else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier.clickable(role = Role.Tab, onClickLabel = rotulo) { abrir() }.padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icone, contentDescription = null, tint = cor, modifier = Modifier.size(26.dp))
        Text(rotulo, color = cor, fontSize = 11.sp, fontWeight = if (ativo) FontWeight.Bold else FontWeight.Medium, maxLines = 1)
    }
}

/** Ferramentas do botão central: o que se faz com uma OS, e os atalhos do dia a dia. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolhaFerramentas(
    sessao: Sessao,
    abertas: Int,
    prontas: Int,
    estoqueAtivo: Boolean,
    clientesAtivo: Boolean,
    fechar: () -> Unit,
    abrir: (Tela) -> Unit,
) {
    val estado = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = fechar, sheetState = estado, containerColor = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 28.dp)) {
            Text("Ferramentas", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text("O que você quer fazer?", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(14.dp))
            Ferramenta("Registrar OS", "Entrada de um equipamento na oficina", Icons.Filled.Add, destaque = true) { fechar(); abrir(Tela.OrdemServico) }
            Ferramenta(
                "Avançar, finalizar ou entregar",
                if (abertas == 0) "Nenhuma OS aberta" else "${plural(abertas, "OS aberta", "OS abertas")} · ${plural(prontas, "pronta", "prontas")} para entrega",
                Icons.Filled.Build,
            ) { fechar(); abrir(Tela.Andamento) }
            if (clientesAtivo) Ferramenta("Clientes e frota", "Cadastro e equipamentos de cada cliente", Icons.Filled.Person) { fechar(); abrir(Tela.Clientes) }
            if (estoqueAtivo) Ferramenta("Estoque", "Peças, entradas e saldo", IconeEstoque) { fechar(); abrir(Tela.Estoque) }
            if (sessao.pode(Permissao.PLANILHAS)) Ferramenta("Relatórios", "PDF e Excel por período, frota ou cliente", IconeRelatorio) { fechar(); abrir(Tela.Relatorios) }
        }
    }
}

@Composable
private fun Ferramenta(titulo: String, detalhe: String, icone: ImageVector, destaque: Boolean = false, abrir: () -> Unit) {
    Surface(
        onClick = abrir,
        shape = RoundedCornerShape(16.dp),
        color = if (destaque) AzulMarca else MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(44.dp).background(if (destaque) Color.White.copy(alpha = 0.18f) else AzulMarca.copy(alpha = 0.10f), RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center,
            ) { Icon(icone, contentDescription = null, tint = if (destaque) Color.White else AzulMarca, modifier = Modifier.size(26.dp)) }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(titulo, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium, color = if (destaque) Color.White else MaterialTheme.colorScheme.onSurface)
                Text(detalhe, style = MaterialTheme.typography.bodySmall, color = if (destaque) Color.White.copy(alpha = 0.85f) else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** "Mais": quem está logado e todos os menus que não estão na barra. */
@Composable
fun TelaMais(
    sessao: Sessao,
    estoqueAtivo: Boolean,
    clientesAtivo: Boolean,
    avisosNovos: Int,
    abrir: (Tela) -> Unit,
    verPolitica: () -> Unit,
    sair: () -> Unit,
) {
    val itens = buildList {
        add(Triple(Tela.Andamento, "OS em andamento", Icons.Filled.Build))
        if (sessao.adm) add(Triple(Tela.Avisos, if (avisosNovos > 0) "Avisos · ${plural(avisosNovos, "novo", "novos")}" else "Avisos", Icons.Filled.Notifications))
        if (sessao.pode(Permissao.GRAFICOS)) add(Triple(Tela.Graficos, "Gráficos", IconeGrafico))
        if (sessao.pode(Permissao.PLANILHAS)) add(Triple(Tela.Relatorios, "Relatórios", IconeRelatorio))
        if (clientesAtivo) add(Triple(Tela.Clientes, "Clientes e frota", Icons.Filled.Person))
        if (estoqueAtivo) add(Triple(Tela.Estoque, "Estoque", IconeEstoque))
        if (sessao.pode(Permissao.FINANCEIRO) && estoqueAtivo) add(Triple(Tela.Financeiro, "Financeiro", IconeFinanceiro))
        if (sessao.pode(Permissao.PLUGINS)) add(Triple(Tela.Plugins, "Plugins", IconePlugins))
        if (sessao.pode(Permissao.AUDITORIA)) add(Triple(Tela.Auditoria, "Auditoria", IconeRelatorio))
        add(Triple(Tela.Configuracoes, "Configurações", Icons.Filled.Settings))
    }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).verticalScroll(rememberScrollState())) {
        TopoUsuario(sessao, avisosNovos = -1) {}
        FolhaBranca(topo = 12.dp) {
            itens.forEach { (t, r, i) -> LinhaMenu(r, i) { abrir(t) } }
            LinhaMenu("Política de privacidade", Icons.Filled.Lock) { verPolitica() }
            Spacer(Modifier.height(18.dp))
            Text(
                "Sair da conta", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.fillMaxWidth().clickable { sair() }.padding(vertical = 14.dp),
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun LinhaMenu(texto: String, icone: ImageVector, abrir: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { abrir() }.padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icone, contentDescription = null, tint = AzulMarca, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(16.dp))
        Text(texto, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    HorizontalDivider()
}

/**
 * Topo azul com a logo branca, o nome de quem está logado e "empresa · @usuário".
 * [avisosNovos] >= 0 mostra o sino (ADM); -1 esconde.
 */
@Composable
fun TopoUsuario(sessao: Sessao, avisosNovos: Int, abrirAvisos: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(AzulMarca).statusBarsPadding().padding(start = 12.dp, end = 16.dp, top = 8.dp, bottom = 50.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(painterResource(R.drawable.ic_logo_desenho), contentDescription = "SYNCRONAG", modifier = Modifier.size(64.dp))
        Column(Modifier.weight(1f).offset(x = (-6).dp)) {
            Text(sessao.nome, color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${sessao.empresaNome} · @${sessao.login}", color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (avisosNovos >= 0) {
            Box(
                Modifier.size(46.dp).background(Color.White, CircleShape).clickable(onClickLabel = "Avisos") { abrirAvisos() }
                    .semantics { contentDescription = if (avisosNovos > 0) "Avisos: $avisosNovos novos" else "Avisos" },
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.Notifications, contentDescription = null, tint = AzulMarca, modifier = Modifier.size(24.dp))
                if (avisosNovos > 0) Box(Modifier.align(Alignment.TopEnd).padding(top = 9.dp, end = 10.dp).size(10.dp).background(Color(0xFFE53935), CircleShape))
            }
        }
    }
}
