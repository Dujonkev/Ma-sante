package fr.masante.app

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Nouvelle version publiée sur GitHub. */
data class Update(val version: String, val url: String, val sha256: String?)

object Updater {
    private const val LATEST = "https://api.github.com/repos/Dujonkev/ma-sante/releases/latest"
    private const val DOWNLOADS = "https://github.com/dujonkev/ma-sante/releases/download/"

    /** Renvoie la nouvelle version, ou null si l'appli est à jour. */
    suspend fun check(current: String): Update? = withContext(Dispatchers.IO) {
        parse(open(LATEST).inputStream.bufferedReader().use { it.readText() }, current)
    }

    fun parse(json: String, current: String): Update? {
        val release = JSONObject(json)
        val version = release.getString("tag_name").removePrefix("v")
        if (!isNewer(version, current)) return null
        val assets = release.getJSONArray("assets")
        for (i in 0 until assets.length()) {
            val asset = assets.getJSONObject(i)
            val url = asset.getString("browser_download_url")
            if (asset.getString("name").endsWith(".apk") && url.startsWith(DOWNLOADS, ignoreCase = true)) {
                val digest = asset.optString("digest").takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:")
                return Update(version, url, digest)
            }
        }
        // Version publiée, mais APK encore en cours de compilation.
        return null
    }

    fun isNewer(candidate: String, current: String): Boolean {
        fun parts(text: String): List<Int>? = text.split(".").map { it.toIntOrNull() ?: return null }
        val a = parts(candidate) ?: return false
        val b = parts(current) ?: return false
        for (i in 0 until maxOf(a.size, b.size)) {
            val diff = a.getOrElse(i) { 0 } - b.getOrElse(i) { 0 }
            if (diff != 0) return diff > 0
        }
        return false
    }

    suspend fun download(update: Update, folder: File): File = withContext(Dispatchers.IO) {
        folder.deleteRecursively()
        folder.mkdirs()
        val file = File(folder, "MaSante-${update.version}.apk")
        val hash = MessageDigest.getInstance("SHA-256")
        open(update.url).inputStream.use { input ->
            file.outputStream().use { output ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val size = input.read(buffer)
                    if (size < 0) break
                    hash.update(buffer, 0, size)
                    output.write(buffer, 0, size)
                }
            }
        }
        val sha = hash.digest().joinToString("") { "%02x".format(it) }
        if (update.sha256 != null && !update.sha256.equals(sha, ignoreCase = true)) {
            file.delete()
            throw IOException("Fichier incomplet")
        }
        file
    }

    /** Android affiche sa confirmation, et refuse un APK signé avec une autre clé. */
    fun install(context: Context, file: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        context.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    private fun open(url: String): HttpURLConnection {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 10_000
        conn.readTimeout = 30_000
        conn.setRequestProperty("User-Agent", "MaSante")
        if (conn.responseCode != 200) {
            conn.disconnect()
            throw IOException("Erreur ${conn.responseCode}")
        }
        return conn
    }
}
