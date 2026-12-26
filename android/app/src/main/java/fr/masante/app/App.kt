package fr.masante.app

import android.app.Application
import com.journeyapps.barcodescanner.CaptureActivity

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        if (Settings(this).pairing != null) SyncWorker.schedule(this)
    }
}

/** Scanner bloqué en portrait. */
class ScanActivity : CaptureActivity()
