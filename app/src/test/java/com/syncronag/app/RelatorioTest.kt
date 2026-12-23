package com.syncronag.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Calendar
import java.util.TimeZone
import java.util.zip.ZipInputStream

class RelatorioTest {
    private fun dia(a: Int, m: Int, d: Int) = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { clear(); set(a, m, d) }.timeInMillis
    private fun os(n: Int, data: Long, cliente: String, serie: String) = OrdemServico(
        numero = n, data = data, aeronave = "Drone", cliente = cliente, tipo = TipoManutencao.Corretiva, problema = "P", pecas = listOf(Peca("Hélice & cia <x>", 2)),
        tecnicoId = "t", tecnicoNome = "Bruno", registradaPorNome = "Bruno", assinadaEm = data, serie = serie, unidadeNome = "Matriz", categoria = "Motor",
    )
    private val ordens = listOf(
        os(1, dia(2026, 10, 30), "Fazenda Boa", "SN-1"), os(2, dia(2026, 11, 2), "Fazenda Boa", "SN-1"),
        os(3, dia(2026, 11, 9), "Sítio Verde", "SN-2"), os(4, dia(2026, 11, 20), "fazenda boa", "SN-3"),
    )

    @Test fun `periodo pega tudo de uma data ate a outra, inclusive o ultimo dia`() {
        val r = Relatorio.escolhidas(ordens, FiltroRelatorio(de = dia(2026, 11, 2), ate = dia(2026, 11, 9)))
        assertEquals(listOf(2, 3), r.lista.map { it.numero })
        assertEquals("Período: 02/12/2026 a 09/12/2026", r.filtros)
        assertEquals(listOf(1, 2, 3, 4), Relatorio.escolhidas(ordens, FiltroRelatorio(de = dia(2026, 10, 1), ate = dia(2026, 11, 31))).lista.map { it.numero })
        assertThrows(ErroServidor::class.java) { Relatorio.preparar(ordens, FiltroRelatorio(de = dia(2026, 11, 9), ate = dia(2026, 11, 2))) }
        assertThrows(ErroServidor::class.java) { Relatorio.preparar(ordens, FiltroRelatorio(de = dia(2027, 0, 1), ate = dia(2027, 0, 5))) }
    }

    @Test fun `frota e cliente - todas marcadas por padrao, e so as marcadas quando escolhe`() {
        val frota = FiltroRelatorio(tipo = TipoRelatorio.Equipamento, serie = "sn-1")
        assertEquals(listOf(2, 1), Relatorio.doAlvo(ordens, frota).map { it.numero }) // mais nova primeiro
        assertEquals(listOf(1, 2), Relatorio.escolhidas(ordens, frota).lista.map { it.numero })
        assertEquals(listOf(2), Relatorio.escolhidas(ordens, frota.copy(marcadas = setOf(2))).lista.map { it.numero })
        val cli = FiltroRelatorio(tipo = TipoRelatorio.Cliente, cliente = "Fazenda Boa")
        assertEquals(listOf(1, 2, 4), Relatorio.escolhidas(ordens, cli).lista.map { it.numero }) // ignora maiúsculas
        assertThrows(ErroServidor::class.java) { Relatorio.preparar(ordens, cli.copy(marcadas = emptySet())) }
        assertThrows(ErroServidor::class.java) { Relatorio.preparar(ordens, FiltroRelatorio(tipo = TipoRelatorio.Cliente)) }
    }

    @Test fun `excel e um xlsx valido com as duas abas`() {
        val saida = ByteArrayOutputStream()
        Relatorio.excel(ordens, false, saida)
        val arquivos = mutableMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(saida.toByteArray())).use { z ->
            while (true) { val e = z.nextEntry ?: break; arquivos[e.name] = z.readBytes().toString(Charsets.UTF_8) }
        }
        assertTrue(arquivos.keys.containsAll(listOf("[Content_Types].xml", "xl/workbook.xml", "xl/worksheets/sheet1.xml", "xl/worksheets/sheet2.xml", "xl/styles.xml")))
        val f1 = arquivos["xl/worksheets/sheet1.xml"]!!
        assertTrue(f1.contains("<row r=\"5\">")) // cabeçalho + 4 OS
        assertTrue(arquivos["xl/worksheets/sheet2.xml"]!!.contains("Hélice &amp; cia &lt;x&gt;")) // texto escapado
        assertTrue(f1.contains("s=\"2\"><v>46356.0</v>")) // 30/11/2026 como data do Excel
    }
}
