package com.syncronag.app

import androidx.compose.material3.OutlinedTextField
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Locale

internal val dataHoraCurta = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale("pt", "BR"))

/** Plugins da empresa: o ADM mostra interesse e a SYNCRONAG libera. */
@Composable
fun TelaPlugins(servidor: Servidor, sessao: Sessao, voltar: () -> Unit, mudou: () -> Unit) {
    var versao by remember { mutableStateOf(0) }
    var aviso by remember { mutableStateOf<String?>(null) }
    TelaComVoltar("Plugins", voltar) {
        Text(
            "Recursos extras que a SYNCRONAG libera para a sua empresa. Toque em \"Tenho interesse\": " +
                "o pedido chega para nós e, aprovado, o menu do plugin aparece no app.",
            style = MaterialTheme.typography.bodyMedium,
        )
        aviso?.let { Text(it, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp)) }
        PLUGINS.forEach { p ->
            val st = remember(versao) { servidor.statusPlugin(sessao.empresa, p.id) }
            Card(Modifier.fillMaxWidth().padding(top = 12.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(p.nome, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        Text(
                            if (!p.pronto) "Em breve" else st.rotulo,
                            style = MaterialTheme.typography.labelMedium,
                            color = when {
                                !p.pronto -> MaterialTheme.colorScheme.onSurfaceVariant
                                st == StatusPlugin.Ativo -> Color(0xFF14532D)
                                st == StatusPlugin.Pendente -> Color(0xFF7A3E00)
                                else -> MaterialTheme.colorScheme.primary
                            },
                        )
                    }
                    Text(p.descricao, style = MaterialTheme.typography.bodyMedium)
                    if (p.pronto && (st == StatusPlugin.Disponivel || st == StatusPlugin.Recusado)) {
                        Button(onClick = {
                            aviso = try {
                                servidor.pedirPlugin(sessao, p.id)
                                versao++
                                mudou()
                                "Pedido de \"${p.nome}\" enviado para a SYNCRONAG."
                            } catch (e: ErroServidor) {
                                e.message
                            }
                        }) { Text("Tenho interesse") }
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}
