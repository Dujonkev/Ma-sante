package fr.masante.app

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Erreur à afficher telle quelle. [retry] : réessayer plus tard peut suffire. */
class SendError(message: String, val retry: Boolean) : Exception(message)

object Sender {
    suspend fun send(pairing: Pairing, message: JSONObject) = withContext(Dispatchers.IO) {
        message.put("sent_at", System.currentTimeMillis() / 1000.0)
        var error: SendError? = null
        for (url in pairing.urls) {
            try {
                return@withContext post(url, pairing.key, message)
            } catch (e: SendError) {
                if (!e.retry) throw e
                error = e
            } catch (_: IOException) {
                error = error ?: SendError("Home Assistant est injoignable. Nouvel essai automatique.", true)
            }
        }
        throw error ?: SendError("Aucune adresse dans le QR code.", false)
    }

    private fun post(url: String, key: String, message: JSONObject) {
        val envelope = Crypto.seal(key, message)
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = 10_000
            conn.readTimeout = 20_000
            conn.instanceFollowRedirects = false
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json")
            conn.outputStream.use { it.write(envelope.toString().toByteArray()) }
            when (val code = conn.responseCode) {
                200 -> Unit
                400 -> throw SendError("Le QR code n'est plus valable. Rescanne-le dans Home Assistant.", false)
                404 -> throw SendError("Webhook introuvable sur Home Assistant. Vérifie que l'intégration Ma Santé est active.", true)
                else -> throw SendError("L'adresse répond avec l'erreur $code.", true)
            }
            val text = conn.inputStream.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(4 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    if (out.size() > 64 * 1024) throw SendError("Réponse inattendue de Home Assistant.", true)
                }
                out.toString("UTF-8")
            }
            // Home Assistant répond 200 et vide quand le webhook n'existe pas (encore).
            val reply = runCatching { Crypto.open(key, JSONObject(text)) }.getOrNull()
                ?.takeIf { it.optString("re") == envelope.getString("n") }
                ?: throw SendError("Home Assistant ne reconnaît pas ce téléphone. Touche Valider sous le QR code, puis réessaie.", true)
            if (!reply.optBoolean("ok")) throw when (reply.optString("error")) {
                "clock" -> SendError("L'heure du téléphone ou de Home Assistant est fausse.", false)
                "old" -> SendError("Un envoi plus récent est déjà arrivé.", true)
                else -> SendError("Home Assistant a refusé l'envoi.", false)
            }
        } finally {
            conn.disconnect()
        }
    }
}
