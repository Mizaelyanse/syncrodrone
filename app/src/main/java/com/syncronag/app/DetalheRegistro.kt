package com.syncronag.app

import androidx.compose.material.icons.filled.MoreVert

import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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

/** Escolher o novo status e dizer o que falta. */
@Composable
internal fun DialogoStatus(atual: StatusOs, opcoes: List<StatusOs>, cancelar: () -> Unit, salvar: (StatusOs, String) -> Unit) {
    var st by remember { mutableStateOf(atual) }
    var obs by remember { mutableStateOf("") }
    var erro by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = cancelar,
        title = { Text("Mudar status") },
        text = {
            Column {
                if (opcoes == StatusOs.antesDaAutorizacao) {
                    Text("Aguardando o cliente aprovar o orçamento: só triagem até lá.", style = MaterialTheme.typography.bodySmall)
                }
                opcoes.forEach { s ->
                    Row(
                        Modifier.fillMaxWidth().clickable { st = s }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        androidx.compose.material3.RadioButton(selected = st == s, onClick = { st = s })
                        Text(s.rotulo)
                    }
                }
                OutlinedTextField(
                    value = obs,
                    onValueChange = { obs = it },
                    label = { Text("O que falta / observação") },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
                erro?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(onClick = { erro = try { salvar(st, obs); null } catch (e: ErroServidor) { e.message } }) { Text("Salvar") }
        },
        dismissButton = { TextButton(onClick = cancelar) { Text("Cancelar") } },
    )
}

@Composable
internal fun DetalheRegistro(
    os: OrdemServico,
    sessao: Sessao,
    aviso: String?,
    voltar: () -> Unit,
    editar: () -> Unit,
    mudarStatus: () -> Unit,
    finalizar: () -> Unit,
    entregar: () -> Unit,
    historico: Int,
    abrirHistorico: () -> Unit,
    confirmar: () -> Unit,
    recusar: () -> Unit,
    transferir: () -> Unit,
    financeiro: @Composable () -> Unit = {},
    /** Grava na auditoria um acesso a dado sensível (CPF, PDF). */
    registrar: (String) -> Unit = {},
    /** Mudança rápida de status (botões grandes): null = ok; senão, o erro. */
    rapido: (StatusOs, String) -> String? = { _, _ -> null },
    /** Plugin Acompanhamento: devolve o link (ou lança erro); null = plugin desligado. */
    acompanhar: (() -> String)? = null,
    /** Técnico pede para voltar etapa (null = ok; senão, o erro). */
    pedirVolta: (String) -> String? = { null },
    /** ADM autoriza (true) ou recusa (false) o pedido. */
    respostaVolta: (Boolean) -> Unit = {},
) {
    ProtegerTela()
    TelaComVoltar("OS nº %04d".format(os.numero), voltar) {
        aviso?.let {
            Text(it, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(bottom = 12.dp))
        }
        val p = os.proposta
        if (p != null) {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF0D9)),
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Edição pendente", fontWeight = FontWeight.Bold, color = Laranja)
                    Text(
                        "Enviada por ${os.propostaPorNome} em ${dataHora(os.propostaEm)}, " +
                            "assinada por ${p.tecnicoNome}.",
                        color = Color(0xFF3D2600),
                    )
                    Text("O que muda:", fontWeight = FontWeight.SemiBold, color = Color(0xFF3D2600))
                    mudancas(os, p).forEach { Text("• $it", color = Color(0xFF3D2600)) }
                    if (sessao.adm) {
                        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = confirmar) { Text("Confirmar edição") }
                            OutlinedButton(onClick = recusar) { Text("Recusar") }
                        }
                    } else {
                        Text(
                            "Aguardando o administrador confirmar. Abaixo, a OS como está valendo.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF3D2600),
                        )
                    }
                }
            }
        }
        CartaoAcoes(os, sessao, historico, editar, mudarStatus, finalizar, entregar, abrirHistorico, transferir, registrar, rapido, acompanhar, pedirVolta, respostaVolta)
        DetalheOs(os, cabecalho = false, verCpfCompleto = if (sessao.adm) ({ registrar("Viu o CPF completo da retirada") }) else null)
        financeiro()
        if (os.editadaPorNome.isNotBlank()) {
            Item(
                "Última edição",
                "${os.editadaPorNome} em ${dataHora(os.editadaEm)}" +
                    if (os.confirmadaPorNome.isNotBlank()) "\nConfirmada por ${os.confirmadaPorNome}" else "",
            )
        }
        Spacer(Modifier.height(24.dp))
    }
}

/**
 * Topo da OS: o andamento em 3 botões grandes (Em trabalho, Aguardando, Finalizar/Entregar)
 * e o resto na engrenagem — o técnico muda o status com um toque, sem menus.
 */
@Composable
private fun CartaoAcoes(
    os: OrdemServico,
    sessao: Sessao,
    historico: Int,
    editar: () -> Unit,
    mudarStatus: () -> Unit,
    finalizar: () -> Unit,
    entregar: () -> Unit,
    abrirHistorico: () -> Unit,
    transferir: () -> Unit,
    registrar: (String) -> Unit,
    rapido: (StatusOs, String) -> String?,
    acompanhar: (() -> String)?,
    pedirVolta: (String) -> String?,
    respostaVolta: (Boolean) -> Unit,
) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val pdf = rememberAcoesPdf(os, sessao, registrar)
    var menu by remember { mutableStateOf(false) }
    var escolhendo by remember { mutableStateOf<GrupoAndamento?>(null) }
    var avancarPara by remember { mutableStateOf<String?>(null) }
    var confirmar by remember { mutableStateOf<StatusOs?>(null) }
    var voltando by remember { mutableStateOf(false) }
    val prazo = LocalRegras.current.prazoAtraso
    val grupo = GrupoAndamento.entries.firstOrNull { os.status in it.status }

    Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        SeloStatus(os.status)
        Text(
            "  ${os.unidadeNome}" + if (os.status.aberta && Inteligencia.atrasada(os, prazo = prazo)) "  ·  atrasada" else "",
            style = MaterialTheme.typography.bodyMedium,
            color = if (os.status.aberta && Inteligencia.atrasada(os, prazo = prazo)) MaterialTheme.colorScheme.error
            else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        // Engrenagem: tudo o que não é do dia a dia
        Box {
            IconButton(onClick = { menu = true }, modifier = Modifier.size(52.dp)) {
                Icon(Icons.Filled.MoreVert, contentDescription = "Mais opções da OS", modifier = Modifier.size(28.dp))
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                val itens = buildList<Pair<String, () -> Unit>> {
                    if (os.status.aberta && os.status != StatusOs.Pronto) add("Mudar status (com detalhe)" to mudarStatus)
                    if (os.status.aberta) add("Transferir de unidade" to transferir)
                    if (os.serie.isNotBlank()) add("Histórico deste equipamento ($historico OS)" to abrirHistorico)
                    if (os.status.aberta) add((if (os.pendente) "Editar dados de entrada de novo" else "Editar dados de entrada") to editar)
                    add("Baixar PDF" to pdf.baixar)
                    add("Compartilhar PDF" to pdf.compartilhar)
                    if (acompanhar != null && os.status.aberta) add("Enviar acompanhamento (WhatsApp)" to {
                        try {
                            abrirWhatsApp(ctx, os.telefone, mensagemAcompanhamento(os, sessao.empresaNome, acompanhar()))
                        } catch (e: ErroServidor) {
                            android.widget.Toast.makeText(ctx, e.message, android.widget.Toast.LENGTH_LONG).show()
                        }
                    })
                }
                itens.forEach { (t, f) -> DropdownMenuItem(text = { Text(t, style = MaterialTheme.typography.bodyLarge) }, onClick = { menu = false; f() }) }
            }
        }
    }

    if (!os.status.aberta) {
        Text(
            "Registro encerrado: só consulta.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 12.dp),
        )
        return
    }

    os.pedidoVolta?.let { p ->
        Card(
            colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF0D9), contentColor = Color(0xFF3D2600)),
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        ) {
            Column(Modifier.padding(14.dp)) {
                Text("Pedido para voltar para \"${p.destino.rotulo}\"", fontWeight = FontWeight.Bold)
                Text("${p.porNome} · ${dataHora(p.em)}", style = MaterialTheme.typography.bodySmall)
                Text("Justificativa: ${p.motivo}", modifier = Modifier.padding(top = 4.dp))
                if (sessao.adm) {
                    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { respostaVolta(true) }) { Text("Autorizar") }
                        OutlinedButton(onClick = { respostaVolta(false) }) { Text("Recusar") }
                    }
                } else {
                    Text("Aguardando o administrador autorizar. A OS continua nesta etapa.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
                }
            }
        }
    }
    // ---------- Linha de etapas (igual à que o cliente vê) + UM botão de avançar ----------
    val etapa = when (grupo) { GrupoAndamento.Aguardando -> 0; GrupoAndamento.Trabalhando -> 1; GrupoAndamento.Saida -> 2; null -> 0 }
    LinhaEtapas(etapa)
    // O que "avançar" faz em cada etapa
    val proximo: Pair<String, () -> Unit>? = when {
        os.status == StatusOs.Pronto -> "Entregar ao cliente" to entregar
        grupo == GrupoAndamento.Trabalhando && os.autorizada -> "Finalizar serviço" to finalizar
        grupo == GrupoAndamento.Aguardando && os.autorizada -> "Em trabalho" to { confirmar = StatusOs.EmManutencao }
        grupo == GrupoAndamento.Aguardando -> "Diagnóstico" to { confirmar = StatusOs.EmDiagnostico }
        else -> null // em diagnóstico aguardando o orçamento
    }
    if (proximo != null) {
        Button(
            onClick = { avancarPara = proximo.first },
            modifier = Modifier.fillMaxWidth().height(64.dp),
            shape = RoundedCornerShape(16.dp),
        ) { Text("Avançar: ${proximo.first}  ›", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
    } else {
        Text(
            "Aguardando o cliente aprovar o orçamento para começar a manutenção.",
            color = Color(0xFF6B4E00), style = MaterialTheme.typography.bodyMedium,
        )
    }
    // Ações menores: pausar (técnico) e voltar etapa (só ADM)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        if ((grupo == GrupoAndamento.Trabalhando || os.status == StatusOs.Pronto) && os.pedidoVolta == null) {
            TextButton(onClick = { voltando = true }) { Text(if (sessao.adm) "‹ Voltar etapa" else "‹ Pedir para voltar etapa") }
        } else Spacer(Modifier.width(1.dp))
        if (grupo == GrupoAndamento.Trabalhando) {
            TextButton(onClick = { escolhendo = GrupoAndamento.Aguardando }) { Text("Pausar") }
        }
    }
    Spacer(Modifier.height(6.dp))

    // Confirmação de avançar
    avancarPara?.let { destino ->
        AlertDialog(
            onDismissRequest = { avancarPara = null },
            title = { Text("Avançar etapa") },
            text = { Text("Deseja mesmo avançar a OS nº %04d para \"$destino\"?".format(os.numero)) },
            confirmButton = {
                TextButton(onClick = { avancarPara = null; proximo?.second?.invoke() }) { Text("Sim, avançar") }
            },
            dismissButton = { TextButton(onClick = { avancarPara = null }) { Text("Cancelar") } },
        )
    }
    // Avançar para "em trabalho" / "diagnóstico": grava com observação opcional
    confirmar?.let { st ->
        var obs by remember { mutableStateOf("") }
        var erro by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { confirmar = null },
            title = { Text(st.rotulo) },
            text = {
                Column {
                    OutlinedTextField(obs, { obs = it }, label = { Text("Observação (opcional)") }, modifier = Modifier.fillMaxWidth())
                    erro?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    erro = rapido(st, if (obs.isBlank()) st.rotulo else "${st.rotulo}: ${obs.trim()}")
                    if (erro == null) confirmar = null
                }) { Text("Confirmar") }
            },
            dismissButton = { TextButton(onClick = { confirmar = null }) { Text("Cancelar") } },
        )
    }
    // Voltar etapa: só o administrador, com motivo
    if (voltando) {
        val destino = destinoVolta(os.status)
        var motivo by remember { mutableStateOf("") }
        var erro by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { voltando = false },
            title = { Text("Voltar etapa") },
            text = {
                Column {
                    Text(
                        if (sessao.adm) "A OS volta para \"${destino.rotulo}\". Fica registrado no andamento e na auditoria."
                        else "O pedido vai para o administrador. A OS só volta para \"${destino.rotulo}\" quando ele autorizar.",
                    )
                    OutlinedTextField(motivo, { motivo = it }, label = { Text("Justificativa (obrigatória)") }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                    erro?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    erro = when {
                        motivo.isBlank() -> "Informe o motivo."
                        sessao.adm -> rapido(destino, "Voltou etapa: ${motivo.trim()}")
                        else -> pedirVolta(motivo)
                    }
                    if (erro == null) voltando = false
                }) { Text(if (sessao.adm) "Voltar etapa" else "Enviar pedido", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { voltando = false }) { Text("Cancelar") } },
        )
    }

    escolhendo?.let { g ->
        DialogoRapido(g, os, fechar = { escolhendo = null }) { st, obs -> rapido(st, obs).also { if (it == null) escolhendo = null } }
    }
}

/** Etapas Recebido → Em trabalho → Pronto → Entregue, com a atual destacada (como o cliente vê). */
@Composable
private fun LinhaEtapas(atual: Int) {
    val nomes = listOf("Recebido", "Em trabalho", "Pronto", "Entregue")
    val cores = listOf(GrupoAndamento.Aguardando.pasta, GrupoAndamento.Trabalhando.pasta, GrupoAndamento.Saida.pasta, Color(0xFF607D8B))
    Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalAlignment = Alignment.Top) {
        nomes.forEachIndexed { i, nome ->
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f).height(3.dp).background(if (i == 0) Color.Transparent else if (i <= atual) cores[atual] else MaterialTheme.colorScheme.outlineVariant))
                    Box(
                        Modifier.size(if (i == atual) 24.dp else 16.dp)
                            .background(if (i <= atual) cores[atual] else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(50)),
                    )
                    Box(Modifier.weight(1f).height(3.dp).background(if (i == nomes.lastIndex) Color.Transparent else if (i < atual) cores[atual] else MaterialTheme.colorScheme.outlineVariant))
                }
                Text(
                    nome,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    fontWeight = if (i == atual) FontWeight.Bold else FontWeight.Normal,
                    color = if (i <= atual) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
    }
}

/** Botão grande e colorido do andamento (fácil de tocar com luva/mão suja). */
@Composable
private fun BotaoAndamento(
    texto: String,
    g: GrupoAndamento,
    atual: Boolean,
    modifier: Modifier,
    habilitado: Boolean = true,
    onClick: () -> Unit,
) {
    val fundo = when {
        !habilitado -> MaterialTheme.colorScheme.surfaceVariant
        atual -> g.cor
        else -> g.fundo
    }
    val cor = when {
        !habilitado -> MaterialTheme.colorScheme.onSurfaceVariant
        atual -> Color.White
        else -> g.cor
    }
    Box(
        modifier
            .height(64.dp)
            .background(fundo, RoundedCornerShape(14.dp))
            .border(2.dp, if (habilitado) g.cor else Color.Transparent, RoundedCornerShape(14.dp))
            .clickable(enabled = habilitado, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = texto + if (atual) " (atual)" else "" },
        contentAlignment = Alignment.Center,
    ) {
        Text(texto, color = cor, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
    }
}

/** Um toque escolhe o motivo; a observação é opcional. */
@Composable
private fun DialogoRapido(g: GrupoAndamento, os: OrdemServico, fechar: () -> Unit, salvar: (StatusOs, String) -> String?) {
    var obs by remember { mutableStateOf("") }
    var erro by remember { mutableStateOf<String?>(null) }
    val opcoes: List<Triple<String, StatusOs, String>> = if (g == GrupoAndamento.Trabalhando) {
        listOfNotNull(
            Triple("Diagnóstico", StatusOs.EmDiagnostico, "Em diagnóstico"),
            if (os.autorizada) Triple("Manutenção", StatusOs.EmManutencao, "Em manutenção") else null,
        )
    } else {
        if (os.autorizada) listOf(
            Triple("Peça", StatusOs.AguardandoPeca, "Aguardando peça"),
            Triple("Cliente", StatusOs.Aguardando, "Aguardando o cliente"),
            Triple("Outro", StatusOs.Aguardando, "Aguardando"),
        ) else listOf(Triple("Aprovação do orçamento", StatusOs.AguardandoAutorizacao, "Aguardando aprovação do orçamento"))
    }
    AlertDialog(
        onDismissRequest = fechar,
        title = { Text(g.titulo, color = g.cor, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = obs,
                    onValueChange = { obs = it },
                    label = { Text("Observação (opcional)") },
                    modifier = Modifier.fillMaxWidth(),
                )
                opcoes.forEach { (rotulo, st, padrao) ->
                    Button(
                        onClick = { erro = salvar(st, if (obs.isBlank()) padrao else "$padrao: ${obs.trim()}") },
                        colors = ButtonDefaults.buttonColors(containerColor = g.cor, contentColor = Color.White),
                        modifier = Modifier.fillMaxWidth().height(56.dp),
                    ) { Text(rotulo, style = MaterialTheme.typography.titleMedium) }
                }
                erro?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = fechar) { Text("Cancelar") } },
    )
}

/** Lista legível do que a edição pendente altera. */
internal fun mudancas(a: OrdemServico, b: OrdemServico): List<String> {
    fun pecas(o: OrdemServico) =
        if (o.pecas.isEmpty()) "nenhuma" else o.pecas.joinToString(", ") { "${it.quantidade}× ${it.nome}" }
    val l = mutableListOf<String>()
    if (a.data != b.data) l += "Data: ${formatarData(a.data)} → ${formatarData(b.data)}"
    if (a.aeronave != b.aeronave) l += "Equipamento: ${a.aeronave} → ${b.aeronave}"
    if (a.cliente != b.cliente) l += "Cliente: ${a.cliente} → ${b.cliente}"
    if (a.tipo != b.tipo) l += "Manutenção: ${a.tipo.rotulo} → ${b.tipo.rotulo}"
    if (a.problema != b.problema) l += "Problema: ${a.problema.ifBlank { "—" }} → ${b.problema.ifBlank { "—" }}"
    if (pecas(a) != pecas(b)) l += "Peças: ${pecas(a)} → ${pecas(b)}"
    if (a.tecnicoNome != b.tecnicoNome) l += "Mecânico: ${a.tecnicoNome} → ${b.tecnicoNome}"
    if (l.isEmpty()) l += "Nenhum campo alterado (apenas nova assinatura)"
    return l
}

/** Transferir o drone para outra unidade (motivo obrigatório). */
@Composable
internal fun DialogoTransferir(
    unidades: List<Unidade>,
    atual: String,
    cancelar: () -> Unit,
    salvar: (String, String) -> Unit,
) {
    var destino by remember { mutableStateOf(unidades.firstOrNull { it.id != atual }?.id ?: "") }
    var obs by remember { mutableStateOf("") }
    var erro by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = cancelar,
        title = { Text("Transferir de unidade") },
        text = {
            Column {
                unidades.filter { it.id != atual }.forEach { u ->
                    Row(
                        Modifier.fillMaxWidth().clickable { destino = u.id }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        androidx.compose.material3.RadioButton(selected = destino == u.id, onClick = { destino = u.id })
                        Text(u.nome)
                    }
                }
                OutlinedTextField(
                    value = obs,
                    onValueChange = { obs = it },
                    label = { Text("Motivo da transferência") },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
                erro?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                erro = try { salvar(destino, obs); null } catch (e: ErroServidor) { e.message }
            }) { Text("Transferir") }
        },
        dismissButton = { TextButton(onClick = cancelar) { Text("Cancelar") } },
    )
}
