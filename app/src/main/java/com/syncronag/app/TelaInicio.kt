package com.syncronag.app

import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Button
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight

import androidx.compose.material.icons.filled.Person
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Azul da marca (fixo, para o topo ficar igual no modo claro e escuro). */
val AzulMarca = Color(0xFF1877F2)

/**
 * Topo azul compacto: logo e nome SYNCRONAG lado a lado e, embaixo, em letra menor,
 * "Empresa / Usuário" de quem está logado ([subtitulo]; no login não tem).
 */
@Composable
fun CabecalhoSyncronag(subtitulo: String? = null) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(AzulMarca)
            .statusBarsPadding()
            // embaixo sobra só o que a folha branca cobre (36 dp) + um respiro
            .padding(top = 6.dp, bottom = 46.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
    Row(
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // o desenho tem margem própria: 56 dp de imagem dão uns 32 dp de logo
        Image(painterResource(R.drawable.ic_logo_desenho), contentDescription = null, modifier = Modifier.size(56.dp))
        Text(
            "SYNCRONAG",
            color = Color.White,
            fontSize = 24.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 2.sp,
        )
        Spacer(Modifier.width(12.dp)) // compensa a margem do desenho e centraliza o conjunto
    }
    subtitulo?.let {
        Text(
            it,
            color = Color.White.copy(alpha = 0.85f),
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 24.dp),
        )
    }
    }
}

/** Área branca de cantos arredondados que sobe por cima do topo azul. */
@Composable
fun FolhaBranca(topo: androidx.compose.ui.unit.Dp = 24.dp, conteudo: @Composable () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.background,
        shape = RoundedCornerShape(topStart = 36.dp, topEnd = 36.dp),
        modifier = Modifier.fillMaxWidth().offset(y = (-36).dp),
    ) {
        Column(Modifier.padding(start = 24.dp, end = 24.dp, top = topo, bottom = 24.dp)) { conteudo() }
    }
}

/** Botão flutuante no canto inferior direito, acima da barra do celular: abre a política de privacidade. */
@Composable
fun BoxScope.BotaoPrivacidade(abrir: () -> Unit) {
    Box(
        Modifier
            .align(Alignment.BottomEnd)
            .navigationBarsPadding()
            .padding(bottom = 20.dp)
            .size(52.dp)
            .background(AzulMarca, RoundedCornerShape(topStart = 12.dp, bottomStart = 12.dp))
            .clickable(role = Role.Button, onClickLabel = "Abrir política de privacidade") { abrir() }
            .semantics { contentDescription = "Política de privacidade" },
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Filled.Lock, contentDescription = null, tint = Color.White, modifier = Modifier.size(26.dp))
    }
}

/** Título de seção com linhas dos dois lados ("—— Menu ——"). */
@Composable
fun TituloComLinhas(texto: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        HorizontalDivider(Modifier.weight(1f))
        Text(
            texto,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 12.dp),
        )
        HorizontalDivider(Modifier.weight(1f))
    }
}

internal class Atalho(val tela: Tela, val titulo: String, val icone: ImageVector, val detalhe: String = "")

/** Caixinha do menu: ícone azul e nome, borda fina, como no modelo. */
@Composable
internal fun CaixaMenu(a: Atalho, modifier: Modifier, abrir: () -> Unit) {
    Surface(
        onClick = abrir,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.heightIn(min = 72.dp),
    ) {
        Row(Modifier.padding(horizontal = 18.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(44.dp).background(AzulMarca.copy(alpha = 0.10f), RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center,
            ) { Icon(a.icone, contentDescription = null, tint = AzulMarca, modifier = Modifier.size(26.dp)) }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(a.titulo, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                if (a.detalhe.isNotBlank()) {
                    Text(a.detalhe, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Atalho secundário (meia largura): ícone em cima, nome embaixo. */
@Composable
internal fun CaixaMenuCompacta(a: Atalho, modifier: Modifier, abrir: () -> Unit) {
    Surface(
        onClick = abrir,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.heightIn(min = 104.dp),
    ) {
        Column(Modifier.padding(16.dp)) {
            Box(
                Modifier.size(40.dp).background(AzulMarca.copy(alpha = 0.10f), RoundedCornerShape(11.dp)),
                contentAlignment = Alignment.Center,
            ) { Icon(a.icone, contentDescription = null, tint = AzulMarca, modifier = Modifier.size(24.dp)) }
            Spacer(Modifier.height(10.dp))
            Text(a.titulo, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1)
            if (a.detalhe.isNotBlank()) {
                Text(a.detalhe, style = MaterialTheme.typography.bodySmall, color = AzulMarca, maxLines = 1)
            }
        }
    }
}

/**
 * Tela inicial: topo com a logo, quem está logado e o sino de avisos; embaixo, o resumo da oficina,
 * o botão "Registrar OS" e as últimas OS abertas. Os menus ficam na barra de baixo.
 */
@Composable
fun TelaInicio(
    sessao: Sessao,
    pendentes: Int,
    abertas: List<OrdemServico>,
    avisosNovos: Int,
    abrir: (Tela) -> Unit,
    abrirOs: (Int) -> Unit = {},
    faixaConexao: String? = null,
) {
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).verticalScroll(rememberScrollState())) {
        TopoUsuario(sessao, if (sessao.adm) avisosNovos else -1) { abrir(Tela.Avisos) }
        FolhaBranca(topo = 16.dp) {
            faixaConexao?.let { Faixa(it, Color(0xFFECEFF1), Color(0xFF37474F)) {} }
            if (sessao.adm && pendentes > 0) {
                Faixa(
                    if (pendentes == 1) "1 OS aguardando sua confirmação" else "$pendentes OS aguardando sua confirmação",
                    Color(0xFFFFF0D9), Color(0xFF3D2600),
                ) { abrir(Tela.Registros) }
            }

            // Resumo da oficina: três contadores (tocar abre o andamento)
            Text("Na oficina agora", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 14.dp, bottom = 10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GrupoAndamento.entries.forEach { g ->
                    val n = abertas.count { it.status in g.status }
                    Surface(
                        onClick = { abrir(Tela.Andamento) }, shape = RoundedCornerShape(16.dp), color = g.fundo,
                        modifier = Modifier.weight(1f),
                    ) {
                        Column(Modifier.padding(horizontal = 12.dp, vertical = 14.dp)) {
                            Text("$n", fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, color = g.cor)
                            Text(if (g == GrupoAndamento.Saida) "Prontas" else g.titulo, style = MaterialTheme.typography.bodySmall, color = g.cor, maxLines = 1)
                        }
                    }
                }
            }

            // Ação principal, bem visível
            Button(
                onClick = { abrir(Tela.OrdemServico) },
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = AzulMarca),
                modifier = Modifier.fillMaxWidth().padding(top = 18.dp).heightIn(min = 56.dp),
            ) {
                Icon(Icons.Filled.Add, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Registrar OS", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            }

            // Últimas OS abertas
            Row(Modifier.fillMaxWidth().padding(top = 24.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Últimas OS", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                if (abertas.isNotEmpty()) Text("Ver todas", color = AzulMarca, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clickable { abrir(Tela.Andamento) }.padding(8.dp))
            }
            if (abertas.isEmpty()) {
                Text("Nenhuma OS aberta. Toque em \"Registrar OS\" para dar entrada num equipamento.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                abertas.sortedByDescending { it.assinadaEm }.take(5).forEach { o -> CartaoOs(o) { abrirOs(o.numero) } }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun Faixa(texto: String, fundo: Color, cor: Color, abrir: () -> Unit) {
    Text(
        texto,
        color = cor,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp)
            .background(fundo, RoundedCornerShape(10.dp))
            .clickable { abrir() }
            .padding(14.dp),
    )
}
