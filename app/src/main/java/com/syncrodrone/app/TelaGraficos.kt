package com.syncrodrone.app

import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.Canvas
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

// Cores da paleta de gráficos (série 1 azul, série 2 laranja), passo claro e escuro
private val AzulClaro = Color(0xFF257DE0)
private val AzulEscuro = Color(0xFF338CED)
private val LaranjaClaro = Color(0xFFF47230)
private val LaranjaEscuro = Color(0xFFE76624)

private const val DIA = 86_400_000L

/** Acompanhamento das manutenções. Só o administrador abre. */
@Composable
fun TelaGraficos(servidor: Servidor, sessao: Sessao, voltar: () -> Unit) {
    val todas = remember { servidor.ordens(sessao) }
    val regras = LocalRegras.current
    val agora = remember { System.currentTimeMillis() }
    var meses by rememberSaveable { mutableIntStateOf(12) } // 0 = tudo
    var unidade by rememberSaveable { mutableStateOf<String?>(null) }
    val escuro = isSystemInDarkTheme()
    val azul = if (escuro) AzulEscuro else AzulClaro
    val laranja = if (escuro) LaranjaEscuro else LaranjaClaro

    val unidades = todas.map { it.unidadeNome }.filter { it.isNotBlank() }.distinct().sorted()
    val periodo = todas.filter {
        (meses == 0 || it.data >= agora - meses * 30L * DIA) && (unidade == null || it.unidadeNome == unidade)
    }

    var aberto by rememberSaveable { mutableStateOf<String?>(null) }
    BackHandler(enabled = aberto != null) { aberto = null }

    // ---------- Os dados de cada gráfico (iguais aos de antes) ----------
    val abertas = todas.filter { it.status.aberta && (unidade == null || it.unidadeNome == unidade) }
    val atrasadasAgora = abertas.count { it.finalizacao == null && Inteligencia.atrasada(it, agora, regras.prazoAtraso) }
    val prontas = periodo.filter { it.finalizacao != null }
    val mediaPronto = if (prontas.isEmpty()) 0.0 else prontas.map { Inteligencia.diasNaOficina(it, agora) }.average()
    val noPrazo = if (prontas.isEmpty()) 0 else prontas.count { !Inteligencia.atrasada(it, agora, regras.prazoAtraso) } * 100 / prontas.size
    val retornos = periodo.count { it.retorno }
    val quebra = periodo.filter { it.tipo == TipoManutencao.Corretiva && it.categoria.isNotBlank() }
        .groupingBy { it.categoria }.eachCount().toList().sortedByDescending { it.second }.map { it.first to it.second.toDouble() }
    val etapas = listOf(StatusOs.Recebido, StatusOs.EmDiagnostico, StatusOs.AguardandoPeca, StatusOs.Aguardando, StatusOs.EmManutencao)
    val porOs = periodo.map { Inteligencia.diasPorStatus(it, agora) }
    val parado = etapas.map { st -> val c = porOs.mapNotNull { it[st] }; st.rotulo to (if (c.isEmpty()) 0.0 else c.average()) }
    val atrasadas = periodo.filter { Inteligencia.atrasada(it, agora, regras.prazoAtraso) }
    val causas = atrasadas.groupingBy { Inteligencia.causaAtraso(it, agora) }.eachCount().toList()
        .sortedByDescending { it.second }.map { it.first to it.second.toDouble() }
    val pecas = periodo.flatMap { it.pecas + (it.finalizacao?.pecasExtras ?: emptyList()) }.groupBy { normalizar(it.nome) }
        .map { (_, l) -> l.first().nome to l.sumOf { it.quantidade }.toDouble() }.sortedByDescending { it.second }
    val modelos = periodo.groupingBy { it.aeronave }.eachCount().toList().sortedByDescending { it.second }.map { it.first to it.second.toDouble() }
    val voltam = periodo.groupBy { normalizar(it.serie) }.filter { it.value.size > 1 }
        .map { (_, l) -> "${l.first().aeronave} · ${l.first().serie}\n${l.first().cliente}" to l.size.toDouble() }.sortedByDescending { it.second }
    val tecnicos = periodo.mapNotNull { it.finalizacao }.groupBy { it.tecnicoNome }
        .map { (n, l) -> "$n (${l.size} OS)" to l.sumOf { it.minutosMaoDeObra } / 60.0 }.sortedByDescending { it.second }
    val porUnidade = periodo.groupBy { it.unidadeNome }.map { (u, l) ->
        val p = l.filter { it.finalizacao != null }
        val media = if (p.isEmpty()) 0.0 else p.map { Inteligencia.diasNaOficina(it, agora) }.average()
        "$u · média %.1f dias úteis".format(media) to l.size.toDouble()
    }.sortedByDescending { it.second }
    val porTipo = periodo.groupingBy { it.tipo.rotulo }.eachCount().toList().map { it.first to it.second.toDouble() }

    fun destaque(l: List<Pair<String, Double>>, f: (Double) -> String): String {
        val total = l.sumOf { it.second }
        val t = l.firstOrNull() ?: return "Sem dados no período"
        return "${t.first.substringBefore("\n")} · " + if (total > 0) "${(t.second * 100 / total).toInt()}%" else f(t.second)
    }

    val graficos = buildList {
        add(Grafico("resumo", "Resumo do período", "${periodo.size} OS · $atrasadasAgora atrasada(s) agora", null, porTipo) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Numero("OS no período", "${periodo.size}", Modifier.weight(1f))
                Numero("Na oficina agora", "${abertas.size}", Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Numero("Atrasadas agora", "$atrasadasAgora", Modifier.weight(1f), alerta = atrasadasAgora > 0)
                Numero("Tempo médio até ficar pronta", "%.1f dias úteis".format(mediaPronto), Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Numero("Entregues no prazo (≤ ${regras.prazoAtraso} dias úteis)", "$noPrazo%", Modifier.weight(1f))
                Numero("Retornos", "$retornos (${if (periodo.isEmpty()) 0 else retornos * 100 / periodo.size}%)", Modifier.weight(1f))
            }
        })
        add(Grafico("mes", "OS por mês", "Preventiva e corretiva", null, porTipo) { OsPorMes(periodo, azul, laranja) })
        add(Grafico("quebra", "O que mais quebra", destaque(quebra) { "${it.toInt()} OS" }, quebra, null) {
            Barras(quebra, azul) { "${it.toInt()} OS" }
        })
        add(Grafico("pecas", "Peças mais trocadas", destaque(pecas) { "${it.toInt()} un." }, pecas, null) {
            Barras(pecas.take(12), azul) { "${it.toInt()} un." }
        })
        add(Grafico("parado", "Onde o equipamento fica parado", parado.maxByOrNull { it.second }?.let { "Mais tempo em ${it.first}" } ?: "", parado.filter { it.second > 0 }, null) {
            Barras(parado, azul, ordenar = false) { "%.1f dias".format(it) }
        })
        add(Grafico("atraso", "Por que atrasou", "${atrasadas.size} OS passaram de ${regras.prazoAtraso} dias úteis", causas, null) {
            Barras(causas, laranja) { "${it.toInt()} OS" }
        })
        add(Grafico("modelos", "Modelos que mais entram", destaque(modelos) { "${it.toInt()} OS" }, modelos, null) {
            Barras(modelos.take(12), azul) { "${it.toInt()} OS" }
        })
        if (voltam.isNotEmpty()) add(Grafico("voltam", "Equipamentos que mais voltam", "${voltam.size} com mais de uma OS", voltam, null) {
            Barras(voltam.take(10), laranja) { "${it.toInt()} OS" }
        })
        add(Grafico("tecnicos", "Mão de obra por técnico", destaque(tecnicos) { "%.1f h".format(it) }, tecnicos, null) {
            Barras(tecnicos, azul) { "%.1f h".format(it) }
        })
        if (unidade == null && unidades.size > 1) add(Grafico("unidades", "Unidades", destaque(porUnidade) { "${it.toInt()} OS" }, porUnidade, null) {
            Barras(porUnidade, azul) { "${it.toInt()} OS" }
        })
    }
    val g = graficos.firstOrNull { it.id == aberto }

    TelaComVoltar(g?.titulo ?: "Gráficos", { if (g != null) aberto = null else voltar() }) {
        if (g == null) {
            // ---------- Filtros (uma linha, acima de tudo) ----------
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(3 to "3 meses", 6 to "6 meses", 12 to "12 meses", 0 to "Tudo").forEach { (m, r) ->
                    FilterChip(selected = meses == m, onClick = { meses = m }, label = { Text(r) })
                }
            }
            if (unidades.size > 1) {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = unidade == null, onClick = { unidade = null }, label = { Text("Todas as unidades") })
                    unidades.forEach { u -> FilterChip(selected = unidade == u, onClick = { unidade = u }, label = { Text(u) }) }
                }
            }
            Spacer(Modifier.height(8.dp))
            if (periodo.isEmpty()) {
                Text("Nenhuma OS no período escolhido.")
                return@TelaComVoltar
            }
            // ---------- Um botão por gráfico: mini gráfico + título + o principal ----------
            graficos.forEach { gr -> BotaoGrafico(gr, azul) { aberto = gr.id } }
        } else {
            // ---------- Gráfico aberto: só ele na tela ----------
            Text(
                (if (meses == 0) "Todo o período" else "Últimos $meses meses") + (unidade?.let { " · $it" } ?: ""),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val fatias = g.fatias ?: g.pizza
            if (!fatias.isNullOrEmpty()) {
                Box(Modifier.fillMaxWidth().padding(vertical = 16.dp), contentAlignment = Alignment.Center) {
                    Pizza(fatias, Modifier.size(180.dp))
                }
                LegendaPizza(fatias)
                Spacer(Modifier.height(16.dp))
            }
            g.detalhe()
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** Um gráfico da tela: mini prévia (pizza) e o conteúdo completo quando aberto. */
internal class Grafico(
    val id: String,
    val titulo: String,
    val resumo: String,
    /** Fatias da pizza (as maiores + "Outros"). */
    val fatias: List<Pair<String, Double>>?,
    /** Pizza alternativa para gráficos que não são de categorias (ex.: preventiva × corretiva). */
    val pizza: List<Pair<String, Double>>?,
    val detalhe: @Composable () -> Unit,
)

/** Cores das fatias (a última é sempre "Outros", em cinza). */
private val CoresPizza = listOf(
    Color(0xFF257DE0), Color(0xFFF47230), Color(0xFF2E9E4F), Color(0xFF8B5CF6), Color(0xFFE6A700),
)
private val CinzaOutros = Color(0xFF9AA1AE)

/** Junta o que passa de 5 fatias em "Outros". */
private fun fatiasPizza(l: List<Pair<String, Double>>): List<Pair<String, Double>> {
    val v = l.filter { it.second > 0 }
    return if (v.size <= 5) v else v.take(5) + ("Outros" to v.drop(5).sumOf { it.second })
}

/** Pizza (rosca) simples, sem texto dentro. */
@Composable
internal fun Pizza(valores: List<Pair<String, Double>>, modifier: Modifier) {
    val f = fatiasPizza(valores)
    val total = f.sumOf { it.second }.takeIf { it > 0 } ?: 1.0
    Canvas(modifier.semantics { contentDescription = f.joinToString { "${it.first}: ${(it.second * 100 / total).toInt()}%" } }) {
        var inicio = -90f
        val espessura = size.minDimension * 0.22f
        f.forEachIndexed { i, (nome, v) ->
            val angulo = (v / total * 360).toFloat()
            drawArc(
                color = if (nome == "Outros") CinzaOutros else CoresPizza[i % CoresPizza.size],
                startAngle = inicio, sweepAngle = (angulo - 1.5f).coerceAtLeast(0.5f), useCenter = false,
                topLeft = Offset(espessura / 2, espessura / 2),
                size = Size(size.width - espessura, size.height - espessura),
                style = Stroke(espessura),
            )
            inicio += angulo
        }
    }
}

@Composable
private fun LegendaPizza(valores: List<Pair<String, Double>>) {
    val f = fatiasPizza(valores)
    val total = f.sumOf { it.second }.takeIf { it > 0 } ?: 1.0
    f.forEachIndexed { i, (nome, v) ->
        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(12.dp).background(if (nome == "Outros") CinzaOutros else CoresPizza[i % CoresPizza.size], RoundedCornerShape(3.dp)))
            Spacer(Modifier.width(10.dp))
            Text(nome.substringBefore("\n"), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text("${(v * 100 / total).toInt()}%", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** Botão grande do gráfico: mini pizza à esquerda, título e o principal à direita. */
@Composable
private fun BotaoGrafico(g: Grafico, azul: Color, abrir: () -> Unit) {
    Card(
        onClick = abrir,
        modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            val f = g.fatias ?: g.pizza
            if (!f.isNullOrEmpty()) Pizza(f, Modifier.size(52.dp))
            else Box(Modifier.size(52.dp).background(azul.copy(alpha = 0.12f), RoundedCornerShape(26.dp)))
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(g.titulo, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(g.resumo, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
            Text("›", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Número de destaque (sem gráfico): um valor e o que ele é. */
@Composable
internal fun Numero(rotulo: String, valor: String, modifier: Modifier, alerta: Boolean = false) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(
                valor,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = if (alerta) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            )
            Text(rotulo, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun CartaoGrafico(titulo: String, subtitulo: String, conteudo: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(14.dp)) {
            Text(titulo, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(subtitulo, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(12.dp))
            conteudo()
        }
    }
}

/**
 * Barras horizontais, uma cor, maior primeiro: nome em cima, barra fina com a
 * ponta arredondada e o valor escrito ao lado (dá para ler sem depender da cor).
 */
@Composable
internal fun Barras(
    itens: List<Pair<String, Double>>,
    cor: Color,
    ordenar: Boolean = true,
    formato: (Double) -> String,
) {
    if (itens.isEmpty() || itens.all { it.second <= 0.0 }) {
        Text("Sem dados no período.", style = MaterialTheme.typography.bodySmall)
        return
    }
    val lista = if (ordenar) itens.sortedByDescending { it.second } else itens
    val max = lista.maxOf { it.second }.coerceAtLeast(0.0001)
    lista.forEach { (nome, v) ->
        Column(
            Modifier
                .padding(vertical = 5.dp)
                .semantics { contentDescription = "$nome: ${formato(v)}" },
        ) {
            Text(nome, style = MaterialTheme.typography.bodyMedium)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f).height(12.dp)) {
                    Box(
                        Modifier
                            .fillMaxWidth((v / max).toFloat().coerceIn(0.01f, 1f))
                            .fillMaxHeight()
                            .background(cor, RoundedCornerShape(topEnd = 4.dp, bottomEnd = 4.dp)),
                    )
                }
                Text(
                    formato(v),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.End,
                    modifier = Modifier.width(72.dp),
                )
            }
        }
    }
}

/** Colunas empilhadas por mês: preventiva (azul) embaixo, corretiva (laranja) em cima, total no topo. */
@Composable
private fun OsPorMes(lista: List<OrdemServico>, azul: Color, laranja: Color) {
    val fmtChave = SimpleDateFormat("yyyy-MM", Locale("pt", "BR")).apply { timeZone = TimeZone.getTimeZone("UTC") }
    val fmtMes = SimpleDateFormat("MMM", Locale("pt", "BR")).apply { timeZone = TimeZone.getTimeZone("UTC") }
    val porMes = lista.groupBy { fmtChave.format(it.data) }.toSortedMap().toList().takeLast(12)
    val max = porMes.maxOf { it.second.size }.coerceAtLeast(1)
    val alturaMax = 120.dp

    // Legenda (2 séries): cor + nome
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.padding(bottom = 8.dp)) {
        Legenda(azul, "Preventiva")
        Legenda(laranja, "Corretiva")
    }
    Row(
        Modifier.fillMaxWidth().height(alturaMax + 40.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        porMes.forEach { (_, l) ->
            val prev = l.count { it.tipo == TipoManutencao.Preventiva }
            val corr = l.size - prev
            Column(
                Modifier
                    .weight(1f)
                    .semantics { contentDescription = "${fmtMes.format(l.first().data)}: $prev preventivas, $corr corretivas" },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("${l.size}", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                if (corr > 0) {
                    Box(
                        Modifier
                            .fillMaxWidth(0.7f)
                            .height(alturaMax * corr / max)
                            .background(laranja, RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)),
                    )
                }
                if (corr > 0 && prev > 0) Spacer(Modifier.height(2.dp)) // espaço entre os blocos
                if (prev > 0) {
                    Box(
                        Modifier
                            .fillMaxWidth(0.7f)
                            .height(alturaMax * prev / max)
                            .background(
                                azul,
                                if (corr > 0) RoundedCornerShape(0.dp) else RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp),
                            ),
                    )
                }
                Text(
                    fmtMes.format(l.first().data).take(3),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

@Composable
internal fun Legenda(cor: Color, nome: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).background(cor, RoundedCornerShape(2.dp)))
        Spacer(Modifier.width(6.dp))
        Text(nome, style = MaterialTheme.typography.bodySmall)
    }
}
