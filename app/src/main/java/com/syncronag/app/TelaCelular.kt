package com.syncronag.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun copiar(context: Context, texto: String) {
    (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("SYNCRONAG", texto))
}

/** Suporte: liga e desliga o código no celular da própria conta. */
@Composable
fun TelaCelular(servidor: Servidor, sessao: Sessao, voltar: () -> Unit) {
    val context = LocalContext.current
    val escopo = rememberCoroutineScope()
    var versao by remember { mutableIntStateOf(0) }
    var lista by remember { mutableStateOf<List<Celular>?>(null) }
    var novo by remember { mutableStateOf<NovoCelular?>(null) }
    var codigos by remember { mutableStateOf<List<String>?>(null) }
    var removendo by remember { mutableStateOf<Celular?>(null) }
    var nome by remember { mutableStateOf("Celular de ${sessao.nome}".take(40)) }
    var codigo by remember { mutableStateOf("") }
    var erro by remember { mutableStateOf<String?>(null) }
    var ocupado by remember { mutableStateOf(false) }

    fun fazer(acao: () -> Unit) {
        ocupado = true; erro = null
        escopo.launch {
            erro = withContext(Dispatchers.IO) { runCatching(acao) }.exceptionOrNull()?.let { (it as? ErroServidor)?.message ?: "Não foi possível concluir. Tente de novo." }
            ocupado = false
        }
    }
    LaunchedEffect(versao) { fazer { lista = servidor.celulares(sessao) } }

    TelaComVoltar("Código no celular", voltar) {
        Column {
            Text("Além da senha, a entrada pede um código que muda a cada 30 segundos. Assim, ninguém entra só com a senha.")
            erro?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 10.dp)) }
            val n = novo
            if (n != null) {
                Titulo("Ligue o celular à conta")
                Text("1. Abra seu aplicativo autenticador. Serve o Duo Mobile, o Google Authenticator ou outro.")
                Button(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), onClick = {
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(n.uri))) }
                        .onFailure { erro = "Nenhum aplicativo autenticador encontrado. Copie a chave e cole nele." }
                }) { Text("Abrir no autenticador") }
                Text("2. Se não abrir, escolha \"inserir chave\" no autenticador e cole esta:", modifier = Modifier.padding(top = 12.dp))
                SelectionContainer { Text(n.segredo, fontFamily = FontFamily.Monospace, modifier = Modifier.padding(vertical = 8.dp)) }
                OutlinedButton(onClick = { copiar(context, n.segredo) }) { Text("Copiar chave") }
                Text("3. Digite o código que apareceu.", modifier = Modifier.padding(top = 12.dp))
                OutlinedTextField(
                    value = codigo, onValueChange = { v -> codigo = v.filter { it.isDigit() }.take(6); erro = null },
                    label = { Text("Código de 6 números") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                )
                Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(enabled = !ocupado && codigo.length == 6, onClick = {
                        fazer { codigos = servidor.confirmarCelular(sessao, n.id, codigo); novo = null; codigo = ""; lista = servidor.celulares(sessao) }
                    }) { Text(if (ocupado) "Conferindo…" else "Ativar") }
                    TextButton(onClick = { novo = null; codigo = ""; erro = null }) { Text("Cancelar") }
                }
                Text("Para usar outro celular, faça a ativação pelo painel no computador, que mostra um QR.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 14.dp))
            } else {
                Titulo("Celulares")
                when {
                    lista == null -> if (ocupado) Text("Carregando…") else TextButton(onClick = { versao++ }) { Text("Tentar de novo") }
                    lista!!.isEmpty() -> Text("Nenhum celular ativado. A conta entra só com a senha.")
                    else -> lista!!.forEach { c ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(c.nome, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            TextButton(enabled = !ocupado, onClick = { removendo = c }) { Text("Remover", color = MaterialTheme.colorScheme.error) }
                        }
                        HorizontalDivider()
                    }
                }
                if (lista != null) {
                    Titulo("Adicionar celular")
                    OutlinedTextField(value = nome, onValueChange = { nome = it.take(40) }, label = { Text("Nome do celular") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Button(enabled = !ocupado && nome.isNotBlank(), modifier = Modifier.padding(top = 10.dp), onClick = { fazer { novo = servidor.iniciarCelular(sessao, nome) } }) {
                        Text(if (lista!!.isEmpty()) "Ativar" else "Adicionar")
                    }
                    if (lista!!.isNotEmpty()) TextButton(enabled = !ocupado, onClick = { fazer { codigos = servidor.novosCodigosReserva(sessao) } }) { Text("Gerar novos códigos reserva") }
                }
            }
        }
    }

    codigos?.let { l ->
        AlertDialog(
            onDismissRequest = {},
            title = { Text("Guarde os códigos reserva") },
            text = {
                Column {
                    Text("Se você perder o celular, um deles libera a entrada. Guarde fora do celular. Eles não aparecem de novo.")
                    SelectionContainer { Text(l.joinToString("\n"), fontFamily = FontFamily.Monospace, fontSize = 17.sp, modifier = Modifier.padding(top = 10.dp)) }
                }
            },
            confirmButton = { TextButton(onClick = { codigos = null }) { Text("Já guardei") } },
            dismissButton = { TextButton(onClick = { copiar(context, l.joinToString("\n")) }) { Text("Copiar") } },
        )
    }
    removendo?.let { c ->
        AlertDialog(
            onDismissRequest = { removendo = null },
            title = { Text("Remover ${c.nome}?") },
            text = { Text(if (lista?.size == 1) "É o único celular. A conta volta a entrar só com a senha." else "Os outros celulares continuam valendo.") },
            confirmButton = { TextButton(onClick = { removendo = null; fazer { servidor.removerCelular(sessao, c.id); lista = servidor.celulares(sessao) } }) { Text("Remover", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { removendo = null }) { Text("Cancelar") } },
        )
    }
}
