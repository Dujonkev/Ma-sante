package fr.masante.app

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

enum class Background { ON, OFF, UNSUPPORTED }

data class UiState(
    val loaded: Boolean = false,
    val health: Boolean = false,
    val paired: String? = null,
    val pairError: String? = null,
    val granted: Int = 0,
    val total: Int = 0,
    val background: Background = Background.OFF,
    val syncing: Boolean = false,
    val lastOk: Long = 0,
    val error: String? = null,
    val source: String? = null,
    val sources: Map<String, String> = emptyMap(),
    val version: String = "",
    val update: Update? = null,
    val updateState: UpdateState = UpdateState.IDLE,
)

enum class UpdateState { IDLE, CHECKING, CURRENT, DOWNLOADING, FAILED }

class Actions(
    val scan: () -> Unit = {},
    val paste: (String) -> Unit = {},
    val installHealth: () -> Unit = {},
    val allow: () -> Unit = {},
    val openHealth: () -> Unit = {},
    val sync: () -> Unit = {},
    val source: (String?) -> Unit = {},
    val unpair: () -> Unit = {},
    val checkUpdate: () -> Unit = {},
    val update: () -> Unit = {},
)

private val Muted = Color(0xFFA9AFCF)
private val Green = Color(0xFF3DDC84)
private val Orange = Color(0xFFFFB454)

@Composable
fun MaSanteTheme(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = darkColorScheme(
        primary = Green, onPrimary = Color(0xFF06210F),
        background = Color(0xFF0E1020), onBackground = Color(0xFFF1F2FF),
        surface = Color(0xFF0E1020), onSurface = Color(0xFFF1F2FF), onSurfaceVariant = Muted,
        surfaceContainerHighest = Color(0xFF1A1E36), surfaceContainerHigh = Color(0xFF1A1E36),
        error = Color(0xFFFF8A8A),
    ),
    content = content,
)

@Composable
private fun Page(content: @Composable () -> Unit) = Surface(Modifier.fillMaxSize()) {
    Column(
        Modifier.verticalScroll(rememberScrollState()).safeDrawingPadding().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) { content() }
}

@Composable
private fun Block(title: String, done: Boolean? = null, content: @Composable () -> Unit) = Card(Modifier.fillMaxWidth()) {
    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            if (done != null) Text(if (done) "OK" else "À faire", color = if (done) Green else Orange, style = MaterialTheme.typography.labelLarge)
        }
        content()
    }
}

@Composable
private fun Note(text: String, color: Color = Muted) = Text(text, color = color, style = MaterialTheme.typography.bodyMedium)

@Composable
private fun Main(text: String, enabled: Boolean = true, onClick: () -> Unit) =
    Button(onClick, Modifier.fillMaxWidth().heightIn(min = 50.dp), enabled) { Text(text, fontWeight = FontWeight.SemiBold) }

@Composable
fun MainScreen(ui: UiState, actions: Actions) = Page {
    var paste by remember { mutableStateOf(false) }
    var unpair by remember { mutableStateOf(false) }

    Text("Ma Santé", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
    if (!ui.loaded) return@Page

    ui.update?.let {
        Block("Version ${it.version} disponible") {
            Note("Tu as la version ${ui.version}. Ton association et tes réglages sont conservés.")
            if (ui.updateState == UpdateState.FAILED) Note("Le téléchargement a échoué. Vérifie la connexion et réessaie.", MaterialTheme.colorScheme.error)
            val busy = ui.updateState == UpdateState.DOWNLOADING
            Main(if (busy) "Téléchargement…" else "Mettre à jour", !busy, actions.update)
        }
    }

    Block("Home Assistant", ui.paired != null) {
        if (ui.paired == null) {
            Note("Dans Home Assistant, ajoute l'intégration Ma Santé, puis scanne le QR code affiché.")
            Main("Scanner le QR code", onClick = actions.scan)
            TextButton({ paste = true }) { Text("Coller le code à la place") }
        } else {
            Note("Les données vont chez ${ui.paired}, chiffrées, sans passer par un autre serveur.")
            Row {
                TextButton(actions.scan) { Text("Rescanner") }
                TextButton({ unpair = true }) { Text("Dissocier") }
            }
        }
        ui.pairError?.let { Note(it, MaterialTheme.colorScheme.error) }
    }

    Block("Health Connect", ui.health && ui.granted > 0 && ui.background != Background.OFF) {
        when {
            !ui.health -> {
                Note("Health Connect manque ou doit être mis à jour sur ce téléphone.")
                Main("Ouvrir le Play Store", onClick = actions.installHealth)
            }
            ui.granted == 0 -> {
                Note("Autorise la lecture des données que tu veux envoyer. L'appli ne modifie rien.")
                Main("Choisir les autorisations", onClick = actions.allow)
            }
            else -> {
                Note("${ui.granted} types de données autorisés sur ${ui.total}.")
                if (ui.background == Background.OFF) {
                    Note("Autorise l'accès en arrière-plan, sinon l'envoi ne se fait que quand l'appli est ouverte.", Orange)
                    Main("Autoriser l'arrière-plan", onClick = actions.allow)
                }
                if (ui.background == Background.UNSUPPORTED)
                    Note("Ce téléphone ne permet pas la lecture en arrière-plan : ouvre l'appli pour envoyer.", Orange)
                TextButton(actions.openHealth) { Text("Ouvrir Health Connect") }
            }
        }
    }

    if (ui.paired != null && ui.granted > 0) {
        Block("Synchronisation") {
            Note(if (ui.lastOk == 0L) "Rien n'a encore été envoyé." else "Dernier envoi : " + DateUtils.getRelativeTimeSpanString(ui.lastOk, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS))
            ui.error?.let { Note(it, MaterialTheme.colorScheme.error) }
            Main(if (ui.syncing) "Envoi en cours…" else "Envoyer maintenant", !ui.syncing, actions.sync)
            if (ui.background == Background.ON) Note("Envoi automatique toutes les 15 minutes environ, selon la batterie.")
        }
        if (ui.sources.size > 1) Block("Appli à privilégier") {
            Note("Utile si plusieurs applis comptent la même chose.")
            Column {
                (listOf<Pair<String?, String>>(null to "Automatique") + ui.sources.toList()).forEach { (pkg, name) ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .selectable(ui.source == pkg, enabled = !ui.syncing, role = Role.RadioButton) { actions.source(pkg) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(ui.source == pkg, null)
                        Text(name, Modifier.padding(start = 12.dp))
                    }
                }
            }
        }
    }

    if (ui.update == null) Row(verticalAlignment = Alignment.CenterVertically) {
        val state = when (ui.updateState) {
            UpdateState.CHECKING -> "Recherche…"
            UpdateState.CURRENT -> "Ma Santé ${ui.version} est à jour"
            UpdateState.FAILED -> "Recherche impossible"
            else -> "Ma Santé ${ui.version}"
        }
        Text(state, Modifier.weight(1f), color = Muted, style = MaterialTheme.typography.bodyMedium)
        TextButton(actions.checkUpdate, enabled = ui.updateState != UpdateState.CHECKING) { Text("Mises à jour") }
    }

    if (paste) {
        var text by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { paste = false },
            title = { Text("Coller le code") },
            text = { OutlinedTextField(text, { text = it }, placeholder = { Text("masante://pair?…") }, maxLines = 4) },
            confirmButton = { TextButton({ paste = false; actions.paste(text) }) { Text("Associer") } },
            dismissButton = { TextButton({ paste = false }) { Text("Annuler") } },
        )
    }
    if (unpair) AlertDialog(
        onDismissRequest = { unpair = false },
        title = { Text("Dissocier ce téléphone ?") },
        text = { Text("L'envoi s'arrête. Les données déjà reçues restent dans Home Assistant.") },
        confirmButton = { TextButton({ unpair = false; actions.unpair() }) { Text("Dissocier") } },
        dismissButton = { TextButton({ unpair = false }) { Text("Annuler") } },
    )
}

@Composable
fun PrivacyScreen(close: () -> Unit) = Page {
    Text("Tes données de santé", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
    Text("Ma Santé lit les données que tu autorises dans Health Connect et les envoie uniquement à ton Home Assistant.")
    Text("L'envoi est chiffré avec une clé connue de ton téléphone et de ton Home Assistant seulement. Il n'y a ni compte, ni publicité, ni statistiques d'usage.")
    Text("Pour proposer ses mises à jour, l'appli demande à GitHub le numéro de la dernière version. Aucune donnée de santé n'est envoyée.")
    Text("L'appli n'écrit rien dans Health Connect. Pour effacer les données reçues, supprime la personne dans l'intégration Ma Santé de Home Assistant.")
    Main("Fermer", onClick = close)
}
