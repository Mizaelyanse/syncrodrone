package com.syncronag.app

/** Plugins: recursos extras que a SYNCRONAG libera só para quem pedir. */
enum class StatusPlugin(val rotulo: String) {
    Disponivel("Disponível"),
    Pendente("Aguardando aprovação da SYNCRONAG"),
    Ativo("Ativo"),
    Recusado("Não liberado"),
}

data class Plugin(val id: String, val nome: String, val descricao: String, val pronto: Boolean)

val PLUGINS = listOf(
    Plugin("estoque", "Estoque e Financeiro", "Peças por unidade com baixa automática pela OS, orçamento, cobrança e pagamentos.", pronto = true),
    Plugin("acompanhamento", "Acompanhamento do cliente", "Link da OS por WhatsApp: o cliente acompanha as etapas sem senha.", pronto = true),
    Plugin("clientes", "Clientes e frota", "Cadastro de clientes e equipamentos; a OS se preenche a partir dele.", pronto = true),
    Plugin("fotos", "Fotos na OS", "Fotos do equipamento na entrada, guardadas na nuvem e no PDF.", pronto = true),
)

const val PLUGIN_CLIENTES = "clientes"
const val PLUGIN_FOTOS = "fotos"

/** Equipamento da frota de um cliente. */
data class EquipamentoCliente(val id: String, val modelo: String, val serie: String, val ano: String = "", val obs: String = "")

/** Cliente cadastrado (plugin Clientes e frota). Nada é apagado: "ativo" = false esconde. */
data class Cliente(
    val id: String,
    val nome: String,
    val documento: String = "", // CPF ou CNPJ
    val telefone: String = "",
    val email: String = "",
    val endereco: String = "",
    val obs: String = "",
    val ativo: Boolean = true,
    val criadoEm: Long = 0,
    val frota: List<EquipamentoCliente> = emptyList(),
)

const val PLUGIN_ACOMPANHAMENTO = "acompanhamento"

/** Pedido de uma empresa para liberar um plugin (o suporte SYNCRONAG aprova). */
data class PedidoPlugin(
    val empresa: String,
    val empresaNome: String,
    val plugin: String,
    val status: StatusPlugin,
    val pedidoPor: String,
    val em: Long,
    val respondidoPor: String,
    val respondidoEm: Long,
)

/** Peça no estoque de uma unidade. */
data class ItemEstoque(
    val id: String,
    val unidadeId: String,
    val nome: String,
    val quantidade: Int,
    val minimo: Int,
    val custo: Double = 0.0, // só o ADM vê
    val preco: Double = 0.0, // preço de venda; só o ADM vê
)

/** Toda mudança de estoque fica registrada (nada é apagado). */
data class Movimento(
    val id: String,
    val itemId: String,
    val itemNome: String,
    val unidadeId: String,
    val tipo: String, // Entrada, Saída, Devolução, Ajuste
    val quantidade: Int, // + entra, - sai
    val saldo: Int,
    val obs: String,
    val porNome: String,
    val em: Long,
    val numeroOs: Int = 0,
)

// ======================= Financeiro (vem junto com o Estoque) =======================

/** Plugin que liga Estoque e Financeiro juntos. */
const val PLUGIN_ESTOQUE_FINANCEIRO = "estoque"

private val moedaBr = java.text.NumberFormat.getCurrencyInstance(java.util.Locale("pt", "BR"))
fun reais(v: Double): String = moedaBr.format(v)

/** "1.234,50" ou "1234.5" -> 1234.5 */
fun lerReais(t: String): Double? {
    val limpo = t.trim().replace("R$", "").replace(" ", "")
    if (limpo.isEmpty()) return null
    val normal = if (limpo.contains(",")) limpo.replace(".", "").replace(",", ".") else limpo
    return normal.toDoubleOrNull()
}

enum class FormaPagamento(val rotulo: String) {
    Pix("Pix"), Dinheiro("Dinheiro"), CartaoDebito("Cartão de débito"), CartaoCredito("Cartão de crédito"),
    Boleto("Boleto"), Transferencia("Transferência"),
}

/** Linha de valor (peça) congelada no momento do orçamento ou do fechamento. */
data class ItemValor(val nome: String, val quantidade: Int, val preco: Double, val custo: Double) {
    val total get() = preco * quantidade
}

/** Orçamento da OS: vai se montando com as peças; o ADM estima as horas e envia ao cliente. */
data class Orcamento(
    val minutosEstimados: Int = 0,
    val desconto: Double = 0.0,
    val enviadoEm: Long = 0,
    // Aprovação (congela os valores)
    val aprovadoPor: String = "",
    val aprovadoVia: String = "",
    val aprovadoEm: Long = 0,
    val registradoPor: String = "",
    val itensAprovados: List<ItemValor> = emptyList(),
    val valorHoraAprovado: Double = 0.0,
    // Recusa
    val recusadoMotivo: String = "",
    val recusadoEm: Long = 0,
) {
    val aprovado get() = aprovadoEm > 0
    val recusado get() = recusadoEm > 0 && !aprovado
    val totalAprovado get() = itensAprovados.sumOf { it.total } + valorHoraAprovado * minutosEstimados / 60.0 - desconto
}

data class Pagamento(val valor: Double, val forma: FormaPagamento, val em: Long, val porNome: String, val obs: String)

/** Valores reais do serviço, congelados ao finalizar; pagamentos vão sendo lançados pelo ADM. */
data class Cobranca(
    val itens: List<ItemValor>,
    val valorHora: Double,
    val minutos: Int,
    val desconto: Double,
    val pagamentos: List<Pagamento> = emptyList(),
) {
    val pecas get() = itens.sumOf { it.total }
    val custoPecas get() = itens.sumOf { it.custo * it.quantidade }
    val maoDeObra get() = valorHora * minutos / 60.0
    val total get() = (pecas + maoDeObra - desconto).coerceAtLeast(0.0)
    val pago get() = pagamentos.sumOf { it.valor }
    val saldo get() = (total - pago).coerceAtLeast(0.0)
    val situacao get() = when {
        total <= 0.0 || saldo <= 0.005 -> "Pago"
        pago > 0 -> "Parcial"
        else -> "Pendente"
    }
}
