package com.syncronag.app

import androidx.compose.ui.semantics.Role
import androidx.activity.compose.BackHandler
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** Grupos de cor do Andamento (cor do texto, fundo claro, cor da pasta). */
internal enum class GrupoAndamento(val titulo: String, val cor: Color, val fundo: Color, val pasta: Color, val status: List<StatusOs>) {
    Aguardando(
        "Aguardando", Color(0xFF8A5F00), Color(0xFFFFF6D6), Color(0xFFF4B400),
        listOf(StatusOs.Recebido, StatusOs.AguardandoAutorizacao, StatusOs.AguardandoPeca, StatusOs.Aguardando),
    ),
    Trabalhando("Em trabalho", Color(0xFF1B7F3B), Color(0xFFE6F4EA), Color(0xFF2E9E4F), listOf(StatusOs.EmDiagnostico, StatusOs.EmManutencao)),
    Saida("Aguardando saída", AzulMarca, Color(0xFFE3EEFF), AzulMarca, listOf(StatusOs.Pronto)),
}

/**
 * Andamento: três contadores no topo (Aguardando · Em trabalho · Saída) que funcionam como filtro,
 * e a lista em cartões compactos com uma faixa fina da cor da etapa.
 */
@Composable
internal fun ConteudoAndamento(abertas: List<OrdemServico>, abrir: (Int) -> Unit) {
    val inicial = GrupoAndamento.entries.firstOrNull { g -> abertas.any { it.status in g.status } } ?: GrupoAndamento.Aguardando
    var escolhido by rememberSaveable { mutableStateOf(inicial.name) }
    val g = GrupoAndamento.valueOf(escolhido)
    Row(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        GrupoAndamento.entries.forEach { gr ->
            val n = abertas.count { it.status in gr.status }
            val sel = gr == g
            Column(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .border(if (sel) 2.dp else 1.dp, if (sel) AzulMarca else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))
                    .background(if (sel) AzulMarca.copy(alpha = 0.06f) else Color.Transparent)
                    .clickable(role = Role.Tab, onClickLabel = "Ver ${gr.titulo}") { escolhido = gr.name }
                    .padding(vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("$n", color = gr.cor, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.headlineMedium)
                Text(if (gr == GrupoAndamento.Saida) "Saída" else gr.titulo, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            }
        }
    }
    val lista = abertas.filter { it.status in g.status }.sortedBy { it.data }
    if (abertas.isEmpty()) Text("Nenhum equipamento na oficina.")
    else if (lista.isEmpty()) Text("Nenhum equipamento em \"${g.titulo}\".", color = MaterialTheme.colorScheme.onSurfaceVariant)
    val prazo = LocalRegras.current.prazoAtraso
    lista.forEach { o ->
        val uteis = Inteligencia.diasNaOficina(o)
        val atrasada = Inteligencia.atrasada(o, prazo = prazo)
        Row(
            Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp)
                .clip(RoundedCornerShape(10.dp))
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))
                .clickable(onClickLabel = "Abrir OS ${o.numero}") { abrir(o.numero) }
                .height(IntrinsicSize.Min),
        ) {
            Box(Modifier.width(5.dp).fillMaxHeight().background(g.pasta))
            Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp).weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("OS nº %04d".format(o.numero), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Text(
                        (if (uteis == 0) "entrou hoje" else "há ${plural(uteis, "dia útil", "dias úteis")}") + if (atrasada) " · atrasada" else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (atrasada) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = if (atrasada) FontWeight.Bold else FontWeight.Normal,
                    )
                }
                Text(o.cliente, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text("${o.aeronave} · ${o.status.rotulo} · ${o.unidadeNome}", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (o.pendente) Text("EDIÇÃO PENDENTE", color = Laranja, style = MaterialTheme.typography.labelSmall)
                o.pedidoVolta?.let { Text("PEDIDO PARA VOLTAR ETAPA", color = Laranja, style = MaterialTheme.typography.labelSmall) }
            }
        }
    }
}

@Composable
internal fun CartaoOs(o: OrdemServico, abrir: () -> Unit) {
    Card(onClick = abrir, modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "OS nº %04d · %s".format(o.numero, formatarData(o.data)),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                if (o.pendente) Text("EDIÇÃO PENDENTE ", color = Laranja, style = MaterialTheme.typography.labelSmall)
                SeloStatus(o.status)
            }
            Text("${o.cliente} — ${o.aeronave}")
            Text(
                listOfNotNull(
                    o.serie.takeIf { it.isNotBlank() }?.let { "Frota/SN $it" },
                    o.unidadeNome.takeIf { it.isNotBlank() },
                    o.categoria.takeIf { it.isNotBlank() },
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
            )
            SelosAlerta(o)
            Text(
                "${o.tipo.rotulo} · ${o.tecnicoNome}",
                style = MaterialTheme.typography.bodySmall,
                color = if (o.tipo == TipoManutencao.Corretiva) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.primary,
            )
        }
    }
}

/** Botão que abre a lista de opções de um filtro ("Todos" limpa). */
@Composable
internal fun MenuFiltro(rotulo: String, valor: String?, opcoes: List<String>, escolher: (String?) -> Unit) {
    var aberto by remember { mutableStateOf(false) }
    Box {
        FilterChip(
            selected = valor != null,
            onClick = { aberto = true },
            label = { Text(if (valor == null) "$rotulo: todos ▾" else "$valor ▾") },
        )
        DropdownMenu(expanded = aberto, onDismissRequest = { aberto = false }) {
            DropdownMenuItem(text = { Text("Todos") }, onClick = { escolher(null); aberto = false })
            opcoes.forEach { o ->
                DropdownMenuItem(text = { Text(o) }, onClick = { escolher(o); aberto = false })
            }
        }
    }
}

/** Tudo o que já foi feito numa aeronave, pelo nº de série. */
@Composable
internal fun HistoricoAeronave(serie: String, todas: List<OrdemServico>, voltar: () -> Unit, abrir: (Int) -> Unit) {
    val lista = todas.filter { normalizar(it.serie) == normalizar(serie) }.sortedByDescending { it.data }
    TelaComVoltar("Histórico do equipamento", voltar) {
        val ultima = lista.firstOrNull()
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(ultima?.aeronave ?: "", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("Frota / SN: $serie")
                Text("Cliente: ${lista.map { it.cliente }.distinct().joinToString(", ")}")
            }
        }
        val minutos = lista.sumOf { it.finalizacao?.minutosMaoDeObra ?: 0 }
        val pecas = (lista.flatMap { it.pecas } + lista.flatMap { it.finalizacao?.pecasExtras ?: emptyList() })
            .groupBy { normalizar(it.nome) }
            .map { (_, l) -> Peca(l.first().nome, l.sumOf { it.quantidade }) }
            .sortedByDescending { it.quantidade }
        Spacer(Modifier.height(12.dp))
        Item(
            "Resumo",
            "${lista.size} OS · ${lista.count { it.tipo == TipoManutencao.Preventiva }} preventivas · " +
                "${lista.count { it.tipo == TipoManutencao.Corretiva }} corretivas\n" +
                "Mão de obra total: ${formatarHoras(minutos)}",
        )
        if (pecas.isNotEmpty()) {
            Item("Peças já trocadas neste equipamento", pecas.joinToString("\n") { "${it.quantidade}× ${it.nome}" })
        }
        Titulo("Ordens de serviço")
        lista.forEach { o -> CartaoOs(o) { abrir(o.numero) } }
        Spacer(Modifier.height(24.dp))
    }
}

/** Selos de atraso e retorno no cartão da OS. */
@Composable
fun SelosAlerta(o: OrdemServico) {
    val atraso = o.finalizacao == null && o.status.aberta && Inteligencia.atrasada(o, prazo = LocalRegras.current.prazoAtraso)
    if (!atraso && !o.retorno && o.alertas.isEmpty()) return
    Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (atraso) Selo("ATRASADA · ${Inteligencia.causaAtraso(o)}", Color(0xFFFFDAD6), Color(0xFF8C1D18))
        if (o.retorno) Selo("RETORNO", Color(0xFFFFE2C2), Color(0xFF7A3E00))
        else if (o.alertas.isNotEmpty()) Selo("ALERTA", Color(0xFFFFE2C2), Color(0xFF7A3E00))
    }
}

@Composable
internal fun Selo(texto: String, fundo: Color, cor: Color) {
    Text(
        texto,
        color = cor,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
            .background(fundo, androidx.compose.foundation.shape.RoundedCornerShape(50))
            .padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

/** Ícone de pasta desenhado (como as pastas do computador). */
@Composable
fun IconePasta(cor: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val aba = Path().apply {
            moveTo(0f, h * 0.18f); lineTo(w * 0.38f, h * 0.18f); lineTo(w * 0.46f, h * 0.30f); lineTo(0f, h * 0.30f); close()
        }
        drawPath(aba, cor.copy(alpha = 0.75f))
        drawRoundRect(cor, topLeft = Offset(0f, h * 0.28f), size = Size(w, h * 0.66f), cornerRadius = CornerRadius(w * 0.06f))
        drawRoundRect(
            Color.White.copy(alpha = 0.18f), topLeft = Offset(0f, h * 0.28f),
            size = Size(w, h * 0.12f), cornerRadius = CornerRadius(w * 0.06f),
        )
    }
}

/** Grade de pastas (anos ou meses). [itens]: chave, nome, quantidade de OS. */
@Composable
internal fun GradePastas(itens: List<Triple<String, String, Int>>, abrir: (String) -> Unit) {
    itens.chunked(3).forEach { linha ->
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            linha.forEach { (chave, nome, qtd) ->
                Column(
                    Modifier
                        .weight(1f)
                        .clickable { abrir(chave) }
                        .padding(6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    IconePasta(Color(0xFF1877F2), Modifier.size(72.dp, 60.dp))
                    Text(nome, fontWeight = FontWeight.SemiBold)
                    Text("$qtd OS", style = MaterialTheme.typography.bodySmall)
                }
            }
            repeat(3 - linha.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

/** OS do mês, cada uma como um arquivo dentro da pasta. */
@Composable
internal fun GradeArquivos(lista: List<OrdemServico>, abrir: (Int) -> Unit) {
    lista.chunked(2).forEach { linha ->
        Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            linha.forEach { o ->
                Card(onClick = { abrir(o.numero) }, modifier = Modifier.weight(1f)) {
                    Column(Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconePasta(Color(0xFFE8A13A), Modifier.size(30.dp, 26.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("OS nº %04d".format(o.numero), fontWeight = FontWeight.Bold)
                        }
                        Text(o.cliente, maxLines = 1, style = MaterialTheme.typography.bodyMedium)
                        Text("${formatarData(o.data)} · ${o.unidadeNome}", style = MaterialTheme.typography.bodySmall, maxLines = 1)
                        Spacer(Modifier.height(4.dp))
                        SeloStatus(o.status)
                        SelosAlerta(o)
                    }
                }
            }
            if (linha.size == 1) Spacer(Modifier.weight(1f))
        }
    }
}

/** Todas as aeronaves que já passaram pela oficina, a mais recente primeiro. */
@Composable
internal fun ListaAeronaves(lista: List<OrdemServico>, abrir: (String) -> Unit) {
    val grupos = lista.filter { it.serie.isNotBlank() }
        .groupBy { normalizar(it.serie) }
        .values
        .sortedByDescending { l -> l.maxOf { it.data } }
    Text(plural(grupos.size, "equipamento", "equipamentos"), style = MaterialTheme.typography.bodySmall)
    grupos.forEach { l ->
        val ultima = l.maxBy { it.data }
        val aberta = l.firstOrNull { it.status.aberta }
        Card(onClick = { abrir(ultima.serie) }, modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
            Column(Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${ultima.aeronave} · ${ultima.serie}", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    if (aberta != null) SeloStatus(aberta.status)
                }
                Text(l.map { it.cliente }.distinct().joinToString(", "), style = MaterialTheme.typography.bodyMedium)
                Text(
                    "${l.size} OS · última entrada ${formatarData(ultima.data)}" +
                        (l.count { it.retorno }.takeIf { it > 0 }?.let { " · " + plural(it, "retorno", "retornos") } ?: ""),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}
