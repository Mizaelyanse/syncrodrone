package com.syncronag.app

import org.json.JSONArray

/* Ordens de serviço: registro, edição (com aprovação e versões), andamento, transferência, finalização e entrega. */

// Não existe excluir OS nem técnico: por auditoria, só o suporte SYNCRONAG apaga.

/** O drone foi levado para outra unidade: fica no histórico. */
fun Servidor.transferirUnidade(s: Sessao, numero: Int, unidadeId: String, obs: String) {
    val destino = unidade(s.empresa, unidadeId) ?: throw ErroServidor("Escolha a unidade de destino.")
    if (obs.isBlank()) throw ErroServidor("Informe o motivo da transferência.")
    var origem = ""
    atualizar(s, numero) {
        if (!it.status.aberta) throw ErroServidor("Essa OS já foi entregue.")
        if (it.unidadeId == unidadeId) throw ErroServidor("A OS já está nessa unidade.")
        origem = it.unidadeNome
        it.copy(
            unidadeId = destino.id, unidadeNome = destino.nome,
            historico = it.historico + EventoStatus(
                it.status, "Transferida de ${it.unidadeNome} para ${destino.nome}: ${obs.trim()}", s.nome, agora(),
            ),
        )
    }
    avisar(s, numero, "OS nº %04d mudou de unidade".format(numero), "De $origem para ${destino.nome}. ${obs.trim()} (${s.nome})", CategoriaAviso.TRANSFERENCIA)
    auditar(s, "Transferiu a OS de $origem para ${destino.nome}: ${obs.trim()}", numero)
}

fun Servidor.ordens(s: Sessao): List<OrdemServico> {
    val bruto = dados.texto(K_ORDENS + s.empresa) ?: "[]"
    // As telas pedem a lista várias vezes: só decodifica de novo quando o texto guardado mudar
    synchronized(CacheOrdens) {
        if (CacheOrdens.dono === this && CacheOrdens.bruto === bruto) return CacheOrdens.lista
    }
    val arr = JSONArray(bruto)
    val lista = (0 until arr.length()).map { osDe(arr.getJSONObject(it)) }.sortedByDescending { it.numero }
    synchronized(CacheOrdens) { CacheOrdens.dono = this; CacheOrdens.bruto = bruto; CacheOrdens.lista = lista }
    return lista
}

private object CacheOrdens {
    var dono: Servidor? = null
    var bruto: String? = null
    var lista: List<OrdemServico> = emptyList()
}

/** Salva a OS com o próximo número da empresa e devolve esse número. */
fun Servidor.salvarOrdem(s: Sessao, os: OrdemServico): Int {
    val unidade = unidade(s.empresa, os.unidadeId) ?: throw ErroServidor("Escolha a unidade.")
    conferirPecas(s, unidade.id, os.pecas)
    // Com servidor, o número vem de lá (nunca repete entre celulares)
    val numero = remoto?.proximaOs() ?: (dados.inteiro(K_ULTIMO + s.empresa, 0) + 1)
    val todas = ordens(s)
    val alertas = Inteligencia.analisar(os.serie, os.aeronave, os.categoria, os.pecas, todas, regras = regras(s.empresa))
    val comFinanceiro = financeiroAtivo(s.empresa)
    val nova = os.copy(
        numero = numero, registradaPorNome = s.nome,
        status = if (comFinanceiro) StatusOs.AguardandoAutorizacao else StatusOs.Recebido,
        autorizada = !comFinanceiro,
        orcamento = if (comFinanceiro) Orcamento() else null,
        unidadeNome = unidade.nome,
        retorno = alertas.any { it.titulo == "Retorno" },
        alertas = alertas.map { it.resumo() },
        historico = listOf(EventoStatus(StatusOs.Recebido, "Equipamento recebido na unidade ${unidade.nome}", s.nome, os.assinadaEm)) +
            if (comFinanceiro) listOf(EventoStatus(StatusOs.AguardandoAutorizacao, "Na fila: aguardando o cliente aprovar o orçamento", s.nome, os.assinadaEm)) else emptyList(),
    )
    gravarOrdens(s, todas + nova)
    dados.gravar(K_ULTIMO + s.empresa to numero)
    movimentarPecasOs(s, numero, unidade.id, sai = os.pecas, volta = emptyList())
    avisar(s, numero, "Nova OS nº %04d".format(numero), "${os.cliente} — ${os.aeronave} (${unidade.nome}). Registrada por ${s.nome}.", CategoriaAviso.NOVA_OS)
    // Alertas de reincidência vão para o ADM mesmo quando ele registrou
    alertas.filter { it.avisarAdm }.forEach {
        novoAviso(s.empresa, numero, "${it.titulo} · OS nº %04d".format(numero), "${os.cliente} — ${os.aeronave} série ${os.serie}: ${it.texto}", CategoriaAviso.RETORNO)
    }
    auditar(s, "Registrou a OS (${os.cliente} — ${os.aeronave}, ${unidade.nome})", numero)
    cadastrarDaOs(s, nova) // plugin Clientes e frota: cliente/equipamento novos entram no cadastro
    return numero
}

/**
 * Edição já assinada pelo mecânico. ADM: vale na hora.
 * Técnico: fica pendente até o administrador confirmar. Devolve true se ficou pendente.
 */
fun Servidor.editarOrdem(s: Sessao, numero: Int, editada: OrdemServico): Boolean {
    val agora = System.currentTimeMillis()
    val lista = ordens(s)
    val atual = lista.firstOrNull { it.numero == numero } ?: throw ErroServidor("OS não encontrada.")
    if (!atual.status.aberta) throw ErroServidor("OS entregue fica só como registro: não pode mais ser alterada.")
    conferirPecas(s, atual.unidadeId, editada.pecas, devolvidas = atual.pecas)
    val nova = if (s.adm) {
        atual.comEntradaDe(editada).copy(
            versoes = atual.versoes + atual.retrato(),
            editadaPorNome = s.nome, editadaEm = agora, confirmadaPorNome = "",
            proposta = null, propostaPorNome = "", propostaEm = 0,
        )
    } else {
        atual.copy(
            proposta = atual.comEntradaDe(editada).copy(proposta = null),
            propostaPorNome = s.nome,
            propostaEm = agora,
        )
    }
    gravarOrdens(s, lista.map { if (it.numero == numero) nova else it })
    if (s.adm) movimentarPecasOs(s, numero, atual.unidadeId, sai = editada.pecas, volta = atual.pecas)
    avisar(s, numero, "Edição aguardando confirmação", "OS nº ${"%04d".format(numero)} (${atual.cliente}) editada por ${s.nome}.", CategoriaAviso.DECISAO)
    auditar(s, if (s.adm) "Editou os dados de entrada da OS" else "Editou a OS (aguardando confirmação do ADM)", numero)
    return !s.adm
}

/** ADM aprova a edição pendente do técnico. */
fun Servidor.confirmarEdicao(s: Sessao, numero: Int) {
    exigeAdm(s)
    val lista = ordens(s)
    val atual = lista.firstOrNull { it.numero == numero } ?: return
    val p = atual.proposta ?: return
    conferirPecas(s, atual.unidadeId, p.pecas, devolvidas = atual.pecas)
    val aplicada = atual.comEntradaDe(p).copy(
        versoes = atual.versoes + atual.retrato(),
        editadaPorNome = atual.propostaPorNome, editadaEm = atual.propostaEm,
        confirmadaPorNome = s.nome, proposta = null, propostaPorNome = "", propostaEm = 0,
    )
    gravarOrdens(s, lista.map { if (it.numero == numero) aplicada else it })
    movimentarPecasOs(s, numero, atual.unidadeId, sai = p.pecas, volta = atual.pecas)
    auditar(s, "Confirmou a edição de ${atual.propostaPorNome}", numero)
}

/** ADM descarta a edição pendente: a OS continua como estava. */
fun Servidor.recusarEdicao(s: Sessao, numero: Int) {
    exigeAdm(s)
    val lista = ordens(s)
    gravarOrdens(
        s,
        lista.map { if (it.numero == numero) it.copy(proposta = null, propostaPorNome = "", propostaEm = 0) else it },
    )
    auditar(s, "Recusou a edição pendente", numero)
}

/** Técnico ou ADM muda o andamento (com observação do que falta). */
fun Servidor.mudarStatus(s: Sessao, numero: Int, status: StatusOs, obs: String) {
    atualizar(s, numero) {
        if (!it.status.aberta) throw ErroServidor("Essa OS já foi entregue.")
        if (obs.isBlank()) throw ErroServidor("Informe a observação do andamento.")
        // Voltar etapa (sair de Pronto, ou voltar a Recebido) só o administrador
        if (!s.adm && (it.status == StatusOs.Pronto || (status == StatusOs.Recebido && it.status != StatusOs.Recebido)))
            throw ErroServidor("Só o administrador pode voltar a etapa da OS.")
        if (!it.autorizada && status !in StatusOs.antesDaAutorizacao)
            throw ErroServidor("A OS aguarda a aprovação do orçamento. Até lá só triagem/diagnóstico.")
        it.copy(status = status, historico = it.historico + EventoStatus(status, obs.trim(), s.nome, agora()))
    }
    val os = ordens(s).first { it.numero == numero }
    avisar(
        s, numero, "OS nº %04d: ${status.rotulo}".format(numero),
        "${os.cliente} — ${os.aeronave}" + (if (obs.isNotBlank()) ". ${obs.trim()}" else "") + " (${s.nome})",
        CategoriaAviso.ANDAMENTO,
    )
    auditar(s, "Mudou o status para ${status.rotulo}: ${obs.trim()}", numero)
}

/** Fecha o serviço (já assinado pelo mecânico): a OS fica Pronta para entrega. */
fun Servidor.finalizar(s: Sessao, numero: Int, f: Finalizacao) {
    val antes = ordens(s).firstOrNull { it.numero == numero } ?: throw ErroServidor("OS não encontrada.")
    if (!antes.autorizada) throw ErroServidor("A OS ainda aguarda a aprovação do orçamento pelo cliente.")
    conferirPecas(s, antes.unidadeId, f.pecasExtras)
    atualizar(s, numero) {
        if (it.status == StatusOs.Entregue) throw ErroServidor("Essa OS já foi entregue.")
        it.copy(
            status = StatusOs.Pronto,
            finalizacao = f,
            cobranca = if (financeiroAtivo(s.empresa)) montarCobranca(s, it, f) else it.cobranca,
            historico = it.historico + EventoStatus(StatusOs.Pronto, "Serviço finalizado", s.nome, agora()),
        )
    }
    movimentarPecasOs(s, numero, antes.unidadeId, sai = f.pecasExtras, volta = emptyList())
    val os = ordens(s).first { it.numero == numero }
    avisar(
        s, numero, "OS nº %04d pronta para entrega".format(numero),
        "${os.cliente} — ${os.aeronave}. Finalizada por ${f.tecnicoNome} (${formatarHoras(f.minutosMaoDeObra)}).",
        CategoriaAviso.PRONTA,
    )
    auditar(s, "Finalizou o serviço (assinado por ${f.tecnicoNome}, ${formatarHoras(f.minutosMaoDeObra)})", numero)
}

/**
 * Retirada da aeronave: quem retira informa nome, CPF e assina na tela.
 * Se não for o proprietário ([terceiro]), também o nome do proprietário (o CPF é só de quem retira).
 */
fun Servidor.entregar(
    s: Sessao,
    numero: Int,
    retiradoPor: String,
    assinatura: String,
    cpf: String,
    terceiro: Boolean = false,
    proprietarioNome: String = "",
) {
    if (retiradoPor.trim().split(Regex("\\s+")).size < 2) throw ErroServidor("Informe o nome completo de quem está retirando.")
    if (!cpfValido(cpf)) throw ErroServidor("CPF de quem está retirando inválido.")
    if (terceiro) {
        if (proprietarioNome.trim().split(Regex("\\s+")).size < 2) throw ErroServidor("Informe o nome completo do proprietário.")
    }
    if (assinatura.isBlank()) throw ErroServidor("Falta a assinatura de quem está retirando.")
    val nome = retiradoPor.trim()
    atualizar(s, numero) {
        if (it.status != StatusOs.Pronto) throw ErroServidor("Finalize o serviço antes de entregar.")
        it.copy(
            status = StatusOs.Entregue,
            entrega = Entrega(
                nome, assinatura, agora(), s.nome, it.unidadeNome, soNumerosCpf(cpf), terceiro,
                if (terceiro) proprietarioNome.trim() else nome,
                if (terceiro) "" else soNumerosCpf(cpf), // de terceiro, só o CPF de quem retira
            ),
            historico = it.historico + EventoStatus(
                StatusOs.Entregue,
                "Retirado por $nome" + if (terceiro) " (autorizado pelo proprietário ${proprietarioNome.trim()})" else " (proprietário)",
                s.nome, agora(),
            ),
        )
    }
    avisar(s, numero, "OS nº %04d entregue".format(numero), "Retirado por $nome. Entrega registrada por ${s.nome}.", CategoriaAviso.PRONTA)
    auditar(s, "Entregou o equipamento: retirada por $nome" + if (terceiro) " em nome do proprietário ${proprietarioNome.trim()}" else " (proprietário)", numero)
}

internal fun Servidor.atualizar(s: Sessao, numero: Int, mudar: (OrdemServico) -> OrdemServico) {
    val lista = ordens(s)
    val atual = lista.firstOrNull { it.numero == numero } ?: throw ErroServidor("OS não encontrada.")
    val nova = mudar(atual)
    gravarOrdens(s, lista.map { if (it.numero == numero) nova else it })
}

internal fun Servidor.gravarOrdens(s: Sessao, lista: List<OrdemServico>) {
    val arr = JSONArray()
    lista.sortedBy { it.numero }.forEach { arr.put(jsonDe(it)) }
    dados.gravar(K_ORDENS + s.empresa to arr.toString())
}

// ---------- Ajudas para o preenchimento ----------

/** Última OS da aeronave (pelo nº de série), para preencher modelo, cliente e telefone. */
fun Servidor.ultimaDaSerie(s: Sessao, serie: String): OrdemServico? {
    val n = normalizar(serie)
    if (n.length < 3) return null
    return ordens(s).filter { normalizar(it.serie) == n }.maxByOrNull { it.data }
}

/** Nomes de peças já usados na empresa (mais usados primeiro), para padronizar os nomes. */
fun Servidor.pecasUsadas(s: Sessao): List<String> =
    ordens(s).flatMap { it.pecas + (it.finalizacao?.pecasExtras ?: emptyList()) }
        .groupBy { normalizar(it.nome) }
        .entries.sortedByDescending { it.value.size }
        .map { e -> e.value.groupingBy { it.nome.trim() }.eachCount().maxBy { it.value }.key }

// ---------- Voltar etapa: o técnico pede, o ADM autoriza ----------

/** Para onde a OS volta: de Pronto para Em manutenção; de "em trabalho" para Recebido. */
fun destinoVolta(atual: StatusOs) = if (atual == StatusOs.Pronto) StatusOs.EmManutencao else StatusOs.Recebido

/** Técnico pede para voltar a etapa (com justificativa). A OS fica onde está até o ADM decidir. */
fun Servidor.pedirVoltaEtapa(s: Sessao, numero: Int, motivo: String) {
    if (motivo.isBlank()) throw ErroServidor("Justifique por que a OS precisa voltar de etapa.")
    var destino = StatusOs.Recebido
    atualizar(s, numero) {
        if (!it.status.aberta) throw ErroServidor("Essa OS já foi entregue.")
        if (it.pedidoVolta != null) throw ErroServidor("Já existe um pedido aguardando o administrador.")
        destino = destinoVolta(it.status)
        it.copy(pedidoVolta = PedidoVolta(destino, motivo.trim(), s.nome, agora()))
    }
    novoAviso(s.empresa, numero, "Pedido para voltar etapa · OS nº %04d".format(numero),
        "${s.nome} pediu para voltar para \"${destino.rotulo}\": ${motivo.trim()}", CategoriaAviso.DECISAO)
    auditar(s, "Pediu para voltar a OS para ${destino.rotulo}: ${motivo.trim()}", numero)
}

/** ADM autoriza: a OS volta de etapa, com a justificativa no andamento. */
fun Servidor.autorizarVoltaEtapa(s: Sessao, numero: Int) {
    exigeAdm(s)
    val os = ordens(s).firstOrNull { it.numero == numero } ?: throw ErroServidor("OS não encontrada.")
    val p = os.pedidoVolta ?: throw ErroServidor("Não há pedido para esta OS.")
    atualizar(s, numero) {
        it.copy(
            status = p.destino, pedidoVolta = null,
            historico = it.historico + EventoStatus(p.destino, "Voltou etapa (pedido de ${p.porNome}, autorizado por ${s.nome}): ${p.motivo}", s.nome, agora()),
        )
    }
    auditar(s, "Autorizou a OS voltar para ${p.destino.rotulo} (pedido de ${p.porNome})", numero)
}

/** ADM recusa: a OS continua onde está. */
fun Servidor.recusarVoltaEtapa(s: Sessao, numero: Int) {
    exigeAdm(s)
    val os = ordens(s).firstOrNull { it.numero == numero } ?: throw ErroServidor("OS não encontrada.")
    val p = os.pedidoVolta ?: throw ErroServidor("Não há pedido para esta OS.")
    atualizar(s, numero) { it.copy(pedidoVolta = null) }
    auditar(s, "Recusou o pedido de ${p.porNome} para voltar a OS para ${p.destino.rotulo}", numero)
}
