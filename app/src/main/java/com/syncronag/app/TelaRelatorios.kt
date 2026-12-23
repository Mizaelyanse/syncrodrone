package com.syncronag.app

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Relatórios: por período (só o mês), por frota ou por cliente (marcando as OS). PDF e Excel. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TelaRelatorios(servidor: Servidor, sessao: Sessao, voltar: () -> Unit) {
    val ctx = LocalContext.current
    val escopo = rememberCoroutineScope()
    val ordens = remember { servidor.ordens(sessao) }
    val valoresPossiveis = remember { sessao.pode(Permissao.FINANCEIRO) && servidor.pluginAtivo(sessao.empresa, PLUGIN_ESTOQUE_FINANCEIRO) }
    var f by remember { mutableStateOf(FiltroRelatorio(de = Relatorio.inicioDoMes(), ate = Relatorio.hojeUtc())) }
    var escolhendo by remember { mutableStateOf<String?>(null) } // "de" ou "ate"
    var erro by remember { mutableStateOf<String?>(null) }
    var gerando by remember { mutableStateOf(false) }
    val clientes = remember { ordens.map { it.cliente }.filter { it.isNotBlank() }.distinctBy { normalizar(it) }.sortedBy { normalizar(it) } }
    val frotas = remember { ordens.filter { it.serie.isNotBlank() }.distinctBy { normalizar(it.serie) }.sortedBy { normalizar(it.serie) } }
    val alvo = Relatorio.doAlvo(ordens, f)
    val marcadas = f.marcadas ?: alvo.map { it.numero }.toSet()
    val atual = runCatching { Relatorio.escolhidas(ordens, f) }
    fun registrar(t: String) = runCatching { servidor.registrarAcesso(sessao, t) }

    val salvarExcel = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")) { uri ->
        if (uri != null) escopo.launch {
            val r = Relatorio.preparar(ordens, f)
            val ok = withContext(Dispatchers.IO) { runCatching { ctx.contentResolver.openOutputStream(uri)!!.use { Relatorio.excel(r.lista, valoresPossiveis, it) } }.isSuccess }
            if (ok) registrar("Exportou planilha Excel (${plural(r.lista.size, "OS", "OS")}, ${r.periodo.texto})")
            Toast.makeText(ctx, if (ok) "Planilha salva." else "Não foi possível salvar a planilha.", Toast.LENGTH_SHORT).show()
        }
    }
    val salvarPdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null) escopo.launch {
            val r = Relatorio.preparar(ordens, f)
            val ok = withContext(Dispatchers.IO) { runCatching { ctx.contentResolver.openOutputStream(uri)!!.use {
                Relatorio.pdf(ctx, f, r, sessao.empresaNome, sessao.empresa, sessao.nome, valoresPossiveis && f.valores, it) } }.isSuccess }
            if (ok) registrar("Gerou relatório em PDF (${Relatorio.titulo(f, r)})")
            Toast.makeText(ctx, if (ok) "PDF salvo." else "Não foi possível salvar o PDF.", Toast.LENGTH_SHORT).show()
        }
    }
    fun tentar(acao: (Relatorio.Resultado) -> Unit) {
        erro = null
        runCatching { Relatorio.preparar(ordens, f) }.onSuccess(acao).onFailure { erro = it.message }
    }
    fun compartilharPdf(r: Relatorio.Resultado) {
        gerando = true
        escopo.launch {
            val arq = withContext(Dispatchers.IO) {
                runCatching {
                    Pdf.limparAntigos(ctx)
                    File(File(ctx.cacheDir, "pdf").apply { mkdirs() }, Relatorio.nomeArquivo(f, r, "pdf")).also { a ->
                        a.outputStream().use { Relatorio.pdf(ctx, f, r, sessao.empresaNome, sessao.empresa, sessao.nome, valoresPossiveis && f.valores, it) }
                    }
                }.getOrNull()
            }
            gerando = false
            if (arq == null) { erro = "Não foi possível gerar o PDF."; return@launch }
            registrar("Gerou relatório em PDF (${Relatorio.titulo(f, r)})")
            val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.arquivos", arq)
            ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("application/pdf").putExtra(Intent.EXTRA_STREAM, uri)
                .putExtra(Intent.EXTRA_SUBJECT, Relatorio.titulo(f, r)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Enviar relatório"))
        }
    }

    TelaComVoltar("Relatórios", voltar) {
        Text("Tipo de relatório", fontWeight = FontWeight.SemiBold)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TipoRelatorio.entries.forEach { t -> FilterChip(selected = f.tipo == t, onClick = { f = f.copy(tipo = t, marcadas = null); erro = null }, label = { Text(t.rotulo) }) }
        }
        Spacer(Modifier.height(6.dp))
        when (f.tipo) {
            TipoRelatorio.Periodo -> {
                Text("Período", fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = { escolhendo = "de" }, modifier = Modifier.weight(1f)) { Text("De: " + (f.de?.let { formatarData(it) } ?: "escolher")) }
                    OutlinedButton(onClick = { escolhendo = "ate" }, modifier = Modifier.weight(1f)) { Text("Até: " + (f.ate?.let { formatarData(it) } ?: "escolher")) }
                }
                Text("Entram todas as OS que deram entrada nesse intervalo.", style = MaterialTheme.typography.bodySmall)
            }
            TipoRelatorio.Equipamento -> CampoSugestao("Frota / equipamento", f.serie, "Digite a frota ou o nº de série", frotas.map { it.serie },
                rotulos = frotas.associate { it.serie to "${it.serie} · ${it.aeronave} · ${it.cliente}" }) { f = f.copy(serie = it, marcadas = null) }
            TipoRelatorio.Cliente -> CampoSugestao("Cliente", f.cliente, "Digite o nome do cliente", clientes) { f = f.copy(cliente = it, marcadas = null) }
        }
        // As OS do alvo, com a data em destaque, para marcar
        if (f.tipo != TipoRelatorio.Periodo && alvo.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                .clickable { f = f.copy(marcadas = if (marcadas.size == alvo.size) emptySet() else null) }) {
                Checkbox(marcadas.size == alvo.size, { f = f.copy(marcadas = if (it) null else emptySet()) })
                Text("Todas as OS (${alvo.size})", fontWeight = FontWeight.SemiBold)
            }
            alvo.forEach { o ->
                val marcada = o.numero in marcadas
                Card(Modifier.fillMaxWidth().padding(vertical = 3.dp).clickable { f = f.copy(marcadas = if (marcada) marcadas - o.numero else marcadas + o.numero) }) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(end = 10.dp)) {
                        Checkbox(marcada, { f = f.copy(marcadas = if (it) marcadas + o.numero else marcadas - o.numero) })
                        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                            Text(formatarData(o.data) + "  ·  OS nº %04d".format(o.numero), fontWeight = FontWeight.Bold)
                            Text((if (f.tipo == TipoRelatorio.Cliente) "${o.aeronave} · ${o.serie}" else o.cliente) +
                                (o.categoria.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""), style = MaterialTheme.typography.bodySmall)
                        }
                        Text(o.status.rotulo, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp)) {
                atual.onSuccess { Text(plural(it.lista.size, "OS no relatório", "OS no relatório"), fontWeight = FontWeight.SemiBold) }
                    .onFailure { Text(it.message ?: "", color = MaterialTheme.colorScheme.error) }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { f = f.copy(detalhes = !f.detalhes) }) {
                    Checkbox(f.detalhes, { f = f.copy(detalhes = it) }); Text("PDF com o detalhe de cada OS", style = MaterialTheme.typography.bodyMedium)
                }
                if (valoresPossiveis) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { f = f.copy(valores = !f.valores) }) {
                    Checkbox(f.valores, { f = f.copy(valores = it) }); Text("Incluir valores (cobrança e pagamentos)", style = MaterialTheme.typography.bodyMedium)
                }
                erro?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(vertical = 4.dp)) }
                Button(onClick = { tentar { compartilharPdf(it) } }, enabled = !gerando, modifier = Modifier.fillMaxWidth()) { Text(if (gerando) "Gerando…" else "Gerar PDF e enviar") }
                OutlinedButton(onClick = { tentar { salvarPdf.launch(Relatorio.nomeArquivo(f, it, "pdf")) } }, modifier = Modifier.fillMaxWidth()) { Text("Salvar PDF no celular") }
                OutlinedButton(onClick = { tentar { salvarExcel.launch(Relatorio.nomeArquivo(f, it, "xlsx")) } }, modifier = Modifier.fillMaxWidth()) { Text("Exportar Excel (.xlsx)") }
            }
        }
    }
    escolhendo?.let { qual ->
        EscolherData(if (qual == "de") f.de else f.ate, { escolhendo = null }) { d -> f = if (qual == "de") f.copy(de = d) else f.copy(ate = d) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EscolherData(inicial: Long?, fechar: () -> Unit, escolher: (Long?) -> Unit) {
    val estado = rememberDatePickerState(initialSelectedDateMillis = inicial)
    DatePickerDialog(
        onDismissRequest = fechar,
        confirmButton = { TextButton(onClick = { escolher(estado.selectedDateMillis); fechar() }) { Text("OK") } },
        dismissButton = { TextButton(onClick = fechar) { Text("Cancelar") } },
    ) { DatePicker(estado) }
}

/** Campo com sugestões tocáveis logo abaixo (cliente, frota/SN). */
@Composable
private fun CampoSugestao(rotulo: String, valor: String, dica: String, opcoes: List<String>, rotulos: Map<String, String> = emptyMap(), mudar: (String) -> Unit) {
    var texto by remember(valor) { mutableStateOf(valor) }
    OutlinedTextField(texto, { texto = it; mudar(it) }, label = { Text(rotulo) }, placeholder = { Text(dica) }, singleLine = true,
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
    val b = normalizar(texto)
    if (b.isNotEmpty() && opcoes.none { normalizar(it) == b }) {
        opcoes.filter { normalizar(rotulos[it] ?: it).contains(b) }.take(5).forEach { o ->
            Text(rotulos[o] ?: o, color = MaterialTheme.colorScheme.primary, modifier = Modifier.fillMaxWidth().clickable { texto = o; mudar(o) }.padding(vertical = 8.dp, horizontal = 4.dp))
        }
    }
}
