package com.syncronag.app

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/* Relatórios: resumo de um período, histórico de um equipamento ou de um cliente (PDF) e planilha Excel (.xlsx). */

enum class TipoRelatorio(val rotulo: String) {
    Periodo("Por período"), Equipamento("Por frota / equipamento"), Cliente("Por cliente"),
}

/** Período: de uma data até outra. Frota e cliente: só o alvo, e as OS marcadas dele (null = todas). */
data class FiltroRelatorio(
    val tipo: TipoRelatorio = TipoRelatorio.Periodo,
    val de: Long? = null, val ate: Long? = null, // meia-noite UTC, como o seletor de data devolve
    val serie: String = "", val cliente: String = "",
    val marcadas: Set<Int>? = null,
    val detalhes: Boolean = true, val valores: Boolean = false,
)

object Relatorio {
    private val MESES = listOf("janeiro", "fevereiro", "março", "abril", "maio", "junho", "julho", "agosto", "setembro", "outubro", "novembro", "dezembro")
    private val utc = TimeZone.getTimeZone("UTC")
    private val br = Locale("pt", "BR")
    private fun dia(ms: Long) = SimpleDateFormat("dd/MM/yyyy", br).apply { timeZone = utc }.format(ms)
    private fun diaHora(ms: Long) = SimpleDateFormat("dd/MM/yyyy HH:mm", br).format(ms)
    private fun reais(v: Double) = "R$ " + "%,.2f".format(br, v)

    class Periodo(val texto: String)
    class Resultado(val lista: List<OrdemServico>, val periodo: Periodo, val filtros: String)

    fun nomeMes(ano: Int, mes: Int) = "${MESES[mes]} de $ano"
    /** Hoje e o dia 1º do mês, à meia-noite UTC (o formato do seletor de data). */
    fun hojeUtc(agora: Long = System.currentTimeMillis()) = Calendar.getInstance().apply { timeInMillis = agora }.let { c ->
        Calendar.getInstance(utc).apply { clear(); set(c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)) }.timeInMillis }
    fun inicioDoMes(agora: Long = System.currentTimeMillis()) = Calendar.getInstance().apply { timeInMillis = agora }.let { c ->
        Calendar.getInstance(utc).apply { clear(); set(c.get(Calendar.YEAR), c.get(Calendar.MONTH), 1) }.timeInMillis }
    /** As OS do equipamento ou do cliente escolhido, mais novas primeiro. */
    fun doAlvo(ordens: List<OrdemServico>, f: FiltroRelatorio) = when (f.tipo) {
        TipoRelatorio.Equipamento -> ordens.filter { f.serie.isNotBlank() && normalizar(it.serie) == normalizar(f.serie) }
        TipoRelatorio.Cliente -> ordens.filter { f.cliente.isNotBlank() && normalizar(it.cliente) == normalizar(f.cliente) }
        TipoRelatorio.Periodo -> emptyList()
    }.sortedWith(compareByDescending<OrdemServico> { it.data }.thenByDescending { it.numero })

    fun escolhidas(ordens: List<OrdemServico>, f: FiltroRelatorio): Resultado {
        val ordem = compareBy<OrdemServico> { it.data }.thenBy { it.numero }
        if (f.tipo == TipoRelatorio.Periodo) {
            val de = f.de ?: throw ErroServidor("Escolha a data inicial.")
            val ate = f.ate ?: throw ErroServidor("Escolha a data final.")
            if (de > ate) throw ErroServidor("A data inicial é depois da final.")
            val l = ordens.filter { it.data >= de && it.data < ate + 86_400_000 }.sortedWith(ordem)
            val t = if (dia(de) == dia(ate)) dia(de) else "${dia(de)} a ${dia(ate)}"
            return Resultado(l, Periodo(t), "Período: $t")
        }
        val l = doAlvo(ordens, f).filter { f.marcadas == null || it.numero in f.marcadas }.sortedWith(ordem)
        val t = when { l.isEmpty() -> "—"; dia(l.first().data) == dia(l.last().data) -> dia(l.first().data); else -> "${dia(l.first().data)} a ${dia(l.last().data)}" }
        return Resultado(l, Periodo(t), "${plural(l.size, "OS escolhida", "OS escolhidas")} · $t")
    }

    /** Confere o que o tipo exige antes de gerar. */
    fun preparar(ordens: List<OrdemServico>, f: FiltroRelatorio): Resultado {
        if (f.tipo == TipoRelatorio.Equipamento && f.serie.isBlank()) throw ErroServidor("Escolha a frota / equipamento.")
        if (f.tipo == TipoRelatorio.Cliente && f.cliente.isBlank()) throw ErroServidor("Escolha o cliente.")
        val r = escolhidas(ordens, f)
        if (r.lista.isEmpty()) throw ErroServidor(if (f.tipo == TipoRelatorio.Periodo) "Nenhuma OS nesse período." else "Marque pelo menos uma OS.")
        return r
    }

    fun titulo(f: FiltroRelatorio, r: Resultado) = when (f.tipo) {
        TipoRelatorio.Equipamento -> "Histórico do equipamento ${r.lista.last().serie}"
        TipoRelatorio.Cliente -> "Histórico do cliente ${r.lista.first().cliente}"
        TipoRelatorio.Periodo -> (if (" a " in r.periodo.texto) "Resumo de " else "Resumo do dia ") + r.periodo.texto
    }

    fun nomeArquivo(f: FiltroRelatorio, r: Resultado, ext: String) =
        "SYNCRONAG - " + (if (ext == "xlsx") "OS - " + when (f.tipo) { TipoRelatorio.Periodo -> r.periodo.texto; TipoRelatorio.Equipamento -> f.serie; TipoRelatorio.Cliente -> f.cliente } else titulo(f, r)).replace(Regex("[\\\\/:*?\"<>|]"), "-") + ".$ext"

    private fun pecasDe(o: OrdemServico) = o.pecas + (o.finalizacao?.pecasExtras ?: emptyList())
    private fun etapa(o: OrdemServico) = when (o.status) {
        StatusOs.Entregue -> "Entregue"; StatusOs.Pronto -> "Pronto"
        StatusOs.Recebido, StatusOs.AguardandoAutorizacao -> "Recebido"; else -> "Em trabalho"
    }
    private fun horas(min: Int) = Math.round(min / 6.0) / 10.0
    private fun horasTxt(min: Int) = "${min / 60} h" + if (min % 60 > 0) " ${min % 60} min" else ""
    private fun <T> contar(l: List<T>, chave: (T) -> String?) =
        l.mapNotNull(chave).filter { it.isNotBlank() }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key to it.value }
    private fun pecasRank(l: List<OrdemServico>) =
        l.flatMap { pecasDe(it) }.groupBy { it.nome.trim() }.map { (k, v) -> k to v.sumOf { it.quantidade } }.sortedByDescending { it.second }

    // ======================= Excel (.xlsx) =======================
    fun excel(lista: List<OrdemServico>, comValores: Boolean, saida: OutputStream) {
        val cab = listOf("Nº OS", "Data de entrada", "Situação", "Etapa", "Cliente", "Telefone", "Equipamento", "Frota / SN", "Unidade", "Tipo", "Categoria",
            "Problema", "Peças", "Recebido por", "Serviço executado", "Mão de obra (h)", "Quem arrumou", "Finalizado em", "Retirado por", "Entregue em", "Retorno") +
            if (comValores) listOf("Total (R$)", "Pago (R$)", "Saldo (R$)") else emptyList()
        fun local(ms: Long?) = ms?.takeIf { it > 0 }?.let { val c = Calendar.getInstance().apply { timeInMillis = it }
            Data(Calendar.getInstance(utc).apply { clear(); set(c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)) }.timeInMillis) }
        val linhas = lista.map { o -> val f = o.finalizacao; val e = o.entrega; val c = o.cobranca
            listOf<Any?>(o.numero, Data(o.data), etapa(o), o.status.rotulo, o.cliente, o.telefone, o.aeronave, o.serie, o.unidadeNome, o.tipo.rotulo, o.categoria,
                o.problema, pecasDe(o).joinToString("; ") { "${it.quantidade}× ${it.nome}" }, o.tecnicoNome, f?.servicoExecutado, f?.let { horas(it.minutosMaoDeObra) },
                f?.tecnicoNome, local(f?.assinadaEm), e?.retiradoPor, local(e?.em), if (o.retorno) "Sim" else "Não") +
                if (comValores) listOf(c?.total, c?.pago, c?.saldo) else emptyList()
        }
        val pecas = lista.flatMap { o -> pecasDe(o).map { listOf<Any?>(o.numero, Data(o.data), o.cliente, o.aeronave, o.serie, it.nome, it.quantidade, o.finalizacao?.tecnicoNome ?: o.tecnicoNome) } }
        Xlsx.escrever(saida, listOf(
            Xlsx.Aba("Ordens de serviço", cab, linhas, listOf(8, 12, 12, 20, 24, 15, 22, 14, 14, 11, 18, 40, 36, 18, 40, 10, 18, 12, 18, 12, 8, 11, 11, 11)),
            Xlsx.Aba("Peças", listOf("Nº OS", "Data de entrada", "Cliente", "Equipamento", "Frota / SN", "Peça", "Quantidade", "Técnico"), pecas, listOf(8, 12, 24, 22, 14, 30, 10, 18)),
        ))
    }

    class Data(val ms: Long)

    // ======================= PDF =======================
    fun pdf(ctx: Context, f: FiltroRelatorio, r: Resultado, empresa: String, codigoEmpresa: String, por: String, comValores: Boolean, saida: OutputStream) {
        val d = DocPdf(ctx, empresa, codigoEmpresa, titulo(f, r), "Gerado em ${diaHora(System.currentTimeMillis())} por $por")
        val l = r.lista
        val minutos = l.sumOf { it.finalizacao?.minutosMaoDeObra ?: 0 }
        val retornos = l.count { it.retorno }
        d.faixa(r.filtros)
        when (f.tipo) {
            TipoRelatorio.Equipamento -> {
                val o0 = l.last()
                d.faixa("${o0.aeronave} · Frota/SN ${o0.serie} · Cliente: ${o0.cliente}")
                d.numeros(listOf("${l.size}" to "vezes na oficina", "$retornos" to "retornos", "${horas(minutos)} h" to "de mão de obra", dia(l.first().data) to "primeira entrada"))
                d.titulo("Linha do tempo")
                d.tabela(listOf("OS", "Entrada", "O que tinha", "O que foi feito", "Quem arrumou", "Situação"), listOf(0.7f, 1f, 2.2f, 2.2f, 1.4f, 1.1f),
                    l.map { o -> listOf("%04d".format(o.numero), dia(o.data), (o.categoria.ifBlank { o.tipo.rotulo }) + if (o.problema.isNotBlank()) "\n${o.problema}" else "",
                        o.finalizacao?.servicoExecutado ?: "—", o.finalizacao?.tecnicoNome ?: "—", o.status.rotulo) })
                d.titulo("Quem trabalhou"); d.ranking(contar(l) { it.finalizacao?.tecnicoNome }, "Técnico")
                d.titulo("Peças trocadas"); d.ranking(pecasRank(l), "Peça")
            }
            TipoRelatorio.Cliente -> {
                val porEquip = l.groupBy { normalizar(it.serie) }.values.toList()
                d.numeros(listOf("${l.size}" to "OS escolhidas", "${porEquip.size}" to "equipamentos", "${l.count { it.status.aberta }}" to "em aberto", "$retornos" to "retornos"))
                d.titulo("Equipamentos")
                d.tabela(listOf("Equipamento", "Frota / SN", "Vezes", "Última entrada", "Quem mais arrumou"), listOf(2f, 1.4f, 0.7f, 1.2f, 1.6f),
                    porEquip.map { e -> listOf(e[0].aeronave, e[0].serie, "${e.size}", dia(e.last().data), contar(e) { it.finalizacao?.tecnicoNome }.firstOrNull()?.first ?: "—") })
                d.titulo("O que mais precisou"); d.ranking(contar(l) { it.categoria.ifBlank { it.tipo.rotulo } }, "Categoria")
            }
            TipoRelatorio.Periodo -> {
                d.numeros(listOf("${l.size}" to "OS registradas", "${l.map { normalizar(it.serie) }.toSet().size}" to "equipamentos",
                    "${l.map { normalizar(it.cliente) }.toSet().size}" to "clientes", "${l.count { !it.status.aberta }}" to "entregues"))
                d.numeros(listOf("${l.count { it.status.aberta }}" to "em aberto", "$retornos" to "retornos", "${horas(minutos)} h" to "de mão de obra",
                    "${l.count { it.tipo == TipoManutencao.Preventiva }}" to "preventivas"))
                d.titulo("O que mais quebrou"); d.ranking(contar(l) { it.categoria }, "Categoria")
                d.titulo("Quem arrumou"); d.ranking(contar(l) { it.finalizacao?.tecnicoNome }, "Técnico")
                d.titulo("Equipamentos que mais vieram"); d.ranking(contar(l) { "${it.aeronave} · ${it.serie}" }, "Equipamento")
                d.titulo("Peças mais usadas"); d.ranking(pecasRank(l), "Peça")
                d.titulo("Clientes que mais vieram"); d.ranking(contar(l) { it.cliente }, "Cliente")
                if (!f.detalhes) {
                    d.titulo("Ordens de serviço")
                    d.tabela(listOf("OS", "Entrada", "Cliente", "Equipamento", "Frota / SN", "Quem arrumou", "Situação"), listOf(0.7f, 1f, 1.8f, 1.6f, 1.2f, 1.4f, 1.1f),
                        l.map { o -> listOf("%04d".format(o.numero), dia(o.data), o.cliente, o.aeronave, o.serie, o.finalizacao?.tecnicoNome ?: "—", etapa(o)) })
                }
            }
        }
        if (comValores) {
            val c = l.mapNotNull { it.cobranca }
            d.titulo("Valores")
            d.numeros(listOf(reais(c.sumOf { it.total }) to "cobrado", reais(c.sumOf { it.pago }) to "recebido", reais(c.sumOf { it.saldo }) to "a receber", "${c.size}" to "OS cobradas"))
        }
        if (f.detalhes) {
            d.titulo("Detalhe de cada OS")
            l.forEach { o ->
                val fz = o.finalizacao; val e = o.entrega; val c = if (comValores) o.cobranca else null
                d.ficha("OS nº %04d · %s".format(o.numero, dia(o.data)), o.status.rotulo, listOfNotNull(
                    "Cliente" to o.cliente, "Equipamento" to "${o.aeronave} · ${o.serie}",
                    "Manutenção" to o.tipo.rotulo + (if (o.categoria.isNotBlank()) " · ${o.categoria}" else "") + if (o.retorno) " · retorno" else "",
                    o.problema.takeIf { it.isNotBlank() }?.let { "Problema" to it },
                    "Recebido por" to "${o.tecnicoNome} · ${o.unidadeNome}",
                    fz?.let { "Serviço executado" to it.servicoExecutado },
                    fz?.let { "Quem arrumou" to "${it.tecnicoNome} em ${diaHora(it.assinadaEm)} · ${horasTxt(it.minutosMaoDeObra)} de mão de obra" },
                    "Peças" to (pecasDe(o).joinToString(", ") { "${it.quantidade}× ${it.nome}" }.ifBlank { "Nenhuma" }),
                    e?.let { "Entregue" to "${diaHora(it.em)} · retirado por ${it.retiradoPor}" },
                    c?.let { "Valores" to "Total ${reais(it.total)} · pago ${reais(it.pago)}" + if (it.saldo > 0.005) " · saldo ${reais(it.saldo)}" else "" },
                ))
            }
        }
        d.fechar("SYNCRONAG · relatório · ${plural(l.size, "ordem de serviço", "ordens de serviço")}", saida)
    }

    /** Folha A4 que vai descendo e abre página nova quando acaba o espaço. */
    private class DocPdf(val ctx: Context, val empresa: String, codigo: String, val titulo: String, val gerado: String) {
        val L = 595f; val A = 842f; val M = 36f; val W = L - 2 * M
        val CINZA = Color.rgb(91, 98, 112); val LINHA = Color.rgb(222, 226, 234)
        val doc = PdfDocument(); var n = 0; lateinit var pg: PdfDocument.Page; lateinit var c: Canvas; var y = 0f
        val logo = (if (codigo.isNotEmpty()) Fotos.logo(ctx, codigo) else null) ?: BitmapFactory.decodeResource(ctx.resources, R.drawable.logo)
        init { nova() }

        fun p(t: Float, neg: Boolean = false, cor: Int = Color.rgb(25, 28, 32)) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = t; color = cor; typeface = if (neg) Typeface.DEFAULT_BOLD else Typeface.DEFAULT }
        fun lay(t: String, pa: TextPaint, w: Float) = StaticLayout.Builder.obtain(t, 0, t.length, pa, w.toInt().coerceAtLeast(10)).setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(1f, 1f).build()
        fun desenhar(l: StaticLayout, x: Float, yy: Float) { c.save(); c.translate(x, yy); l.draw(c); c.restore() }

        fun nova() {
            if (n > 0) doc.finishPage(pg)
            n++; pg = doc.startPage(PdfDocument.PageInfo.Builder(L.toInt(), A.toInt(), n).create()); c = pg.canvas
            val lw = minOf(40f * logo.width / logo.height.coerceAtLeast(1), 110f); val lh = lw * logo.height / logo.width.coerceAtLeast(1)
            c.drawBitmap(logo, null, RectF(M, 46f - lh / 2, M + lw, 46f + lh / 2), Paint(Paint.FILTER_BITMAP_FLAG))
            desenhar(lay(titulo, p(15f, true), W - lw - 140f), M + lw + 10f, 28f)
            c.drawText(empresa, M + lw + 10f, 66f, p(9f, cor = CINZA))
            val dir = p(8f, cor = CINZA).apply { textAlign = Paint.Align.RIGHT }
            c.drawText(gerado, L - M, 36f, dir); c.drawText("Página $n", L - M, 48f, dir)
            c.drawRect(M, 76f, L - M, 77.5f, Paint().apply { color = Color.rgb(17, 17, 17) })
            y = 94f
        }
        fun cabe(h: Float) { if (y + h > A - 44f) nova() }

        fun faixa(t: String) {
            val l = lay(t, p(9f), W - 16f); cabe(l.height + 14f)
            c.drawRoundRect(RectF(M, y, L - M, y + l.height + 10f), 6f, 6f, Paint().apply { color = Color.rgb(244, 246, 250) })
            desenhar(l, M + 8f, y + 5f); y += l.height + 16f
        }
        fun titulo(t: String) {
            cabe(40f); y += 6f
            c.drawText(t.uppercase(), M, y + 12f, p(10.5f, true).apply { letterSpacing = 0.08f })
            c.drawRect(M, y + 17f, L - M, y + 17.8f, Paint().apply { color = Color.rgb(17, 17, 17) }); y += 26f
        }
        fun numeros(itens: List<Pair<String, String>>) {
            cabe(52f); val w = (W - 8f * (itens.size - 1)) / itens.size
            itens.forEachIndexed { i, (v, r) -> val x = M + i * (w + 8f)
                c.drawRoundRect(RectF(x, y, x + w, y + 44f), 6f, 6f, Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = LINHA; strokeWidth = 1f })
                c.drawText(v, x + 7f, y + 21f, p(if (v.length > 10) 11f else 15f, true)); c.drawText(r, x + 7f, y + 36f, p(8f, cor = CINZA)) }
            y += 52f
        }
        fun tabela(cab: List<String>, pesos: List<Float>, linhas: List<List<String>>) {
            val ws = pesos.map { it / pesos.sum() * W }
            fun cabecalho() { cabe(20f); c.drawRect(M, y, L - M, y + 17f, Paint().apply { color = Color.rgb(241, 243, 246) })
                c.drawRect(M, y + 16f, L - M, y + 17.5f, Paint().apply { color = Color.rgb(154, 161, 173) })
                var x = M; cab.forEachIndexed { i, t -> c.drawText(t, x + 4f, y + 12f, p(8f, true)); x += ws[i] }; y += 17.5f }
            cabecalho()
            linhas.forEach { l -> val ls = l.mapIndexed { i, t -> lay(t, p(8.5f), ws[i] - 8f) }; val h = ls.maxOf { it.height } + 8f
                if (y + h > A - 44f) { nova(); cabecalho() }
                var x = M; ls.forEachIndexed { i, s -> desenhar(s, x + 4f, y + 4f); x += ws[i] }
                y += h; c.drawRect(M, y, L - M, y + 0.6f, Paint().apply { color = LINHA }) }
            y += 8f
        }
        fun ranking(pares: List<Pair<String, Int>>, rot: String) =
            if (pares.isEmpty()) { cabe(16f); c.drawText("—", M, y + 10f, p(9f, cor = CINZA)); y += 18f }
            else tabela(listOf(rot, "Vezes"), listOf(5f, 1f), pares.take(10).map { listOf(it.first, "${it.second}") })
        fun ficha(cab: String, status: String, kv: List<Pair<String, String>>) {
            val ls = kv.map { (k, v) -> lay(k, p(8.5f, cor = CINZA), 110f) to lay(v.ifBlank { "—" }, p(8.5f), W - 140f) }
            val h = 24f + ls.sumOf { (a, b) -> maxOf(a.height, b.height).toDouble() + 3 }.toFloat() + 6f
            cabe(h + 6f)
            c.drawRoundRect(RectF(M, y, L - M, y + h), 6f, 6f, Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = LINHA; strokeWidth = 1f })
            c.drawText(cab, M + 8f, y + 15f, p(10f, true)); c.drawText(status, L - M - 8f, y + 15f, p(9f, true, CINZA).apply { textAlign = Paint.Align.RIGHT })
            var yy = y + 24f
            ls.forEach { (a, b) -> desenhar(a, M + 8f, yy); desenhar(b, M + 124f, yy); yy += maxOf(a.height, b.height) + 3f }
            y += h + 8f
        }
        fun fechar(rodape: String, saida: OutputStream) {
            c.drawText(rodape, M, A - 22f, p(7.5f, cor = CINZA))
            doc.finishPage(pg); doc.writeTo(saida); doc.close()
        }
    }
}

/** .xlsx mínimo (sem biblioteca): textos em linha, números, datas com formato e cabeçalho azul com filtro. */
object Xlsx {
    class Aba(val nome: String, val cab: List<String>, val linhas: List<List<Any?>>, val larguras: List<Int>)

    private fun x(t: String) = t.filter { it == '\t' || it == '\n' || it == '\r' || it >= ' ' }
        .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
    fun coluna(i: Int): String { var n = i + 1; var s = ""; while (n > 0) { s = ('A' + (n - 1) % 26) + s; n = (n - 1) / 26 }; return s }

    private fun celula(v: Any?, ref: String, estilo: Int = 0): String = when (v) {
        null -> ""
        is String -> if (v.isEmpty()) "" else "<c r=\"$ref\" t=\"inlineStr\"${if (estilo > 0) " s=\"$estilo\"" else ""}><is><t xml:space=\"preserve\">${x(v)}</t></is></c>"
        is Relatorio.Data -> "<c r=\"$ref\" s=\"2\"><v>${v.ms / 86_400_000.0 + 25569}</v></c>"
        is Number -> "<c r=\"$ref\"><v>$v</v></c>"
        else -> celula(v.toString(), ref, estilo)
    }

    fun escrever(saida: OutputStream, abas: List<Aba>) {
        val arquivos = linkedMapOf<String, String>()
        val cabXml = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
        arquivos["[Content_Types].xml"] = cabXml + "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/><Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/><Override PartName=\"/xl/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/>" +
            abas.indices.joinToString("") { "<Override PartName=\"/xl/worksheets/sheet${it + 1}.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>" } + "</Types>"
        arquivos["_rels/.rels"] = cabXml + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/></Relationships>"
        val filtros = abas.mapIndexedNotNull { i, a -> if (a.linhas.isEmpty()) null else "<definedName name=\"_xlnm._FilterDatabase\" localSheetId=\"$i\" hidden=\"1\">'${x(a.nome)}'!\$A\$1:\$${coluna(a.cab.size - 1)}\$${a.linhas.size + 1}</definedName>" }
        arquivos["xl/workbook.xml"] = cabXml + "<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\"><sheets>" +
            abas.mapIndexed { i, a -> "<sheet name=\"${x(a.nome)}\" sheetId=\"${i + 1}\" r:id=\"rId${i + 1}\"/>" }.joinToString("") + "</sheets>" +
            (if (filtros.isEmpty()) "" else "<definedNames>${filtros.joinToString("")}</definedNames>") + "</workbook>"
        arquivos["xl/_rels/workbook.xml.rels"] = cabXml + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
            abas.indices.joinToString("") { "<Relationship Id=\"rId${it + 1}\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet${it + 1}.xml\"/>" } +
            "<Relationship Id=\"rId${abas.size + 1}\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/></Relationships>"
        arquivos["xl/styles.xml"] = cabXml + "<styleSheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><fonts count=\"2\"><font><sz val=\"11\"/><name val=\"Calibri\"/></font><font><b/><sz val=\"11\"/><color rgb=\"FFFFFFFF\"/><name val=\"Calibri\"/></font></fonts><fills count=\"3\"><fill><patternFill patternType=\"none\"/></fill><fill><patternFill patternType=\"gray125\"/></fill><fill><patternFill patternType=\"solid\"><fgColor rgb=\"FF1877F2\"/></patternFill></fill></fills><borders count=\"1\"><border><left/><right/><top/><bottom/><diagonal/></border></borders><cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/></cellStyleXfs><cellXfs count=\"3\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\"/><xf numFmtId=\"0\" fontId=\"1\" fillId=\"2\" borderId=\"0\" xfId=\"0\" applyFont=\"1\" applyFill=\"1\"/><xf numFmtId=\"14\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyNumberFormat=\"1\"/></cellXfs><cellStyles count=\"1\"><cellStyle name=\"Normal\" xfId=\"0\" builtinId=\"0\"/></cellStyles></styleSheet>"
        abas.forEachIndexed { i, a ->
            val sb = StringBuilder(cabXml).append("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><sheetViews><sheetView workbookViewId=\"0\"><pane ySplit=\"1\" topLeftCell=\"A2\" activePane=\"bottomLeft\" state=\"frozen\"/></sheetView></sheetViews><cols>")
            a.larguras.forEachIndexed { j, w -> sb.append("<col min=\"${j + 1}\" max=\"${j + 1}\" width=\"$w\" customWidth=\"1\"/>") }
            sb.append("</cols><sheetData><row r=\"1\">")
            a.cab.forEachIndexed { j, t -> sb.append(celula(t, coluna(j) + 1, 1)) }
            sb.append("</row>")
            a.linhas.forEachIndexed { r, l -> sb.append("<row r=\"${r + 2}\">"); l.forEachIndexed { j, v -> sb.append(celula(v, coluna(j) + (r + 2))) }; sb.append("</row>") }
            sb.append("</sheetData>")
            if (a.linhas.isNotEmpty()) sb.append("<autoFilter ref=\"A1:${coluna(a.cab.size - 1)}${a.linhas.size + 1}\"/>")
            arquivos["xl/worksheets/sheet${i + 1}.xml"] = sb.append("</worksheet>").toString()
        }
        ZipOutputStream(saida).use { z -> arquivos.forEach { (nome, conteudo) -> z.putNextEntry(ZipEntry(nome)); z.write(conteudo.toByteArray(Charsets.UTF_8)); z.closeEntry() } }
    }
}
