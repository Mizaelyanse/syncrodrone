package com.syncronag.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

/** Plugin Clientes e frota: lista com busca, ficha do cliente (dados, frota e histórico de OS). */
@Composable
fun TelaClientes(servidor: Servidor, sessao: Sessao, voltar: () -> Unit, abrirOs: (Int) -> Unit) {
    var versao by remember { mutableIntStateOf(0) }
    val lista = remember(versao) { servidor.clientes(sessao) }
    var busca by rememberSaveable { mutableStateOf("") }
    var aberto by rememberSaveable { mutableStateOf<String?>(null) } // id do cliente, ou "novo"
    BackHandler(enabled = aberto != null) { aberto = null }

    val cliente = lista.firstOrNull { it.id == aberto }
    if (aberto != null) {
        FichaCliente(servidor, sessao, cliente, { aberto = null }, abrirOs) { salvo -> versao++; aberto = salvo }
        return
    }
    TelaComVoltar("Clientes e frota", voltar) {
        OutlinedTextField(busca, { busca = it }, label = { Text("Buscar nome, CPF/CNPJ, telefone ou frota") },
            singleLine = true, modifier = Modifier.fillMaxWidth())
        Button(onClick = { aberto = "novo" }, modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) { Text("+ Novo cliente") }
        val filtrados = filtrarClientesOficina(lista, busca)
        Text(plural(filtrados.size, "cliente", "clientes"), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
        if (lista.isEmpty()) Text("Nenhum cliente ainda. Eles também entram sozinhos ao registrar uma OS.")
        filtrados.forEach { c ->
            Row(
                Modifier.fillMaxWidth().clickable { aberto = c.id }.padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(c.nome, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        listOf(c.documento, c.telefone, plural(c.frota.size, "equipamento", "equipamentos")).filter { it.isNotBlank() }.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text("›", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            HorizontalDivider()
        }
    }
}

@Composable
private fun FichaCliente(
    servidor: Servidor,
    sessao: Sessao,
    c: Cliente?,
    voltar: () -> Unit,
    abrirOs: (Int) -> Unit,
    salvo: (String) -> Unit,
) {
    var nome by rememberSaveable(c?.id) { mutableStateOf(c?.nome ?: "") }
    var documento by rememberSaveable(c?.id) { mutableStateOf(c?.documento ?: "") }
    var telefone by rememberSaveable(c?.id) { mutableStateOf(c?.telefone ?: "") }
    var email by rememberSaveable(c?.id) { mutableStateOf(c?.email ?: "") }
    var endereco by rememberSaveable(c?.id) { mutableStateOf(c?.endereco ?: "") }
    var obs by rememberSaveable(c?.id) { mutableStateOf(c?.obs ?: "") }
    var erro by remember { mutableStateOf<String?>(null) }
    var ok by remember { mutableStateOf<String?>(null) }

    TelaComVoltar(c?.nome ?: "Novo cliente", voltar) {
        if (c != null) {
            // Resumo do cliente
            val os = remember(c) { servidor.ordensDoCliente(sessao, c) }
            val gasto = os.mapNotNull { it.cobranca?.total }.sum()
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Numero("OS no histórico", "${os.size}", Modifier.weight(1f))
                Numero("Última visita", os.maxByOrNull { it.data }?.let { formatarData(it.data) } ?: "—", Modifier.weight(1f))
            }
            if (gasto > 0) {
                Spacer(Modifier.height(8.dp))
                Numero("Total cobrado", reais(gasto), Modifier.fillMaxWidth())
            }
        }
        Titulo("Dados do cliente")
        OutlinedTextField(nome, { nome = it }, label = { Text("Nome / razão social") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(documento, { documento = it }, label = { Text("CPF ou CNPJ (opcional)") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
        OutlinedTextField(telefone, { telefone = it }, label = { Text("Telefone / WhatsApp") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), modifier = Modifier.fillMaxWidth())
        OutlinedTextField(email, { email = it }, label = { Text("E-mail (opcional)") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), modifier = Modifier.fillMaxWidth())
        OutlinedTextField(endereco, { endereco = it }, label = { Text("Endereço / propriedade (opcional)") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(obs, { obs = it }, label = { Text("Observações (opcional)") }, modifier = Modifier.fillMaxWidth())
        erro?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        ok?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
        Button(onClick = {
            try {
                val novo = servidor.salvarClienteOficina(
                    sessao, Cliente(c?.id ?: "", nome, documento, telefone, email, endereco, obs, frota = c?.frota ?: emptyList()),
                )
                erro = null; ok = "Dados salvos."
                salvo(novo.id)
            } catch (e: ErroServidor) { erro = e.message; ok = null }
        }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) { Text(if (c == null) "Cadastrar cliente" else "Salvar dados") }

        if (c == null) return@TelaComVoltar
        // ---------- Frota ----------
        Titulo("Frota (${c.frota.size})")
        c.frota.forEach { e ->
            Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                Text("${e.modelo} · ${e.serie}", fontWeight = FontWeight.SemiBold)
                val extra = listOf(e.ano.takeIf { it.isNotBlank() }?.let { "Ano $it" }, e.obs.takeIf { it.isNotBlank() }).filterNotNull()
                if (extra.isNotEmpty()) Text(extra.joinToString(" · "), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            HorizontalDivider()
        }
        NovoEquipamento { modelo, serie, ano, o ->
            try { servidor.salvarEquipamento(sessao, c.id, EquipamentoCliente("", modelo, serie, ano, o)); salvo(c.id); null }
            catch (e: ErroServidor) { e.message }
        }
        // ---------- Histórico ----------
        val os = remember(c) { servidor.ordensDoCliente(sessao, c) }
        Titulo("Histórico de OS (${os.size})")
        if (os.isEmpty()) Text("Nenhuma OS ainda.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        os.forEach { o ->
            Row(Modifier.fillMaxWidth().clickable { abrirOs(o.numero) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("OS %04d · %s".format(o.numero, formatarData(o.data)), fontWeight = FontWeight.SemiBold)
                    Text("${o.aeronave} · ${o.serie}" + (o.categoria.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                SeloStatus(o.status)
            }
            HorizontalDivider()
        }
        if (sessao.adm) {
            var confirmando by remember { mutableStateOf(false) }
            TextButton(onClick = {
                if (!confirmando) confirmando = true
                else try { servidor.desativarCliente(sessao, c.id); voltar() } catch (e: ErroServidor) { erro = e.message }
            }, modifier = Modifier.padding(top = 16.dp)) {
                Text(if (confirmando) "Toque de novo para desativar (o histórico fica)" else "Desativar cliente", color = MaterialTheme.colorScheme.error)
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun NovoEquipamento(salvar: (String, String, String, String) -> String?) {
    var abrindo by rememberSaveable { mutableStateOf(false) }
    if (!abrindo) {
        OutlinedButton(onClick = { abrindo = true }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) { Text("+ Adicionar equipamento") }
        return
    }
    var modelo by rememberSaveable { mutableStateOf("") }
    var serie by rememberSaveable { mutableStateOf("") }
    var ano by rememberSaveable { mutableStateOf("") }
    var obs by rememberSaveable { mutableStateOf("") }
    var erro by remember { mutableStateOf<String?>(null) }
    Column(
        Modifier.fillMaxWidth().padding(top = 8.dp)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp)).padding(12.dp),
    ) {
        Text("Novo equipamento", fontWeight = FontWeight.SemiBold)
        OutlinedTextField(modelo, { modelo = it }, label = { Text("Modelo") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(serie, { serie = it }, label = { Text("Frota / nº de série") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(ano, { ano = it }, label = { Text("Ano (opcional)") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
        OutlinedTextField(obs, { obs = it }, label = { Text("Observação (opcional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        erro?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
            Button(onClick = {
                erro = salvar(modelo, serie, ano, obs)
                if (erro == null) { abrindo = false; modelo = ""; serie = ""; ano = ""; obs = "" }
            }) { Text("Salvar equipamento") }
            TextButton(onClick = { abrindo = false }) { Text("Cancelar") }
        }
    }
}
