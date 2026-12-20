package com.syncronag.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Atualização do APK de teste pelo próprio app: confere a versão mais nova publicada
 * (GitHub Releases), baixa e abre o instalador do Android. Na Play Store quem atualiza é a loja.
 */
object Atualizacao {
    private const val ULTIMA = "https://api.github.com/repos/Mizaelyanse/syncrodrone/releases/latest"

    class Nova(val codigo: Int, val titulo: String, val novidades: String, val url: String)

    /** A versão publicada, se for mais nova que a instalada. Rede: chamar fora da tela. */
    /** Prints automáticos: finge uma versão nova sem ir à internet. */
    internal var simulada: Nova? = null

    fun verificar(instalada: Int): Nova? = simulada ?: runCatching {
        val c = (URL(ULTIMA).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000; readTimeout = 15_000
            setRequestProperty("Accept", "application/vnd.github+json")
        }
        val o = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
        val codigo = o.getString("tag_name").removePrefix("v").toInt()
        if (codigo <= instalada) return null
        val assets = o.getJSONArray("assets")
        val apk = (0 until assets.length()).map { assets.getJSONObject(it) }.firstOrNull { it.getString("name").endsWith(".apk") }
            ?: return null
        Nova(codigo, o.optString("name", "Versão $codigo"), resumo(o.optString("body")), apk.getString("browser_download_url"))
    }.getOrNull()

    /** Só as primeiras linhas do que mudou (o pop-up não é lugar para texto longo). */
    private fun resumo(t: String) = t.lines().map { it.trim() }.filter { it.isNotEmpty() }.take(8).joinToString("\n")

    /** Baixa o APK para a pasta temporária do app. [progresso] de 0 a 100. */
    fun baixar(ctx: Context, nova: Nova, progresso: (Int) -> Unit): File {
        val pasta = File(ctx.cacheDir, "atualizacao").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
        val destino = File(pasta, "syncronag-${nova.codigo}.apk")
        val c = (URL(nova.url).openConnection() as HttpURLConnection).apply { connectTimeout = 15_000; readTimeout = 60_000; instanceFollowRedirects = true }
        val total = c.contentLengthLong.takeIf { it > 0 } ?: -1
        c.inputStream.use { entrada ->
            destino.outputStream().use { saida ->
                val buf = ByteArray(64 * 1024)
                var lido = 0L
                while (true) {
                    val n = entrada.read(buf)
                    if (n < 0) break
                    saida.write(buf, 0, n)
                    lido += n
                    if (total > 0) progresso((lido * 100 / total).toInt())
                }
            }
        }
        return destino
    }

    /** O Android exige liberar "instalar apps desta fonte" uma vez. */
    fun podeInstalar(ctx: Context) = Build.VERSION.SDK_INT < 26 || ctx.packageManager.canRequestPackageInstalls()

    fun pedirPermissao(ctx: Context) {
        ctx.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}")))
    }

    /** Abre o instalador do Android com o APK baixado (a pessoa confirma "Instalar"). */
    fun instalar(ctx: Context, apk: File) {
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.arquivos", apk)
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}
