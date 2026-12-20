package com.syncronag.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Conversa com o servidor (Supabase). Tudo aqui faz rede: chamar FORA da thread da tela.
 * A interface existe para os testes automáticos usarem um servidor de mentira.
 */
interface Remoto {
    /** Entra com empresa/usuário/senha (função do servidor, com limite de tentativas). Devolve o perfil e a empresa. */
    fun entrar(empresa: String, login: String, senha: String): JSONObject
    fun sair()
    val logado: Boolean

    /** Ações da função do servidor "admin-usuarios" (criar empresa, técnico, conferir senha...). */
    fun funcao(acao: String, corpo: JSONObject = JSONObject()): JSONObject

    /** Linhas de uma tabela (as regras do banco já filtram pela empresa de quem está logado). */
    fun ler(tabela: String, filtro: String = ""): JSONArray
    /** Insere (ou atualiza, se [conflito] já existir) as linhas. */
    fun gravar(tabela: String, linhas: JSONArray, conflito: String? = null)
    fun atualizar(tabela: String, filtro: String, valores: JSONObject)
    fun proximaOs(): Int
}

/** Sem internet ou servidor fora do ar (diferente de "o servidor recusou"). */
class SemConexao(msg: String) : ErroServidor(msg)

object ConfigNuvem {
    const val URL = "https://yjfevmsyyynwodtalkfg.supabase.co"
    // Chave pública: feita para ir dentro do app. A segurança vem das regras do banco (RLS).
    const val CHAVE = "sb_publishable_ugVCtLSr64FPNosUqrPIcQ_hrxFAxW0"
    const val FUNCAO = "admin-usuarios"
    /** Site público (GitHub Pages): política, painel e acompanhamento do cliente. */
    const val SITE = "https://mizaelyanse.github.io/syncrodrone"
}

/** Implementação real, por HTTPS. A sessão (tokens) fica criptografada no celular. */
class NuvemSupabase(context: Context) : Remoto {
    private val prefs = context.applicationContext.getSharedPreferences("nuvem_sessao", Context.MODE_PRIVATE)

    private var acesso: String?
        get() = prefs.getString("acesso", null)?.let { Cofre.decifrarTexto(it) }
        set(v) = prefs.edit().putString("acesso", v?.let { Cofre.cifrarTexto(it) }).apply()
    private var renovacao: String?
        get() = prefs.getString("renovacao", null)?.let { Cofre.decifrarTexto(it) }
        set(v) = prefs.edit().putString("renovacao", v?.let { Cofre.cifrarTexto(it) }).apply()
    private var expiraEm: Long
        get() = prefs.getLong("expira", 0)
        set(v) = prefs.edit().putLong("expira", v).apply()

    override val logado get() = renovacao != null

    override fun entrar(empresa: String, login: String, senha: String): JSONObject {
        val r = chamar("POST", "/functions/v1/${ConfigNuvem.FUNCAO}",
            JSONObject().put("acao", "entrar").put("empresa", empresa).put("login", login).put("senha", senha), autenticado = false)
        guardarSessao(r.getJSONObject("sessao"))
        return r
    }

    override fun sair() {
        prefs.edit().clear().apply()
    }

    override fun funcao(acao: String, corpo: JSONObject): JSONObject =
        chamar("POST", "/functions/v1/${ConfigNuvem.FUNCAO}", corpo.put("acao", acao))

    override fun ler(tabela: String, filtro: String): JSONArray {
        // De 1000 em 1000 (limite do servidor por resposta)
        val tudo = JSONArray()
        var desde = 0
        while (true) {
            val q = "select=*" + (if (filtro.isNotEmpty()) "&$filtro" else "") + "&limit=1000&offset=$desde"
            val parte = JSONArray(texto("GET", "/rest/v1/$tabela?$q", null, emptyMap()))
            for (i in 0 until parte.length()) tudo.put(parte.get(i))
            if (parte.length() < 1000) return tudo
            desde += 1000
        }
    }

    override fun gravar(tabela: String, linhas: JSONArray, conflito: String?) {
        if (linhas.length() == 0) return
        val prefer = if (conflito != null) "resolution=merge-duplicates,return=minimal" else "return=minimal"
        val q = if (conflito != null) "?on_conflict=" + URLEncoder.encode(conflito, "UTF-8") else ""
        texto("POST", "/rest/v1/$tabela$q", linhas.toString(), mapOf("Prefer" to prefer))
    }

    override fun atualizar(tabela: String, filtro: String, valores: JSONObject) {
        texto("PATCH", "/rest/v1/$tabela?$filtro", valores.toString(), mapOf("Prefer" to "return=minimal"))
    }

    override fun proximaOs(): Int = texto("POST", "/rest/v1/rpc/proxima_os", "{}", emptyMap()).trim().toInt()

    // ---------- HTTP ----------

    private fun guardarSessao(s: JSONObject) {
        acesso = s.getString("access_token")
        renovacao = s.getString("refresh_token")
        expiraEm = System.currentTimeMillis() + s.optLong("expires_in", 3600) * 1000
    }

    /** Renova o token quando falta menos de 1 minuto para vencer. */
    @Synchronized
    private fun tokenValido(): String {
        val r = renovacao ?: throw ErroServidor("Sessão encerrada. Entre de novo.")
        if (acesso == null || System.currentTimeMillis() > expiraEm - 60_000) {
            val novo = JSONObject(bruto("POST", "/auth/v1/token?grant_type=refresh_token",
                JSONObject().put("refresh_token", r).toString(), emptyMap(), null))
            guardarSessao(novo)
        }
        return acesso!!
    }

    private fun chamar(metodo: String, caminho: String, corpo: JSONObject, autenticado: Boolean = true): JSONObject {
        val t = if (autenticado) tokenValido() else null
        val r = JSONObject(bruto(metodo, caminho, corpo.toString(), emptyMap(), t))
        r.optString("erro").takeIf { it.isNotEmpty() }?.let { throw ErroServidor(it) }
        return r
    }

    private fun texto(metodo: String, caminho: String, corpo: String?, extras: Map<String, String>): String =
        bruto(metodo, caminho, corpo, extras, tokenValido())

    private fun bruto(metodo: String, caminho: String, corpo: String?, extras: Map<String, String>, token: String?): String {
        val c = try {
            (URL(ConfigNuvem.URL + caminho).openConnection() as HttpURLConnection).apply {
                requestMethod = metodo // o HttpURLConnection do Android aceita PATCH
                connectTimeout = 15_000
                readTimeout = 30_000
                setRequestProperty("apikey", ConfigNuvem.CHAVE)
                setRequestProperty("Authorization", "Bearer " + (token ?: ConfigNuvem.CHAVE))
                setRequestProperty("Content-Type", "application/json")
                extras.forEach { (k, v) -> setRequestProperty(k, v) }
                if (corpo != null) { doOutput = true; outputStream.use { it.write(corpo.toByteArray()) } }
            }
        } catch (e: IOException) {
            throw SemConexao("Sem conexão com o servidor. Verifique a internet.")
        }
        try {
            val codigo = c.responseCode
            val resposta = (if (codigo < 400) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
            if (codigo >= 400) throw ErroServidor(mensagemDeErro(codigo, resposta))
            return resposta
        } catch (e: IOException) {
            throw SemConexao("Sem conexão com o servidor. Verifique a internet.")
        } finally {
            c.disconnect()
        }
    }

    private fun mensagemDeErro(codigo: Int, corpo: String): String {
        val o = runCatching { JSONObject(corpo) }.getOrNull()
        val m = o?.optString("erro")?.takeIf { it.isNotEmpty() }
            ?: o?.optString("message")?.takeIf { it.isNotEmpty() }
            ?: o?.optString("msg")?.takeIf { it.isNotEmpty() }
            ?: o?.optString("error_description")?.takeIf { it.isNotEmpty() }
        return when {
            m != null && !m.startsWith("new row violates") && !m.startsWith("permission denied") -> m
            codigo == 401 -> "Sessão encerrada. Entre de novo."
            else -> "O servidor recusou a operação (sem permissão)."
        }
    }
}
