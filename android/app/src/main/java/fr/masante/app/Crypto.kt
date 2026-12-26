package fr.masante.app

import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import org.json.JSONObject

/** AES-256-GCM, même format que crypto.py côté Home Assistant. */
object Crypto {
    private val REQUEST = "ma_sante:req:1".toByteArray()
    private val RESPONSE = "ma_sante:res:1".toByteArray()

    fun encode(raw: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(raw)
    fun decode(text: String): ByteArray = Base64.getUrlDecoder().decode(text)

    private fun cipher(mode: Int, key: String, nonce: ByteArray, aad: ByteArray) =
        Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, SecretKeySpec(decode(key), "AES"), GCMParameterSpec(128, nonce))
            updateAAD(aad)
        }

    fun seal(key: String, message: JSONObject): JSONObject {
        val nonce = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val data = cipher(Cipher.ENCRYPT_MODE, key, nonce, REQUEST).doFinal(message.toString().toByteArray())
        return JSONObject().put("v", 1).put("n", encode(nonce)).put("d", encode(data))
    }

    fun open(key: String, envelope: JSONObject): JSONObject {
        val nonce = decode(envelope.getString("n"))
        val data = cipher(Cipher.DECRYPT_MODE, key, nonce, RESPONSE).doFinal(decode(envelope.getString("d")))
        return JSONObject(String(data))
    }
}
