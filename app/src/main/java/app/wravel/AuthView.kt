//
//  AuthView.kt
//  wravel
//

package app.wravel

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import app.wravel.auth.LocalAuthStore
import app.wravel.auth.PasswordResetLink
import app.wravel.auth.ResetPasswordView
import app.wravel.auth.SignInView

/**
 * Root of the app: shows the main screen when signed in, otherwise sign in / sign up.
 * `passwordReset` is a reset link the app was opened with, shown as a sheet until
 * `onPasswordResetDone`.
 */
@Composable
fun AuthView(
    passwordReset: PasswordResetLink?,
    onPasswordResetDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val auth = LocalAuthStore.current

    AppTheme(modifier) {
        AnimatedContent(
            targetState = auth.isSignedIn,
            transitionSpec = { fadeIn(AppAnimation.default()) togetherWith fadeOut(AppAnimation.default()) },
            label = "auth",
        ) { isSignedIn ->
            if (isSignedIn) {
                // A new session (from a password reset) starts the home screen over:
                // its trips reload and it registers for pushes again.
                key(auth.sessionNumber) { HomeView() }
            } else {
                SignInView()
            }
        }

        AppSheet(item = passwordReset, onDismiss = onPasswordResetDone, background = Color.white(0.05f)) { link ->
            ResetPasswordView(link = link, onDismiss = onPasswordResetDone)
        }
    }

    LaunchedEffect(Unit) {
        auth.refreshUser()
    }
}
