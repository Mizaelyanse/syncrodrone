package com.syncronag.app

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
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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

/** Acompanhamento das manutenções, no jeito de planilha (igual ao painel do computador). Só o administrador abre. */
@Composable
fun TelaGraficos(servidor: Servidor, sessao: Sessao, voltar: () -> Unit) {
    val todas = remember { servidor.ordens(sessao) }
    val regras = LocalRegras.current
    val agora = remember { System.currentTimeMillis() }
    var meses by rememberSaveable { mutableIntStateOf(12) } // 0 = tudo
    var unidade by rememberSaveable { mutableStateOf<String?>(null) }

    val unidades = todas.map { it.unidadeNome }.filter { it.isNotBlank() }.distinct().sorted()
    val periodo = todas.filter {
        (meses == 0 || it.data >= agora - meses * 30L * DIA) && (unidade == null || it.unidadeNome == unidade)
    }

    // ---------- Os números (os mesmos de antes) ----------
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
    val parado = etapas.map { st -> val c = porOs.mapNotNull { it[st] }; st.rotulo to (if (c.isEmpty()) 0.0 else c.average()) }.filter { it.second > 0 }
    val atrasadas = periodo.filter { Inteligencia.atrasada(it, agora, regras.prazoAtraso) }
    val causas = atrasadas.groupingBy { Inteligencia.causaAtraso(it, agora) }.eachCount().toList()
        .sortedByDescending { it.second }.map { it.first to it.second.toDouble() }
    val pecas = periodo.flatMap { it.pecas + (it.finalizacao?.pecasExtras ?: emptyList()) }.groupBy { normalizar(it.nome) }
        .map { (_, l) -> l.first().nome to l.sumOf { it.quantidade }.toDouble() }.sortedByDescending { it.second }
    val modelos = periodo.groupingBy { it.aeronave }.eachCount().toList().sortedByDescending { it.second }.map { it.first to it.second.toDouble() }
    val voltam = periodo.groupBy { normalizar(it.serie) }.filter { it.value.size > 1 }
        .map { (_, l) -> "${l.first().aeronave} · ${l.first().serie}" to l.size.toDouble() }.sortedByDescending { it.second }
    val tecnicos = periodo.mapNotNull { it.finalizacao }.groupBy { it.tecnicoNome }
        .map { (n, l) -> n to l.sumOf { it.minutosMaoDeObra } / 60.0 }.sortedByDescending { it.second }
    val porUnidade = periodo.groupingBy { it.unidadeNome }.eachCount().toList().sortedByDescending { it.second }.map { it.first to it.second.toDouble() }
    val fmtChave = SimpleDateFormat("yyyy-MM", Locale("pt", "BR")).apply { timeZone = TimeZone.getTimeZone("UTC") }
    val fmtMes = SimpleDateFormat("MM/yyyy", Locale("pt", "BR")).apply { timeZone = TimeZone.getTimeZone("UTC") }
    val porMes = periodo.groupBy { fmtChave.format(it.data) }.toSortedMap().values.map { l ->
        listOf(fmtMes.format(l.first().data), "${l.count { it.tipo == TipoManutencao.Preventiva }}",
            "${l.count { it.tipo == TipoManutencao.Corretiva }}", "${l.size}")
    }

    TelaComVoltar("Gráficos", voltar) {
        // ---------- Filtros em listas, como no Excel ----------
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Lista("Período", listOf(3 to "3 meses", 6 to "6 meses", 12 to "12 meses", 0 to "Tudo"), meses) { meses = it }
            if (unidades.size > 1) Lista("Unidade", listOf<Pair<String?, String>>(null to "Todas") + unidades.map { it to it }, unidade) { unidade = it }
        }
        if (periodo.isEmpty()) {
            Text("Nenhuma OS no período escolhido.", modifier = Modifier.padding(top = 12.dp))
            return@TelaComVoltar
        }
        Planilha("Resumo") {
            LinhaPlanilha(listOf("No período", "Na oficina", "Atrasadas"), cabecalho = true)
            LinhaPlanilha(listOf("${periodo.size}", "${abertas.size}", "$atrasadasAgora"), grande = true, vermelhos = if (atrasadasAgora > 0) setOf(2) else emptySet())
            LinhaPlanilha(listOf("Média até pronta", "No prazo", "Retornos"), cabecalho = true)
            LinhaPlanilha(listOf(String.format(Locale("pt", "BR"), "%.1f dias", mediaPronto), "$noPrazo%", "$retornos"), grande = true)
        }
        Planilha("OS por mês") {
            LinhaPlanilha(listOf("Mês", "Preventiva", "Corretiva", "Total"), cabecalho = true, numero = "")
            porMes.forEachIndexed { i, l -> LinhaPlanilha(l, numero = "${i + 1}") }
            LinhaPlanilha(listOf("Total", "${periodo.count { it.tipo == TipoManutencao.Preventiva }}",
                "${periodo.count { it.tipo == TipoManutencao.Corretiva }}", "${periodo.size}"), total = true, numero = "")
        }
        TabelaPlanilha("O que mais quebra", "Categoria", quebra) { "${it.toInt()}" }
        TabelaPlanilha("Peças mais trocadas", "Peça", pecas.take(15)) { "${it.toInt()}" }
        TabelaPlanilha("Modelos que mais entram", "Equipamento", modelos.take(15)) { "${it.toInt()}" }
        TabelaPlanilha("Onde o equipamento fica parado (média)", "Etapa", parado, porcentagem = false, total = false, valor = "Dias") { String.format(Locale("pt", "BR"), "%.1f", it) }
        TabelaPlanilha("Por que atrasou (> ${regras.prazoAtraso} dias úteis)", "Causa", causas) { "${it.toInt()}" }
        if (voltam.isNotEmpty()) TabelaPlanilha("Equipamentos que mais voltam", "Equipamento", voltam.take(10), porcentagem = false) { "${it.toInt()}" }
        TabelaPlanilha("Mão de obra por técnico", "Técnico", tecnicos, valor = "Horas") { String.format(Locale("pt", "BR"), "%.1f h", it) }
        if (unidade == null && unidades.size > 1) TabelaPlanilha("Por unidade", "Unidade", porUnidade) { "${it.toInt()}" }
        Spacer(Modifier.height(24.dp))
    }
}

// ---------- Planilha: faixa verde, cabeçalho cinza, linhas de grade ----------
private val VerdePlanilha = Color(0xFF217346)
private val BarraDados = Color(0xFF5B9BD5)

@Composable
private fun corGrade() = if (isSystemInDarkTheme()) Color(0xFF3A3F47) else Color(0xFFD4D4D4)
@Composable
private fun corCabecalho() = if (isSystemInDarkTheme()) Color(0xFF2A2E35) else Color(0xFFF3F3F3)

/** Lista suspensa simples: "Período: 12 meses ▾". */
@Composable
private fun <T> Lista(rotulo: String, opcoes: List<Pair<T, String>>, atual: T, escolher: (T) -> Unit) {
    var aberta by remember { mutableStateOf(false) }
    Box {
        Text(
            "$rotulo: ${opcoes.firstOrNull { it.first == atual }?.second ?: ""} ▾",
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier
                .border(1.dp, Color(0xFFABABAB), RoundedCornerShape(2.dp))
                .clickable { aberta = true }
                .padding(horizontal = 10.dp, vertical = 8.dp),
        )
        DropdownMenu(expanded = aberta, onDismissRequest = { aberta = false }) {
            opcoes.forEach { (v, r) -> DropdownMenuItem(text = { Text(r) }, onClick = { escolher(v); aberta = false }) }
        }
    }
}

@Composable
private fun Planilha(titulo: String, linhas: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 14.dp).border(1.dp, corGrade())) {
        Text(titulo, color = Color.White, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.fillMaxWidth().background(VerdePlanilha).padding(horizontal = 10.dp, vertical = 6.dp))
        linhas()
    }
}

/** Uma linha da planilha. [numero] = coluna cinza com o nº da linha (null = sem a coluna). */
@Composable
private fun LinhaPlanilha(
    celulas: List<String>,
    cabecalho: Boolean = false,
    grande: Boolean = false,
    total: Boolean = false,
    numero: String? = null,
    vermelhos: Set<Int> = emptySet(),
) {
    val grade = corGrade()
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).background(if (cabecalho || total) corCabecalho() else Color.Transparent)) {
        if (numero != null) Celula(numero, Modifier.width(30.dp).background(corCabecalho()), grade, centro = true, cinza = true)
        celulas.forEachIndexed { i, t ->
            Celula(
                t, Modifier.weight(if (i == 0 && numero != null) 1.6f else 1f), grade,
                centro = grande || (numero == null), direita = numero != null && i > 0,
                negrito = cabecalho || total || grande, grande = grande,
                cor = if (i in vermelhos) MaterialTheme.colorScheme.error else null,
            )
        }
    }
}

@Composable
private fun Celula(
    texto: String, modifier: Modifier, grade: Color,
    centro: Boolean = false, direita: Boolean = false, negrito: Boolean = false, grande: Boolean = false, cinza: Boolean = false, cor: Color? = null,
) {
    Box(modifier.fillMaxHeight().border(0.5.dp, grade).padding(horizontal = 6.dp, vertical = if (grande) 8.dp else 5.dp),
        contentAlignment = if (centro) Alignment.Center else if (direita) Alignment.CenterEnd else Alignment.CenterStart) {
        Text(
            texto,
            style = if (grande) MaterialTheme.typography.titleLarge else MaterialTheme.typography.bodySmall,
            fontWeight = if (negrito) FontWeight.SemiBold else FontWeight.Normal,
            color = cor ?: if (cinza) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            textAlign = if (centro) TextAlign.Center else if (direita) TextAlign.End else TextAlign.Start,
        )
    }
}

/** Tabela "nome · qtd · % · barra de dados", maior primeiro, com a linha de total. */
@Composable
private fun TabelaPlanilha(
    titulo: String,
    coluna: String,
    itens: List<Pair<String, Double>>,
    porcentagem: Boolean = true,
    total: Boolean = true,
    valor: String = "Qtd",
    formato: (Double) -> String,
) {
    val grade = corGrade()
    val soma = itens.sumOf { it.second }
    val max = itens.maxOfOrNull { it.second }?.coerceAtLeast(0.0001) ?: 1.0
    Planilha(titulo) {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).background(corCabecalho())) {
            Celula("", Modifier.width(30.dp), grade)
            Celula(coluna, Modifier.weight(1.6f), grade, negrito = true)
            Celula(valor, Modifier.width(58.dp), grade, direita = true, negrito = true)
            if (porcentagem) Celula("%", Modifier.width(50.dp), grade, direita = true, negrito = true)
            Celula("", Modifier.weight(1f), grade)
        }
        if (itens.isEmpty()) {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                Celula("1", Modifier.width(30.dp).background(corCabecalho()), grade, centro = true, cinza = true)
                Celula("Sem dados no período", Modifier.weight(1f), grade, cinza = true)
            }
            return@Planilha
        }
        itens.forEachIndexed { i, (nome, v) ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).semantics(mergeDescendants = true) { contentDescription = "$nome: ${formato(v)}" }) {
                Celula("${i + 1}", Modifier.width(30.dp).background(corCabecalho()), grade, centro = true, cinza = true)
                Celula(nome, Modifier.weight(1.6f), grade)
                Celula(formato(v), Modifier.width(58.dp), grade, direita = true)
                if (porcentagem) Celula(if (soma > 0) "%.0f%%".format(v * 100 / soma) else "0%", Modifier.width(50.dp), grade, direita = true)
                Box(Modifier.weight(1f).fillMaxHeight().border(0.5.dp, grade).padding(horizontal = 6.dp), contentAlignment = Alignment.CenterStart) {
                    Box(Modifier.fillMaxWidth((v / max).toFloat().coerceIn(0.02f, 1f)).height(10.dp).background(BarraDados))
                }
            }
        }
        if (total) Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).background(corCabecalho())) {
            Celula("", Modifier.width(30.dp), grade)
            Celula("Total", Modifier.weight(1.6f), grade, negrito = true)
            Celula(formato(soma), Modifier.width(58.dp), grade, direita = true, negrito = true)
            if (porcentagem) Celula("100%", Modifier.width(50.dp), grade, direita = true, negrito = true)
            Celula("", Modifier.weight(1f), grade)
        }
    }
}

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

@Composable
internal fun Legenda(cor: Color, nome: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).background(cor, RoundedCornerShape(2.dp)))
        Spacer(Modifier.width(6.dp))
        Text(nome, style = MaterialTheme.typography.bodySmall)
    }
}
