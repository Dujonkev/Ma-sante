package fr.masante.app

import androidx.health.connect.client.records.*
import androidx.health.connect.client.records.metadata.DataOrigin
import androidx.health.connect.client.records.metadata.Device
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.testing.FakeHealthConnectClient
import androidx.health.connect.client.testing.FakePermissionController
import androidx.health.connect.client.units.Mass
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

class SyncTest {
    private val key = Crypto.encode(ByteArray(32) { 7 })

    @Test fun pairing() {
        val ok = Pairing.parse("masante://pair?n=K%C3%A9vin+D&w=%2Fapi%2Fwebhook%2Fabc&k=$key&e=https%3A%2F%2Fha.fr&l=http%3A%2F%2F192.168.1.2%3A8123")!!
        assertEquals("Kévin D", ok.name)
        assertEquals(listOf("https://ha.fr/api/webhook/abc", "http://192.168.1.2:8123/api/webhook/abc"), ok.urls)
        for (bad in listOf("", "bonjour", "https://x.fr", "masante://pair?w=/api/webhook/a&k=abc&l=http://x", "masante://pair?w=/api/webhook/a&k=$key&e=http://x.fr"))
            assertNull(bad, Pairing.parse(bad))
    }

    private fun meta(app: String) = Metadata.autoRecorded(Device(type = Device.TYPE_WATCH)).let {
        // L'origine est normalement posée par Health Connect.
        Metadata::class.java.getDeclaredField("dataOrigin").apply { isAccessible = true }.set(it, DataOrigin(app)); it
    }

    private fun sleep(app: String, from: String, to: String, stages: List<SleepSessionRecord.Stage> = emptyList()) =
        SleepSessionRecord(Instant.parse(from), null, Instant.parse(to), null, meta(app), null, null, stages)

    @Test fun sleepUsesOneApp() = runBlocking {
        val client = FakeHealthConnectClient(permissionController = FakePermissionController(false).apply {
            replaceGrantedPermissions(setOf(androidx.health.connect.client.permission.HealthPermission.getReadPermission(SleepSessionRecord::class),
                androidx.health.connect.client.permission.HealthPermission.getReadPermission(WeightRecord::class)))
        })
        val a = Instant.parse("2026-03-10T01:00:00Z"); val b = Instant.parse("2026-03-10T03:00:00Z")
        client.insertRecords(listOf(
            sleep("montre", "2026-03-10T01:00:00Z", "2026-03-10T08:00:00Z", listOf(SleepSessionRecord.Stage(a, b, SleepSessionRecord.STAGE_TYPE_DEEP))),
            sleep("autre", "2026-03-10T01:30:00Z", "2026-03-10T07:00:00Z"),
            WeightRecord(b, null, Mass.kilograms(74.25), meta("balance")),
        ))
        val r = HealthReader(client, null, ZoneId.of("Europe/Paris")).read(7, Instant.parse("2026-03-10T12:00:00Z")).message
        println(r)
        val night = r.getJSONObject("sleep").getJSONObject("2026-03-10")
        assertEquals(1, night.getJSONArray("stages").length())
        assertEquals("deep", night.getJSONArray("stages").getJSONArray(0).getString(2))
        assertEquals(74.25, r.getJSONObject("latest").getJSONObject("weight").getDouble("v"), 0.0)
        assertFalse(r.has("workouts"))
    }

    @Test fun updateParsing() {
        assertTrue(Updater.isNewer("0.10.0", "0.9.9")); assertTrue(Updater.isNewer("1.0", "0.9.9"))
        assertFalse(Updater.isNewer("0.2.0", "0.2.0")); assertFalse(Updater.isNewer("0.1.9", "0.2.0")); assertFalse(Updater.isNewer("test", "0.1.0"))
        fun release(url: String) = """{"tag_name":"v0.3.0","assets":[{"name":"MaSante-0.3.0.apk","digest":"sha256:ab","browser_download_url":"$url"}]}"""
        val good = "https://github.com/Dujonkev/Ma-sante/releases/download/v0.3.0/MaSante-0.3.0.apk"
        assertEquals(Update("0.3.0", good, "ab"), Updater.parse(release(good), "0.2.0"))
        assertNull(Updater.parse(release("https://pirate.example/x.apk"), "0.2.0"))
        assertNull(Updater.parse("""{"tag_name":"v0.3.0","assets":[]}""", "0.2.0"))
    }

    /** Recherche et téléchargement réels sur GitHub (MA_SANTE_ONLINE=1). */
    @Test fun realUpdate() = runBlocking {
        assumeTrue(System.getenv("MA_SANTE_ONLINE") == "1")
        val update = Updater.check("0.1.0")!!
        assertNotNull(update.sha256)
        val file = Updater.download(update, java.io.File("build/updates"))
        println("${update.version} ${file.length()}")
        assertTrue(file.length() > 1_000_000)
        assertNull(Updater.check("99.0.0"))
        assertTrue(runCatching { Updater.download(update.copy(sha256 = "00"), java.io.File("build/updates")) }.isFailure)
    }

    /** Envoi réel vers un Home Assistant de test (MA_SANTE_PAIR = contenu du QR code). */
    @Test fun realServer() = runBlocking {
        val code = System.getenv("MA_SANTE_PAIR").orEmpty()
        assumeTrue(code.isNotEmpty())
        val pairing = Pairing.parse(code)!!
        val day = java.time.LocalDate.now().toString()
        Sender.send(pairing, JSONObject().put("type", "sync").put("days", JSONObject().put(day, JSONObject().put("steps", 4321))))
        val other = runCatching { Sender.send(pairing.copy(key = key), JSONObject().put("type", "ping")) }.exceptionOrNull() as SendError
        assertFalse(other.retry)
        val unknown = runCatching { Sender.send(pairing.copy(path = "/api/webhook/inconnu"), JSONObject().put("type", "ping")) }.exceptionOrNull() as SendError
        assertTrue(unknown.message!!.contains("Valider"))
    }
}
