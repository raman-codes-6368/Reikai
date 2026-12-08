package com.raman.coverflix

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import android.content.Intent
import com.raman.coverflix.ui.AuthRedirect
import com.raman.coverflix.ui.CoverFlixApp
import com.raman.coverflix.ui.CoverFlixTheme
import com.raman.coverflix.ui.FlixUiPrefs
import com.raman.coverflix.ui.TrackerSignals

class MainActivity : ComponentActivity() {
    companion object {
        /** Foreground activity; CloudStream plugins' Cloudflare solver needs a real window to run its WebView in. */
        @Volatile
        var current: java.lang.ref.WeakReference<android.app.Activity>? = null
    }

    override fun onResume() {
        super.onResume()
        current = java.lang.ref.WeakReference(this)
    }

    override fun onPause() {
        if (current?.get() === this) current = null
        super.onPause()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Load the user's appearance settings before the first frame. Bar icon colours follow the theme (see CoverFlixTheme).
        FlixUiPrefs.init(applicationContext)
        com.raman.coverflix.ui.PlayerPrefs.init(applicationContext)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT)
        )
        handleAuth(intent)
        setContent { CoverFlixTheme { CoverFlixApp() } }
    }

    // Every return to the app lets the anime lists catch up (throttled in AppData.autoSync).
    override fun onStart() {
        super.onStart()
        TrackerSignals.started++
        com.raman.coverflix.ui.DownloadStore.resumePending(this)
    }

    override fun onStop() {
        TrackerSignals.stoppedAt = System.currentTimeMillis()
        super.onStop()
    }

    // singleTask: the browser hands the coverflix:// sign-in redirect to the running instance.
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleAuth(intent)
    }

    private fun handleAuth(intent: Intent?) {
        val uri = intent?.data ?: return
        if (uri.scheme == "coverflix") AuthRedirect.pending = uri
    }
}
