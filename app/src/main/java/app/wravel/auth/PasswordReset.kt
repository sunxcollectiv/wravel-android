//
//  PasswordReset.kt
//  wravel
//

package app.wravel.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.wravel.AppFont
import app.wravel.AppTheme
import app.wravel.ForegroundStyle
import app.wravel.LocalSheetBottomInset
import app.wravel.ProminentFormButton
import app.wravel.SheetBar
import app.wravel.SheetBarButton
import app.wravel.WravelMark
import app.wravel.bold
import app.wravel.networking.localizedDescription
import app.wravel.tapOutsideDismissesKeyboard
import app.wravel.white
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.net.URI
import java.net.URISyntaxException
import java.net.URLDecoder

/**
 * A password reset link from the server's email, which opens the app. It arrives as
 * either
 * - `https://api.wravel.app/reset-password#token=…`, an App Link (or the dev server's
 *   `http://…/reset-password#token=…`), or
 * - `wravel://reset-password#token=…`, from the page the server shows when the link
 *   opened in a browser instead.
 *
 * The token is after the `#`, so a browser never sends it to the server.
 */
data class PasswordResetLink(val token: String) {
    companion object {
        /** The link in `url`, or null if it isn't a reset link with a token. */
        fun from(url: String): PasswordResetLink? {
            val uri = try {
                URI(url)
            } catch (_: URISyntaxException) {
                return null
            }
            val isResetLink = when (uri.scheme?.lowercase()) {
                "wravel" -> uri.host == "reset-password"
                "https", "http" -> uri.path == "/reset-password"
                else -> false
            }
            if (!isResetLink) return null
            // The fragment reads like a query: "token=…".
            val token = uri.rawFragment.orEmpty()
                .split('&')
                .map { it.split('=', limit = 2) }
                .firstOrNull { it.size == 2 && it[0] == "token" }
                // The overload taking a Charset is only on API 33 and up.
                ?.let { URLDecoder.decode(it[1], "UTF-8") }
            return token?.takeIf { it.isNotEmpty() }?.let(::PasswordResetLink)
        }
    }
}

/** Choosing a new password from a reset link, in a sheet. Setting it signs in. */
@Composable
fun ResetPasswordView(link: PasswordResetLink, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val auth = LocalAuthStore.current
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current

    var password by remember { mutableStateOf("") }
    var isWorking by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    val passwordFocus = remember { FocusRequester() }

    fun submit() {
        if (isWorking) return
        focusManager.clearFocus()
        errorMessage = null
        isWorking = true
        scope.launch {
            try {
                auth.resetPassword(token = link.token, newPassword = password)
                onDismiss()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                errorMessage = error.localizedDescription
            } finally {
                isWorking = false
            }
        }
    }

    Column(modifier.fillMaxSize().background(Color.white(0.05f))) {
        ForegroundStyle(Color.White) {
            SheetBar(title = "", leading = { SheetBarButton(title = "Cancel", onClick = onDismiss) })
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .tapOutsideDismissesKeyboard()
                .padding(24.dp)
                .padding(bottom = LocalSheetBottomInset.current),
            verticalArrangement = Arrangement.spacedBy(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                WravelMark(Modifier.padding(bottom = 12.dp).width(56.dp))
                Text("Choose a new password", style = AppFont.title3.bold)
                Text(
                    "You'll be signed in here, and signed out everywhere else.",
                    style = AppFont.subheadline,
                    color = LocalContentColor.current.copy(alpha = 0.6f),
                    textAlign = TextAlign.Center,
                )
            }

            PasswordField(
                text = password,
                onTextChange = { password = it },
                onGo = ::submit,
                focusRequester = passwordFocus,
            )
            LaunchedEffect(Unit) { passwordFocus.requestFocus() }

            ErrorBanner(errorMessage)

            ProminentFormButton(
                title = "Set Password",
                onClick = ::submit,
                enabled = !isWorking,
                isWorking = isWorking,
            )
        }
    }
}

@Preview
@Composable
private fun ResetPasswordViewPreview() {
    AppTheme { ResetPasswordView(link = PasswordResetLink("preview"), onDismiss = {}) }
}
