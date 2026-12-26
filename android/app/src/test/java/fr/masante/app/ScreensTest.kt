package fr.masante.app

import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Captures des écrans dans build/shots. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w384dp-h900dp-xhdpi", application = android.app.Application::class)
class ScreensTest {
    @get:Rule val compose = createComposeRule()

    private fun shot(name: String, ui: UiState) {
        compose.setContent { MaSanteTheme { MainScreen(ui, Actions()) } }
        val image = compose.onRoot().captureToImage().asAndroidBitmap()
        File("build/shots").mkdirs()
        File("build/shots/$name.png").outputStream().use { image.compress(android.graphics.Bitmap.CompressFormat.PNG, 90, it) }
    }

    @Test fun shotStart() = shot("start", UiState(loaded = true, health = true, total = 16))

    @Test fun shotReady() = shot("ready", UiState(true, true, "Alex", null, 14, 16, Background.ON, false, System.currentTimeMillis() - 240_000, null, null,
        mapOf("a" to "Samsung Health", "b" to "Strava")))

    @Test fun shotError() = shot("error", UiState(true, true, "Alex", null, 9, 16, Background.OFF, false, 0, "Home Assistant est injoignable. Nouvel essai automatique."))
}
