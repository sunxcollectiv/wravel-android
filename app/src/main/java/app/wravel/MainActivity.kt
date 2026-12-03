//
//  MainActivity.kt
//  wravel
//

package app.wravel

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import app.wravel.auth.AuthStore
import app.wravel.auth.LocalAuthStore
import app.wravel.auth.PasswordResetLink

/** The app's one window: every screen, sheet and popup is drawn inside it. */
class MainActivity : ComponentActivity() {
    /** A password reset link the app was opened with, until its sheet closes. */
    private var passwordReset by mutableStateOf<PasswordResetLink?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        // The app draws behind the system bars, which keep light icons over its dark screens.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        // Not again when the system recreates the activity with the intent it started with.
        if (savedInstanceState == null) {
            PushNotifications.shared.didOpen(intent)
            openLink(intent)
        }

        setContent {
            val auth = remember { AuthStore() }
            CompositionLocalProvider(LocalAuthStore provides auth) {
                OverlayHost {
                    AuthView(passwordReset = passwordReset, onPasswordResetDone = { passwordReset = null })
                }
                // Over everything, sheets and popups included.
                OfflinePillOverlay()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        PushNotifications.shared.didOpen(intent)
        openLink(intent)
    }

    /** Opens what a link to the app points at: so far, only password reset links. */
    private fun openLink(intent: Intent) {
        if (intent.action != Intent.ACTION_VIEW) return
        PasswordResetLink.from(intent.dataString ?: return)?.let { passwordReset = it }
    }
}
