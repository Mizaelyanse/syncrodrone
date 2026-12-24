package com.syncronag.app

import androidx.compose.material.icons.filled.Lock

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * Painel do suporte SYNCRONAG. Nós cadastramos e controlamos cada cliente:
 * dados (CNPJ, responsável), usuários e permissões do ADM, plugins, bloqueio,
 * avisos e a auditoria (só leitura — ninguém apaga nada, nem nós).
 */
@Composable
fun TelaSuporte(servidor: Servidor, sessao: Sessao, sair: () -> Unit) {
    // Navegação: "inicio", "clientes", "nova", "plugins", "pedidos", "celular" ou "cliente:<codigo>"
    var tela by rememberSaveable { mutableStateOf("inicio") }
    var versao by remember { mutableIntStateOf(0) } // muda quando os dados mudam
    var aviso by remember { mutableStateOf<String?>(null) }
    var ocupado by remember { mutableStateOf(false) }
    var trocandoSenha by remember { mutableStateOf(false) }
    val escopo = rememberCoroutineScope()

    fun recarregar() { versao++ }
    /** Ação que fala com o servidor (fora da tela) e depois atualiza. */
    fun naNuvem(ok: String, acao: () -> Unit) {
        ocupado = true; aviso = null
        escopo.launch {
            val r = withContext(Dispatchers.IO) { runCatching { acao() } }
            ocupado = false
            aviso = r.exceptionOrNull()?.message ?: ok
            recarregar()
        }
    }
    /** Ação local (vai para a fila de envio na hora). */
    fun local(ok: String, acao: () -> Unit) {
        aviso = try { acao(); ok } catch (e: ErroServidor) { e.message }
        recarregar()
    }
    fun atualizar() = naNuvem("Atualizado.") { if (!servidor.atualizarDaNuvem(sessao)) throw ErroServidor("Sem conexão com o servidor.") }

    BackHandler(enabled = tela != "inicio") { tela = if (tela.startsWith("cliente:")) "clientes" else "inicio"; aviso = null }
    val voltar = { tela = if (tela.startsWith("cliente:")) "clientes" else "inicio"; aviso = null }

    val clientes = remember(versao) { servidor.clientes() }
    val pedidos = remember(versao) { servidor.pedidos() }
    val exclusoes = remember(versao) { servidor.pedidosExclusao().filter { it.concluidoEm == 0L } }
    val travados = remember(versao) { servidor.admsTravados() }

    if (trocandoSenha) DialogoTrocarSenha(
        { atual, nova, repetir -> try { servidor.trocarMinhaSenha(sessao, atual, nova, repetir); null } catch (e: ErroServidor) { e.message } },
        nota = null, fechar = { trocandoSenha = false }, trocou = { trocandoSenha = false; aviso = "Senha alterada." },
    )

    when {
        tela == "inicio" -> InicioSuporte(
            sessao, clientes.count { !it.excluida }, pedidos.count { it.status == StatusPlugin.Pendente },
            exclusoes.size + travados.size, aviso, ocupado,
            abrir = { if (it == "senha") trocandoSenha = true else tela = it; aviso = null }, atualizar = { atualizar() }, sair = sair,
        )
        tela == "celular" -> TelaCelular(servidor, sessao, voltar)
        tela == "clientes" -> ListaClientes(clientes, voltar, novo = { tela = "nova" }) { tela = "cliente:${it.codigo}"; aviso = null }
        tela == "nova" -> NovaEmpresa(ocupado, aviso, voltar) { dados ->
            naNuvem("Empresa criada. Envie ao cliente: empresa \"${dados.nome}\", usuário \"${normalizar(dados.login)}\" e a senha inicial.") {
                servidor.criarEmpresa(
                    sessao, dados.nome, dados.unidade, dados.responsavel, dados.login, dados.senha,
                    dados.cnpj, dados.responsavel, dados.cargo, dados.telefone, dados.email, dados.permissoes,
                )
            }
        }
        tela == "plugins" -> TelaComVoltar("Plugins", voltar) {
            aviso?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
            Titulo("Pedidos aguardando")
            val pend = pedidos.filter { it.status == StatusPlugin.Pendente }
            if (pend.isEmpty()) Text("Nenhum pedido aguardando.")
            pend.forEach { p ->
                val nome = PLUGINS.firstOrNull { it.id == p.plugin }?.nome ?: p.plugin
                Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                    Text("${p.empresaNome} · $nome", fontWeight = FontWeight.SemiBold)
                    Text("Pedido por ${p.pedidoPor} em ${dataHora(p.em)}", style = MaterialTheme.typography.bodySmall)
                    Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { local("Plugin liberado.") { servidor.responderPedido(sessao, p.empresa, p.plugin, true) } }) { Text("Liberar") }
                        OutlinedButton(onClick = { local("Pedido recusado.") { servidor.responderPedido(sessao, p.empresa, p.plugin, false) } }) { Text("Recusar") }
                    }
                }
                HorizontalDivider()
            }
            Text(
                "Para ligar ou desligar um plugin sem pedido, abra o cliente em Clientes → Plugins.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 16.dp),
            )
        }
        tela == "pedidos" -> TelaComVoltar("Pedidos e bloqueios", voltar) {
            aviso?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
            Titulo("Pedidos de exclusão de conta")
            if (exclusoes.isEmpty()) Text("Nenhum pedido aguardando.")
            exclusoes.forEach { p ->
                Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                    Text("${p.nome} · ${p.empresaNome}", fontWeight = FontWeight.SemiBold)
                    Text("Contato: ${p.contato}" + if (p.motivo.isNotBlank()) " · ${p.motivo}" else "", style = MaterialTheme.typography.bodySmall)
                    Text("Confirme com a pessoa antes de concluir.", style = MaterialTheme.typography.bodySmall)
                    TextButton(enabled = !ocupado, onClick = { naNuvem("Exclusão concluída.") { servidor.concluirExclusao(sessao, p.id) } }) {
                        Text("Concluir exclusão", color = MaterialTheme.colorScheme.error)
                    }
                }
                HorizontalDivider()
            }
            Titulo("Administradores travados")
            if (travados.isEmpty()) Text("Nenhum administrador travado.")
            travados.forEach { u ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${u.nome} · ${servidor.empresa(u.empresa)?.nome ?: u.empresa}", modifier = Modifier.weight(1f))
                    TextButton(onClick = { local("${u.nome} destravado.") { servidor.destravarAdm(sessao, u.empresa, u.id) } }) { Text("Destravar") }
                }
            }
        }
        tela.startsWith("cliente:") -> {
            val e = clientes.firstOrNull { it.codigo == tela.removePrefix("cliente:") }
            if (e == null) { tela = "clientes"; return }
            FichaCliente(
                servidor, sessao, e, versao, aviso, ocupado, voltar,
                local = { ok, acao -> local(ok, acao) },
                naNuvem = { ok, acao -> naNuvem(ok, acao) },
            )
        }
    }
}

// ======================= Início do suporte =======================

@Composable
private fun InicioSuporte(
    sessao: Sessao, clientes: Int, pedidosPlugin: Int, pendencias: Int, aviso: String?, ocupado: Boolean,
    abrir: (String) -> Unit, atualizar: () -> Unit, sair: () -> Unit,
) {
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding()) {
            CabecalhoSyncronag("Suporte / ${sessao.nome}")
            FolhaBranca(topo = 16.dp) {
                aviso?.let { Text(it, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(bottom = 8.dp)) }
                TituloComLinhas("Menu")
                MenuSuporte("Clientes", Icons.Filled.Person, plural(clientes, "empresa ativa", "empresas ativas")) { abrir("clientes") }
                MenuSuporte("Nova empresa", Icons.Filled.Add, "Cadastrar cliente e o ADM responsável") { abrir("nova") }
                MenuSuporte("Plugins", IconePlugins, if (pedidosPlugin > 0) plural(pedidosPlugin, "pedido aguardando", "pedidos aguardando") else "") { abrir("plugins") }
                MenuSuporte("Pedidos e bloqueios", Icons.Filled.Lock, if (pendencias > 0) "$pendencias aguardando" else "Exclusões de conta e ADMs travados") { abrir("pedidos") }
                MenuSuporte(if (ocupado) "Atualizando…" else "Atualizar dados", Icons.Filled.Refresh, "Trazer do servidor o que os clientes fizeram") { if (!ocupado) atualizar() }
                TituloComLinhas("Minha conta")
                MenuSuporte("Trocar senha", Icons.Filled.Lock, "Senha de " + sessao.login) { abrir("senha") }
                MenuSuporte("Código no celular", Icons.Filled.Phone, "Proteção extra para entrar") { abrir("celular") }
                Spacer(Modifier.height(16.dp))
                TextButton(onClick = sair, modifier = Modifier.fillMaxWidth()) { Text("Sair da conta", color = MaterialTheme.colorScheme.error) }
                Spacer(Modifier.height(48.dp))
            }
        }
    }
}

/** Faixa de menu larga (igual às do app). */
@Composable
private fun MenuSuporte(titulo: String, icone: ImageVector, detalhe: String, abrir: () -> Unit) {
    Surface(
        onClick = abrir,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp).heightIn(min = 72.dp),
    ) {
        Row(Modifier.padding(horizontal = 18.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).background(AzulMarca.copy(alpha = 0.10f), RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                Icon(icone, contentDescription = null, tint = AzulMarca, modifier = Modifier.size(26.dp))
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(titulo, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                if (detalhe.isNotBlank()) Text(detalhe, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text("›", fontSize = 28.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// ======================= Clientes em pastas =======================

@Composable
private fun ListaClientes(clientes: List<Empresa>, voltar: () -> Unit, novo: () -> Unit, abrir: (Empresa) -> Unit) {
    var busca by rememberSaveable { mutableStateOf("") }
    val lista = filtrarClientes(clientes, busca)
    TelaComVoltar("Clientes", voltar) {
        OutlinedTextField(
            value = busca, onValueChange = { busca = it }, singleLine = true,
            label = { Text("Buscar por nome ou CNPJ") }, modifier = Modifier.fillMaxWidth(),
        )
        OutlinedButton(onClick = novo, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) { Text("+ Nova empresa") }
        if (lista.isEmpty()) Text(if (clientes.isEmpty()) "Nenhum cliente cadastrado ainda." else "Nada encontrado.", modifier = Modifier.padding(top = 12.dp))
        lista.chunked(2).forEach { linha ->
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                linha.forEach { e ->
                    val cor = when {
                        e.excluida -> Color(0xFF9AA1AE)
                        !e.ativa -> Color(0xFFF47230)
                        else -> AzulMarca
                    }
                    Column(
                        Modifier.weight(1f).clickable { abrir(e) }.padding(6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        IconePasta(cor, Modifier.size(84.dp, 70.dp))
                        Text(e.nome, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(
                            when { e.excluida -> "Excluída"; !e.ativa -> "Bloqueada"; e.cnpj.isNotBlank() -> e.cnpj; else -> "sem CNPJ" },
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (linha.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

// ======================= Ficha do cliente =======================

@Composable
private fun FichaCliente(
    servidor: Servidor, sessao: Sessao, e: Empresa, versao: Int, aviso: String?, ocupado: Boolean, voltar: () -> Unit,
    local: (String, () -> Unit) -> Unit, naNuvem: (String, () -> Unit) -> Unit,
) {
    var aba by rememberSaveable(e.codigo) { mutableStateOf("dados") }
    TelaComVoltar(e.nome, voltar) {
        Text(
            listOf(
                if (e.excluida) "Excluída" else if (!e.ativa) "Bloqueada" else "Ativa",
                e.cnpj.ifBlank { "sem CNPJ" },
            ).joinToString(" · "),
            color = if (e.excluida || !e.ativa) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        aviso?.let { Text(it, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 6.dp)) }
        Row(Modifier.padding(vertical = 10.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("dados" to "Dados", "usuarios" to "Usuários", "plugins" to "Plugins", "auditoria" to "Auditoria").forEach { (k, r) ->
                FilterChip(selected = aba == k, onClick = { aba = k }, label = { Text(r) })
            }
        }
        when (aba) {
            "dados" -> AbaDados(e, ocupado, local = { ok, a -> local(ok, a) }, servidor = servidor, sessao = sessao, voltar = voltar)
            "usuarios" -> AbaUsuarios(servidor, sessao, e, versao, ocupado, local, naNuvem)
            "plugins" -> {
                PLUGINS.filter { it.pronto }.forEach { p ->
                    val ativo = servidor.pluginAtivo(e.codigo, p.id)
                    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(p.nome, fontWeight = FontWeight.SemiBold)
                            Text(if (ativo) "Liberado" else servidor.statusPlugin(e.codigo, p.id).rotulo, style = MaterialTheme.typography.bodySmall)
                        }
                        Switch(checked = ativo, onCheckedChange = { liga ->
                            local(if (liga) "Plugin liberado." else "Plugin desligado.") { servidor.definirPluginCliente(sessao, e.codigo, p.id, liga) }
                        })
                    }
                    HorizontalDivider()
                }
            }
            "auditoria" -> AbaAuditoria(servidor, sessao, e.codigo, versao)
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun AbaDados(e: Empresa, ocupado: Boolean, local: (String, () -> Unit) -> Unit, servidor: Servidor, sessao: Sessao, voltar: () -> Unit) {
    var nome by rememberSaveable(e.codigo) { mutableStateOf(e.nome) }
    var cnpj by rememberSaveable(e.codigo) { mutableStateOf(e.cnpj) }
    var responsavel by rememberSaveable(e.codigo) { mutableStateOf(e.responsavel) }
    var cargo by rememberSaveable(e.codigo) { mutableStateOf(e.cargo) }
    var telefone by rememberSaveable(e.codigo) { mutableStateOf(e.telefone) }
    var email by rememberSaveable(e.codigo) { mutableStateOf(e.email) }
    var obs by rememberSaveable(e.codigo) { mutableStateOf(e.observacoes) }
    var notificando by remember { mutableStateOf(false) }
    var confirmarExclusao by remember { mutableStateOf(false) }

    listOf(
        Triple("Nome da empresa", nome) { v: String -> nome = v },
        Triple("CNPJ", cnpj) { v: String -> cnpj = v },
        Triple("Responsável (ADM principal)", responsavel) { v: String -> responsavel = v },
        Triple("Cargo / setor do responsável", cargo) { v: String -> cargo = v },
        Triple("Telefone / WhatsApp", telefone) { v: String -> telefone = v },
        Triple("E-mail", email) { v: String -> email = v },
        Triple("Observações (só a SYNCRONAG vê)", obs) { v: String -> obs = v },
    ).forEach { (rotulo, valor, mudar) ->
        OutlinedTextField(value = valor, onValueChange = mudar, label = { Text(rotulo) }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
    }
    Button(
        onClick = { local("Dados salvos.") { servidor.salvarCliente(sessao, e.copy(nome = nome, cnpj = cnpj, responsavel = responsavel, cargo = cargo, telefone = telefone, email = email, observacoes = obs)) } },
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp).height(50.dp),
    ) { Text("Salvar dados") }

    Titulo("Ações")
    OutlinedButton(onClick = { notificando = true }, modifier = Modifier.fillMaxWidth()) { Text("Enviar aviso ao cliente") }
    if (!e.excluida) {
        OutlinedButton(
            onClick = { local(if (e.ativa) "Empresa bloqueada." else "Empresa liberada.") { servidor.bloquearCliente(sessao, e.codigo, e.ativa) } },
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        ) { Text(if (e.ativa) "Bloquear acesso da empresa" else "Liberar acesso da empresa") }
        TextButton(onClick = { confirmarExclusao = true }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
            Text("Excluir cliente (encerrar contrato)", color = MaterialTheme.colorScheme.error)
        }
    }

    if (notificando) {
        var titulo by remember { mutableStateOf("") }
        var texto by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { notificando = false },
            title = { Text("Aviso para ${e.nome}") },
            text = {
                Column {
                    Text("Aparece nos avisos (e notificação) do administrador da empresa.", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(titulo, { titulo = it }, label = { Text("Título") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                    OutlinedTextField(texto, { texto = it }, label = { Text("Mensagem") }, minLines = 3, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                }
            },
            confirmButton = { TextButton(onClick = { local("Aviso enviado.") { servidor.notificarCliente(sessao, e.codigo, titulo, texto) }; notificando = false }) { Text("Enviar") } },
            dismissButton = { TextButton(onClick = { notificando = false }) { Text("Cancelar") } },
        )
    }
    if (confirmarExclusao) {
        AlertDialog(
            onDismissRequest = { confirmarExclusao = false },
            title = { Text("Excluir ${e.nome}?") },
            text = { Text("Ninguém da empresa consegue mais entrar. Os dados (OS, auditoria) continuam guardados e não são apagados.") },
            confirmButton = {
                TextButton(onClick = { local("Cliente excluído.") { servidor.excluirCliente(sessao, e.codigo) }; confirmarExclusao = false }) {
                    Text("Excluir", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmarExclusao = false }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun AbaUsuarios(
    servidor: Servidor, sessao: Sessao, e: Empresa, versao: Int, ocupado: Boolean,
    local: (String, () -> Unit) -> Unit, naNuvem: (String, () -> Unit) -> Unit,
) {
    val pessoas = remember(versao, e.codigo) { servidor.usuarios(e.codigo).filter { !it.excluido } }
    val unidades = remember(versao, e.codigo) { servidor.unidades(e.codigo) }
    var permissoesDe by remember { mutableStateOf<Usuario?>(null) }
    var senhaDe by remember { mutableStateOf<Usuario?>(null) }
    var criando by remember { mutableStateOf(false) }

    pessoas.sortedBy { it.papel != Papel.ADM }.forEach { u ->
        Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
            Text(u.nome, fontWeight = FontWeight.SemiBold)
            Text(
                "${u.papel.rotulo} · usuário ${u.login}" + (if (u.unidadeId.isNotBlank()) " · ${unidades.firstOrNull { it.id == u.unidadeId }?.nome ?: ""}" else "") +
                    (if (!u.ativo) " · BLOQUEADO" else "") + (if (u.travado) " · TRAVADO" else ""),
                style = MaterialTheme.typography.bodySmall,
                color = if (!u.ativo || u.travado) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (u.papel == Papel.ADM) {
                Text(
                    "Pode: " + Permissao.entries.filter { it.chave in u.permissoes }.joinToString { it.rotulo.substringBefore(" (") }.ifEmpty { "nada liberado" },
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                if (u.papel == Papel.ADM) TextButton(onClick = { permissoesDe = u }) { Text("Permissões") }
                TextButton(onClick = { senhaDe = u }) { Text("Nova senha") }
                TextButton(onClick = { local(if (u.ativo) "${u.nome} bloqueado." else "${u.nome} liberado.") { servidor.bloquearUsuario(sessao, e.codigo, u.id, u.ativo) } }) {
                    Text(if (u.ativo) "Bloquear" else "Liberar", color = if (u.ativo) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                }
            }
        }
        HorizontalDivider()
    }
    Button(onClick = { criando = true }, enabled = !ocupado, modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) { Text("+ Adicionar usuário") }

    permissoesDe?.let { u ->
        var marcadas by remember(u.id) { mutableStateOf(u.permissoes) }
        AlertDialog(
            onDismissRequest = { permissoesDe = null },
            title = { Text("O que ${u.nome.substringBefore(' ')} pode fazer") },
            text = { CaixasPermissao(marcadas) { marcadas = it } },
            confirmButton = { TextButton(onClick = { local("Permissões salvas.") { servidor.definirPermissoes(sessao, e.codigo, u.id, marcadas) }; permissoesDe = null }) { Text("Salvar") } },
            dismissButton = { TextButton(onClick = { permissoesDe = null }) { Text("Cancelar") } },
        )
    }
    senhaDe?.let { u ->
        var senha by remember(u.id) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { senhaDe = null },
            title = { Text("Nova senha de ${u.nome}") },
            text = {
                Column {
                    Text("Também destrava o acesso. Passe a senha nova à pessoa.", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(senha, { senha = it }, label = { Text("Senha nova (mín. 8)") }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                }
            },
            confirmButton = { TextButton(onClick = { naNuvem("Senha de ${u.nome} trocada.") { servidor.novaSenhaUsuario(sessao, e.codigo, u.id, senha) }; senhaDe = null }) { Text("Salvar") } },
            dismissButton = { TextButton(onClick = { senhaDe = null }) { Text("Cancelar") } },
        )
    }
    if (criando) {
        var papel by remember { mutableStateOf(Papel.TECNICO) }
        var nome by remember { mutableStateOf("") }
        var login by remember { mutableStateOf("") }
        var senha by remember { mutableStateOf("") }
        var unidadeId by remember { mutableStateOf(unidades.firstOrNull()?.id ?: "") }
        var marcadas by remember { mutableStateOf(Permissao.todas) }
        AlertDialog(
            onDismissRequest = { criando = false },
            title = { Text("Novo usuário em ${e.nome}") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(papel == Papel.TECNICO, { papel = Papel.TECNICO }, { Text("Técnico") })
                        FilterChip(papel == Papel.ADM, { papel = Papel.ADM }, { Text("Administrador") })
                    }
                    OutlinedTextField(nome, { nome = it }, label = { Text("Nome completo") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
                    OutlinedTextField(login, { login = it }, label = { Text("Usuário (login)") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
                    OutlinedTextField(senha, { senha = it }, label = { Text("Senha inicial (mín. 8)") }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
                    if (papel == Papel.TECNICO) EscolherUnidade(unidades, unidadeId, { unidadeId = it })
                    else {
                        Text("Permissões", fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 10.dp))
                        CaixasPermissao(marcadas) { marcadas = it }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    naNuvem("${nome.trim()} cadastrado. Usuário: ${normalizar(login)}") {
                        servidor.criarUsuarioCliente(sessao, e.codigo, papel, nome, login, senha, unidadeId, marcadas)
                    }
                    criando = false
                }) { Text("Cadastrar") }
            },
            dismissButton = { TextButton(onClick = { criando = false }) { Text("Cancelar") } },
        )
    }
}

/** As caixinhas do que o ADM pode fazer. */
@Composable
private fun CaixasPermissao(marcadas: Set<String>, mudar: (Set<String>) -> Unit) {
    Column {
        Permissao.entries.forEach { p ->
            Row(
                Modifier.fillMaxWidth().clickable { mudar(if (p.chave in marcadas) marcadas - p.chave else marcadas + p.chave) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(checked = p.chave in marcadas, onCheckedChange = { mudar(if (it) marcadas + p.chave else marcadas - p.chave) })
                Text(p.rotulo, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun AbaAuditoria(servidor: Servidor, sessao: Sessao, codigo: String, versao: Int) {
    val todos = remember(versao, codigo) { servidor.auditoriaDe(sessao, codigo) }
    var busca by rememberSaveable(codigo) { mutableStateOf("") }
    val lista = filtrarAuditoria(todos, busca)
    val dh = remember { SimpleDateFormat("dd/MM/yyyy HH:mm", Locale("pt", "BR")) }
    Text(
        "Registro de tudo o que foi feito na empresa, inclusive por nós. Ninguém altera nem apaga.",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    OutlinedTextField(busca, { busca = it }, label = { Text("Buscar (pessoa, ação, nº da OS)") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp))
    Text(plural(lista.size, "registro", "registros"), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    lista.take(300).forEach { r ->
        Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
            Text("${dh.format(r.em)} · ${r.porNome}" + if (r.papel.isNotBlank()) " (${r.papel})" else "", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            Text((if (r.os > 0) "OS nº %04d · ".format(r.os) else "") + r.acao, style = MaterialTheme.typography.bodyMedium)
        }
        HorizontalDivider()
    }
}

// ======================= Nova empresa =======================

private class DadosEmpresa(
    val nome: String, val cnpj: String, val responsavel: String, val cargo: String, val telefone: String,
    val email: String, val unidade: String, val login: String, val senha: String, val permissoes: Set<String>,
)

@Composable
private fun NovaEmpresa(ocupado: Boolean, aviso: String?, voltar: () -> Unit, criar: (DadosEmpresa) -> Unit) {
    var nome by rememberSaveable { mutableStateOf("") }
    var cnpj by rememberSaveable { mutableStateOf("") }
    var responsavel by rememberSaveable { mutableStateOf("") }
    var cargo by rememberSaveable { mutableStateOf("") }
    var telefone by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var unidade by rememberSaveable { mutableStateOf("") }
    var login by rememberSaveable { mutableStateOf("") }
    var senha by rememberSaveable { mutableStateOf("") }
    var marcadas by remember { mutableStateOf(Permissao.todas) }
    TelaComVoltar("Nova empresa", voltar) {
        Text("Cadastra o cliente, a primeira unidade e o login do ADM responsável.", style = MaterialTheme.typography.bodySmall)
        aviso?.let { Text(it, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp)) }
        Titulo("Empresa")
        listOf(
            Triple("Nome da empresa", nome) { v: String -> nome = v },
            Triple("CNPJ", cnpj) { v: String -> cnpj = v },
            Triple("Telefone / WhatsApp", telefone) { v: String -> telefone = v },
            Triple("E-mail", email) { v: String -> email = v },
            Triple("Primeira unidade (ex.: cidade)", unidade) { v: String -> unidade = v },
        ).forEach { (r, v, m) -> OutlinedTextField(v, m, label = { Text(r) }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) }
        if (cnpj.filter { it.isDigit() }.length == 14) {
            Text(
                if (cnpjValido(cnpj)) "CNPJ válido: ${formatarCnpj(cnpj)}" else "CNPJ inválido",
                color = if (cnpjValido(cnpj)) Color(0xFF1B7F3B) else MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Titulo("ADM responsável")
        listOf(
            Triple("Nome completo", responsavel) { v: String -> responsavel = v },
            Triple("Cargo / setor", cargo) { v: String -> cargo = v },
            Triple("Usuário (login)", login) { v: String -> login = v },
        ).forEach { (r, v, m) -> OutlinedTextField(v, m, label = { Text(r) }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) }
        OutlinedTextField(senha, { senha = it }, label = { Text("Senha inicial (mín. 8)") }, singleLine = true,
            visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
        Titulo("O que o ADM pode fazer")
        CaixasPermissao(marcadas) { marcadas = it }
        Button(
            enabled = !ocupado,
            onClick = { criar(DadosEmpresa(nome, cnpj, responsavel, cargo, telefone, email, unidade, login, senha, marcadas)) },
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp).height(52.dp),
        ) { Text(if (ocupado) "Criando…" else "Criar empresa") }
        Spacer(Modifier.height(24.dp))
    }
}
