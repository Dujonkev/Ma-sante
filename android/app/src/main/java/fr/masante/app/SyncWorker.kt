package fr.masante.app

import android.content.Context
import android.os.Build
import androidx.health.connect.client.HealthConnectClient
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

object Sync {
    private val mutex = Mutex()

    /** Lit puis envoie. Renvoie null si tout va bien, sinon l'erreur (déjà enregistrée). */
    suspend fun run(context: Context): SendError? = mutex.withLock {
        val settings = Settings(context)
        val pairing = settings.pairing ?: return SendError("Aucun Home Assistant associé.", false)
        val error = try {
            val client = HealthConnectClient.getOrCreate(context)
            val full = !settings.fullSyncDone
            val result = HealthReader(client, settings.source).read(if (full) 30 else 7)
            result.message.put("device", "${Build.MANUFACTURER} ${Build.MODEL}")
            Sender.send(pairing, result.message)
            settings.knownSources += result.sources
            settings.fullSyncDone = true
            settings.lastOk = System.currentTimeMillis()
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: SendError) {
            e
        } catch (e: SecurityException) {
            SendError("Health Connect refuse la lecture. Vérifie les autorisations.", false)
        } catch (e: Exception) {
            SendError("Lecture de Health Connect impossible (${e.javaClass.simpleName}).", true)
        }
        settings.lastError = error?.message
        error
    }
}

class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        // Sans l'autorisation d'arrière-plan, toute lecture échouerait : on attend l'ouverture de l'appli.
        val granted = runCatching {
            HealthConnectClient.getOrCreate(applicationContext).permissionController.getGrantedPermissions()
        }.getOrDefault(emptySet())
        if (HealthReader.BACKGROUND !in granted) return Result.success()
        val error = Sync.run(applicationContext)
        return if (error?.retry == true && runAttemptCount < 3) Result.retry() else Result.success()
    }

    companion object {
        private const val NAME = "sync"

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(NAME)
        }
    }
}
