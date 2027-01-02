package com.tomer.ontheway

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.tomer.ontheway.core.data.locale.AppLocale
import com.tomer.ontheway.core.data.notification.NotificationDeepLink
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    // A notification tap while the Activity is already alive redelivers the Intent via
    // onNewIntent, never onCreate (FLAG_ACTIVITY_CLEAR_TOP reuses the existing instance) - a plain
    // onCreate-only read silently dropped every deep link except on a cold start, which is exactly
    // what made "nothing happens" the common case rather than the rare one. The nonce forces
    // OnTheWayApp's LaunchedEffect to re-fire even when the same target is tapped twice in a row.
    private var pendingDeepLink by mutableStateOf<PendingDeepLink?>(null)
    private var nonce = 0L

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocale.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // recreate() after a language change keeps the old window, and with it the old layout direction.
        window.decorView.layoutDirection = resources.configuration.layoutDirection
        applyDeepLinkFrom(intent)
        setContent {
            OnTheWayApp(pendingDeepLink = pendingDeepLink)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        applyDeepLinkFrom(intent)
    }

    private fun applyDeepLinkFrom(intent: Intent) {
        val target = NotificationDeepLink.fromIntent(intent) ?: return
        pendingDeepLink = PendingDeepLink(target, nonce++)
    }
}

data class PendingDeepLink(val target: NotificationDeepLink, val nonce: Long)
