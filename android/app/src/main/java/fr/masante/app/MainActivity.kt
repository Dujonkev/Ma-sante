package fr.masante.app

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        setContent { MaSanteTheme { Main() } }
    }
}

class PrivacyActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        setContent { MaSanteTheme { PrivacyScreen(::finish) } }
    }
}

@androidx.compose.runtime.Composable
private fun Main() {
    val context = LocalContext.current
    val settings = remember { Settings(context) }
    val scope = rememberCoroutineScope()
    var ui by remember { mutableStateOf(UiState(version = BuildConfig.VERSION_NAME)) }

    suspend fun refresh() {
        val status = HealthConnectClient.getSdkStatus(context)
        val available = status == HealthConnectClient.SDK_AVAILABLE
        val client = if (available) HealthConnectClient.getOrCreate(context) else null
        val granted = runCatching { client?.permissionController?.getGrantedPermissions() }.getOrNull().orEmpty()
        val background = client != null && HealthReader.backgroundAvailable(client)
        ui = ui.copy(
            loaded = true,
            health = available,
            paired = settings.pairing?.name,
            granted = granted.count { it in HealthReader.PERMISSIONS },
            total = HealthReader.PERMISSIONS.size,
            background = when {
                !background -> Background.UNSUPPORTED
                HealthReader.BACKGROUND in granted -> Background.ON
                else -> Background.OFF
            },
            lastOk = settings.lastOk,
            error = settings.lastError,
            source = settings.source,
            sources = settings.knownSources.sorted().associateWith { Labels.app(context, it) },
        )
    }

    fun sync() {
        if (ui.syncing) return
        ui = ui.copy(syncing = true)
        scope.launch {
            Sync.run(context)
            ui = ui.copy(syncing = false)
            refresh()
        }
    }

    fun checkUpdate() {
        if (ui.updateState == UpdateState.CHECKING || ui.updateState == UpdateState.DOWNLOADING) return
        ui = ui.copy(updateState = UpdateState.CHECKING)
        scope.launch {
            ui = try {
                val update = Updater.check(BuildConfig.VERSION_NAME)
                ui.copy(update = update, updateState = if (update == null) UpdateState.CURRENT else UpdateState.IDLE)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                ui.copy(updateState = UpdateState.FAILED)
            }
        }
    }

    fun update() {
        val update = ui.update ?: return
        if (ui.updateState == UpdateState.DOWNLOADING) return
        ui = ui.copy(updateState = UpdateState.DOWNLOADING)
        scope.launch {
            ui = try {
                Updater.install(context, Updater.download(update, File(context.cacheDir, "updates")))
                ui.copy(updateState = UpdateState.IDLE)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                ui.copy(updateState = UpdateState.FAILED)
            }
        }
    }

    fun pair(text: String?) {
        val pairing = Pairing.parse(text ?: return)
        if (pairing == null) {
            ui = ui.copy(pairError = "Ce code ne vient pas de Ma Santé.")
            return
        }
        settings.pairing = pairing
        SyncWorker.schedule(context)
        ui = ui.copy(pairError = null)
        scope.launch {
            refresh()
            if (ui.granted > 0) sync()
        }
    }

    val scanner = rememberLauncherForActivityResult(ScanContract()) { pair(it.contents) }
    val permissions = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) {
        scope.launch {
            refresh()
            if (ui.granted > 0 && ui.paired != null) sync()
        }
    }

    fun open(intent: Intent) = try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { scope.launch { refresh() } }
    LaunchedEffect(Unit) { checkUpdate() }
    LaunchedEffect(ui.loaded) { if (ui.loaded && ui.paired != null && ui.granted > 0) sync() }

    MainScreen(
        ui,
        Actions(
            scan = {
                scanner.launch(
                    ScanOptions().setDesiredBarcodeFormats(ScanOptions.QR_CODE).setBeepEnabled(false)
                        .setPrompt("Vise le QR code affiché par Home Assistant")
                        .setOrientationLocked(true).setCaptureActivity(ScanActivity::class.java),
                )
            },
            paste = ::pair,
            installHealth = {
                open(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=com.google.android.apps.healthdata")))
            },
            allow = {
                val wanted = HealthReader.PERMISSIONS +
                    if (ui.background == Background.UNSUPPORTED) emptySet() else setOf(HealthReader.BACKGROUND)
                permissions.launch(wanted)
            },
            openHealth = { open(Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS)) },
            sync = ::sync,
            source = {
                settings.source = it
                settings.fullSyncDone = false
                scope.launch { refresh(); sync() }
            },
            unpair = {
                SyncWorker.cancel(context)
                settings.pairing = null
                scope.launch { refresh() }
            },
            checkUpdate = ::checkUpdate,
            update = ::update,
        ),
    )
}
