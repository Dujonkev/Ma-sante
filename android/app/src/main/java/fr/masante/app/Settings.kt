package fr.masante.app

import android.content.Context
import androidx.core.content.edit
import java.net.URLDecoder

/** Ce que contient le QR code de Home Assistant. */
data class Pairing(
    val name: String,
    val path: String,
    val key: String,
    val external: String,
    val local: String,
) {
    /** L'adresse https d'abord ; l'adresse locale en secours. */
    val urls get() = listOf(external, local).filter { it.isNotEmpty() }.distinct().map { it + path }

    companion object {
        private const val PREFIX = "masante://pair?"

        fun parse(text: String): Pairing? {
            val code = text.trim()
            if (!code.startsWith(PREFIX)) return null
            val query = runCatching {
                code.removePrefix(PREFIX).split('&').associate {
                    it.substringBefore('=') to URLDecoder.decode(it.substringAfter('=', ""), "UTF-8")
                }
            }.getOrElse { return null }
            val path = query["w"].orEmpty()
            val key = query["k"].orEmpty()
            val external = query["e"].orEmpty()
            val local = query["l"].orEmpty()
            val keyOk = runCatching { Crypto.decode(key).size == 32 }.getOrDefault(false)
            if (!keyOk || !path.startsWith("/api/webhook/")) return null
            if (external.isNotEmpty() && !external.startsWith("https://")) return null
            if (local.isNotEmpty() && !local.startsWith("http")) return null
            if (external.isEmpty() && local.isEmpty()) return null
            return Pairing(query["n"].orEmpty(), path, key, external, local)
        }
    }
}

class Settings(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("ma_sante", Context.MODE_PRIVATE)

    var pairing: Pairing?
        get() {
            val key = prefs.getString("key", null) ?: return null
            fun s(name: String) = prefs.getString(name, "").orEmpty()
            return Pairing(s("name"), s("path"), key, s("external"), s("local"))
        }
        set(value) = prefs.edit {
            if (value == null) clear() else {
                putString("name", value.name); putString("path", value.path); putString("key", value.key)
                putString("external", value.external); putString("local", value.local)
                remove("full_sync_done"); remove("last_ok"); remove("last_error")
            }
        }

    /** Appli à privilégier (nom de paquet), ou null pour laisser Health Connect choisir. */
    var source: String?
        get() = prefs.getString("source", null)
        set(value) = prefs.edit { putString("source", value) }

    var knownSources: Set<String>
        get() = prefs.getStringSet("sources", emptySet()).orEmpty()
        set(value) = prefs.edit { putStringSet("sources", value) }

    var fullSyncDone: Boolean
        get() = prefs.getBoolean("full_sync_done", false)
        set(value) = prefs.edit { putBoolean("full_sync_done", value) }

    var lastOk: Long
        get() = prefs.getLong("last_ok", 0)
        set(value) = prefs.edit { putLong("last_ok", value) }

    var lastError: String?
        get() = prefs.getString("last_error", null)
        set(value) = prefs.edit { putString("last_error", value) }
}
