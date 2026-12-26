package com.syncronag.app

import org.json.JSONObject

/*
 * Código no celular (aplicativo autenticador), só para o suporte SYNCRONAG: além da senha, a entrada
 * pede um código que muda a cada 30 segundos. Quem confere é o servidor. Tudo aqui faz rede:
 * chamar FORA da thread da tela.
 */

/** Celular que gera código para a conta. */
data class Celular(val id: String, val nome: String, val desde: String)

/** Cadastro em andamento: o autenticador lê a [uri] ou recebe o [segredo] digitado. */
data class NovoCelular(val id: String, val uri: String, val segredo: String)

private fun Servidor.celular(s: Sessao, acao: String, corpo: JSONObject = JSONObject()): JSONObject {
    exigeSuporte(s)
    return (remoto ?: throw ErroServidor("Disponível só com o servidor.")).funcao(acao, corpo)
}

private fun JSONObject.codigos(): List<String>? =
    optJSONArray("codigos")?.let { l -> (0 until l.length()).map { l.getString(it) } }

fun Servidor.celulares(s: Sessao): List<Celular> {
    val l = celular(s, "celular_lista").getJSONArray("celulares")
    return (0 until l.length()).map { l.getJSONObject(it) }.map { Celular(it.getString("id"), it.getString("nome"), it.optString("desde")) }
}

fun Servidor.iniciarCelular(s: Sessao, nome: String): NovoCelular {
    if (nome.isBlank()) throw ErroServidor("Dê um nome para o celular.")
    val r = celular(s, "celular_iniciar", JSONObject().put("nome", nome.trim()))
    return NovoCelular(r.getString("id"), r.getString("uri"), r.getString("segredo"))
}

/** Confirma o primeiro código. Devolve os códigos reserva no primeiro celular; null nos seguintes. */
fun Servidor.confirmarCelular(s: Sessao, id: String, codigo: String): List<String>? {
    val r = celular(s, "celular_confirmar", JSONObject().put("id", id).put("codigo", codigo))
    // As outras sessões caem; esta continua, já com o código conferido
    remoto?.trocarSessao(r.getJSONObject("sessao"))
    return r.codigos()
}

fun Servidor.novosCodigosReserva(s: Sessao): List<String> = celular(s, "celular_codigos").codigos() ?: emptyList()

fun Servidor.removerCelular(s: Sessao, id: String) { celular(s, "celular_remover", JSONObject().put("id", id)) }
