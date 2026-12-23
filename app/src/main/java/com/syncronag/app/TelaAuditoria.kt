package com.syncronag.app

import androidx.compose.material3.Card
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Locale

private const val MOSTRAR_ATE = 300

/** Auditoria do ADM: tudo o que foi feito no app, quem fez e quando. Só leitura. */
@Composable
fun TelaAuditoria(servidor: Servidor, sessao: Sessao, voltar: () -> Unit, abrirOs: (Int) -> Unit) {
    val todos = remember { servidor.auditoria(sessao) }
    var busca by rememberSaveable { mutableStateOf("") }
    val achados = remember(busca) { filtrarAuditoria(todos, busca) }
    val dh = remember { SimpleDateFormat("dd/MM/yyyy HH:mm", Locale("pt", "BR")) }
    ProtegerTela()
    var pedindo by remember { mutableStateOf(false) }
    var resposta by remember { mutableStateOf<String?>(null) }
    TelaComVoltar("Auditoria", voltar) {
        Text(
            "Registro permanente de tudo o que é feito no app.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Card(Modifier.fillMaxWidth().padding(top = 8.dp)) {
            Column(Modifier.padding(14.dp)) {
                Text("Precisa da auditoria oficial?", fontWeight = FontWeight.SemiBold)
                Text("A SYNCRONAG envia pelo WhatsApp o PDF com selo de garantia, que qualquer pessoa pode conferir.", style = MaterialTheme.typography.bodySmall)
                resposta?.let { Text(it, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 6.dp)) }
                OutlinedButton(onClick = { pedindo = true }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) { Text("Pedir PDF com selo") }
            }
        }
        OutlinedTextField(
            value = busca,
            onValueChange = { busca = it },
            label = { Text("Buscar (pessoa, ação, nº da OS, data)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        )
        // A data também entra na busca (ex.: "18/12")
        val lista = if (busca.contains('/')) {
            val partes = busca.split(Regex("\\s+")).partition { it.contains('/') }
            filtrarAuditoria(todos, partes.second.joinToString(" ")).filter { r -> partes.first.all { dh.format(r.em).contains(it) } }
        } else achados
        Text(
            if (lista.isEmpty()) "Nada encontrado." else plural(lista.size, "registro", "registros") + if (lista.size > MOSTRAR_ATE) " · mostrando os $MOSTRAR_ATE mais recentes" else "",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
        lista.take(MOSTRAR_ATE).forEach { r ->
            Column(
                Modifier.fillMaxWidth()
                    .then(if (r.os > 0) Modifier.clickable { abrirOs(r.os) } else Modifier)
                    .padding(vertical = 10.dp),
            ) {
                Text(
                    "${dh.format(r.em)} · ${r.porNome}" + if (r.papel.isNotBlank()) " (${r.papel})" else "",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    (if (r.os > 0) "OS nº %04d · ".format(r.os) else "") + r.acao,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            HorizontalDivider()
        }
    }
    if (pedindo) DialogoPedidoSelo(servidor, sessao, { pedindo = false }) { resposta = it; pedindo = false }
}

@Composable
private fun DialogoPedidoSelo(servidor: Servidor, sessao: Sessao, fechar: () -> Unit, enviado: (String) -> Unit) {
    var zap by remember { mutableStateOf("") }
    var motivo by remember { mutableStateOf("") }
    var erro by remember { mutableStateOf<String?>(null) }
    var enviando by remember { mutableStateOf(false) }
    val escopo = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = { if (!enviando) fechar() },
        title = { Text("Pedir auditoria com selo") },
        text = {
            Column {
                Text("Vamos chamar você no WhatsApp e enviar o PDF na conversa.", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(zap, { zap = it; erro = null }, label = { Text("WhatsApp com DDD") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                OutlinedTextField(motivo, { motivo = it }, label = { Text("Motivo ou período (opcional)") }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
                erro?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 6.dp)) }
            }
        },
        confirmButton = {
            TextButton(enabled = !enviando, onClick = {
                enviando = true
                escopo.launch {
                    val r = withContext(Dispatchers.IO) { runCatching { servidor.pedirAuditoriaComSelo(sessao, zap, motivo) } }
                    enviando = false
                    r.onSuccess { enviado("Pedido enviado. A SYNCRONAG vai chamar você no WhatsApp.") }.onFailure { erro = it.message ?: "Não foi possível enviar." }
                }
            }) { Text(if (enviando) "Enviando…" else "Enviar pedido") }
        },
        dismissButton = { TextButton(enabled = !enviando, onClick = fechar) { Text("Cancelar") } },
    )
}
