//
//  SignInView.kt
//  wravel
//

package app.wravel.auth

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.wravel.AppAnimation
import app.wravel.AppFont
import app.wravel.AppTextField
import app.wravel.AppTheme
import app.wravel.LocalTint
import app.wravel.PlainTextField
import app.wravel.ProminentFormButton
import app.wravel.WravelMark
import app.wravel.appError
import app.wravel.bold
import app.wravel.appField
import app.wravel.appFieldCornerRadius
import app.wravel.appFieldTextColor
import app.wravel.edgesStartTyping
import app.wravel.keepsInView
import app.wravel.medium
import app.wravel.semibold
import app.wravel.networking.localizedDescription
import app.wravel.plainClickable
import app.wravel.tapOutsideDismissesKeyboard
import app.wravel.white
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class Mode {
    SignIn, SignUp, ForgotPassword
}

@Composable
fun SignInView(modifier: Modifier = Modifier) {
    val auth = LocalAuthStore.current
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current

    var mode by rememberSaveable { mutableStateOf(Mode.SignIn) }
    var name by rememberSaveable { mutableStateOf("") }
    var firstName by rememberSaveable { mutableStateOf("") }
    var middleName by rememberSaveable { mutableStateOf("") }
    var lastName by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var isWorking by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    // Set once a code has been emailed: the screen asks for it instead of the form.
    var verifyingEmail by rememberSaveable { mutableStateOf<String?>(null) }
    var code by rememberSaveable { mutableStateOf("") }
    var codeSentAt by rememberSaveable { mutableLongStateOf(0L) }
    var notice by remember { mutableStateOf<String?>(null) }
    val codeFocus = remember { FocusRequester() }

    fun startVerifying(sentTo: String) {
        code = ""
        notice = null
        codeSentAt = System.currentTimeMillis()
        verifyingEmail = sentTo
    }

    fun switchMode(newMode: Mode) {
        // Sign-up opens with the keyboard down, so the whole (short) form is in view.
        if (newMode == Mode.SignUp) focusManager.clearFocus()
        mode = newMode
        errorMessage = null
        notice = null
    }

    fun submit() {
        // The keyboard's Go can submit again while the first try is still going.
        if (isWorking) return
        errorMessage = null
        notice = null
        isWorking = true
        focusManager.clearFocus()
        scope.launch {
            try {
                when (mode) {
                    Mode.ForgotPassword -> {
                        auth.requestPasswordReset(email = email)
                        notice = "If there's a Wravel account for ${email.trim()}, we've emailed it a link. " +
                            "It works for 30 minutes; open it on this phone."
                    }
                    Mode.SignIn -> auth.signIn(email = email, password = password)
                    Mode.SignUp -> startVerifying(
                        auth.signUp(
                            name = name,
                            legalName = LegalName(first = firstName, middle = middleName, last = lastName),
                            email = email,
                            password = password,
                        )
                    )
                }
            } catch (error: AuthError.EmailUnverified) {
                // Signed up earlier but never confirmed: the server just sent a new code.
                startVerifying(error.email)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                errorMessage = error.localizedDescription
            } finally {
                isWorking = false
            }
        }
    }

    fun verify() {
        val sentTo = verifyingEmail ?: return
        if (isWorking) return
        errorMessage = null
        notice = null
        isWorking = true
        scope.launch {
            try {
                // The password from the form, which stays filled in behind this step.
                auth.verifyEmail(email = sentTo, code = code, password = password)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                errorMessage = error.localizedDescription
                code = ""
                codeFocus.requestFocus()
            } finally {
                isWorking = false
            }
        }
    }

    fun resend(sentTo: String) {
        if (isWorking) return
        errorMessage = null
        notice = null
        isWorking = true
        scope.launch {
            try {
                auth.resendCode(email = sentTo)
                codeSentAt = System.currentTimeMillis()
                code = ""
                notice = "We sent a new code. Any earlier code no longer works."
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                errorMessage = error.localizedDescription
            } finally {
                isWorking = false
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color.white(0.05f))
            .systemBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .tapOutsideDismissesKeyboard()
            .padding(24.dp)
            .padding(top = 60.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Header(mode, isVerifying = verifyingEmail != null)

        val sentTo = verifyingEmail
        if (sentTo != null) {
            Verification(
                email = sentTo,
                code = code,
                onCodeChange = { new ->
                    val digits = new.filter { it in '0'..'9' }.take(codeLength)
                    code = digits
                    // A full code (typed or pasted from the email) goes straight in.
                    if (digits.length == codeLength) verify()
                },
                codeFocus = codeFocus,
                codeSentAt = codeSentAt,
                errorMessage = errorMessage,
                notice = notice,
                isWorking = isWorking,
                onVerify = ::verify,
                onResend = { resend(sentTo) },
                onChangeEmail = {
                    verifyingEmail = null
                    code = ""
                    errorMessage = null
                    notice = null
                },
            )
        } else if (mode == Mode.ForgotPassword) {
            ForgotPassword(
                email = email,
                onEmailChange = { email = it },
                errorMessage = errorMessage,
                notice = notice,
                isWorking = isWorking,
                onSubmit = ::submit,
                onBack = { switchMode(Mode.SignIn) },
            )
        } else {
            Form(
                mode = mode,
                name = name,
                onNameChange = { name = it },
                firstName = firstName,
                onFirstNameChange = { firstName = it },
                middleName = middleName,
                onMiddleNameChange = { middleName = it },
                lastName = lastName,
                onLastNameChange = { lastName = it },
                email = email,
                onEmailChange = { email = it },
                password = password,
                onPasswordChange = { password = it },
                errorMessage = errorMessage,
                isWorking = isWorking,
                onSubmit = ::submit,
                onSwitchMode = { switchMode(if (mode == Mode.SignIn) Mode.SignUp else Mode.SignIn) },
                onForgotPassword = { switchMode(Mode.ForgotPassword) },
            )
        }
    }
}

/**
 * Display and legal name (when signing up), email and password, and the button that
 * sends them.
 */
@Composable
private fun Form(
    mode: Mode,
    name: String,
    onNameChange: (String) -> Unit,
    firstName: String,
    onFirstNameChange: (String) -> Unit,
    middleName: String,
    onMiddleNameChange: (String) -> Unit,
    lastName: String,
    onLastNameChange: (String) -> Unit,
    email: String,
    onEmailChange: (String) -> Unit,
    password: String,
    onPasswordChange: (String) -> Unit,
    errorMessage: String?,
    isWorking: Boolean,
    onSubmit: () -> Unit,
    onSwitchMode: () -> Unit,
    onForgotPassword: () -> Unit,
) {
    Column {
        // Brings the gap under it, so there's none left behind while it's hidden.
        AnimatedVisibility(visible = mode == Mode.SignUp) {
            Column(Modifier.padding(bottom = fieldSpacing), verticalArrangement = Arrangement.spacedBy(fieldSpacing)) {
                AppTextField(
                    text = name,
                    onTextChange = onNameChange,
                    placeholder = "Display name",
                    textStyle = fieldStyle,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
                )
                LegalNameFields(
                    firstName = firstName,
                    onFirstNameChange = onFirstNameChange,
                    middleName = middleName,
                    onMiddleNameChange = onMiddleNameChange,
                    lastName = lastName,
                    onLastNameChange = onLastNameChange,
                    modifier = Modifier.padding(vertical = 4.dp),
                )
            }
        }
        AppTextField(
            text = email,
            onTextChange = onEmailChange,
            placeholder = "Email",
            textStyle = fieldStyle,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.None,
                autoCorrectEnabled = false,
                keyboardType = KeyboardType.Email,
                imeAction = ImeAction.Next,
            ),
        )
        PasswordField(
            text = password,
            onTextChange = onPasswordChange,
            modifier = Modifier.padding(top = fieldSpacing),
            onGo = onSubmit,
        )
        AnimatedVisibility(visible = mode == Mode.SignIn, modifier = Modifier.fillMaxWidth()) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                Text(
                    "Forgot password?",
                    style = AppFont.footnote,
                    color = LocalTint.current,
                    modifier = Modifier.padding(top = fieldSpacing).plainClickable(onClick = onForgotPassword),
                )
            }
        }
    }

    ErrorBanner(errorMessage)

    ProminentFormButton(
        title = if (mode == Mode.SignIn) "Sign In" else "Create Account",
        onClick = onSubmit,
        enabled = !isWorking,
        isWorking = isWorking,
    )

    Text(
        if (mode == Mode.SignIn) "Don't have an account? Sign up" else "Already have an account? Sign in",
        style = AppFont.footnote,
        color = LocalTint.current,
        modifier = Modifier.plainClickable(onClick = onSwitchMode),
    )
}

/**
 * First, middle and last name as on a passport, which is how bookings print them.
 * Kept apart from the display name above, in a box of their own: they're only for
 * matching forwarded bookings to this account. The label takes the left 40%, the
 * fields stack on the right 60%.
 */
@Composable
private fun LegalNameFields(
    firstName: String,
    onFirstNameChange: (String) -> Unit,
    middleName: String,
    onMiddleNameChange: (String) -> Unit,
    lastName: String,
    onLastNameChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(appFieldCornerRadius)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(Color.white(0.1f), shape)
            .border(1.dp, Color.white(0.17f), shape)
            .padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(
            modifier = Modifier.weight(0.4f).padding(start = 2.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text("Legal name (recommended)", style = AppFont.footnote.semibold)
            Text(
                "We use this to match forwarded bookings correctly to the right user.",
                style = AppFont.caption,
                color = LocalContentColor.current.copy(alpha = 0.6f),
            )
        }
        Column(Modifier.weight(0.6f), verticalArrangement = Arrangement.spacedBy(fieldSpacing)) {
            LegalNameField(firstName, onFirstNameChange, "First")
            LegalNameField(middleName, onMiddleNameChange, "Middle")
            LegalNameField(lastName, onLastNameChange, "Last")
        }
    }
}

@Composable
private fun LegalNameField(text: String, onTextChange: (String) -> Unit, placeholder: String) {
    AppTextField(
        text = text,
        onTextChange = onTextChange,
        placeholder = placeholder,
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.Words,
            autoCorrectEnabled = false,
            imeAction = ImeAction.Next,
        ),
    )
}

/** Asking for a password reset link by email. */
@Composable
private fun ForgotPassword(
    email: String,
    onEmailChange: (String) -> Unit,
    errorMessage: String?,
    notice: String?,
    isWorking: Boolean,
    onSubmit: () -> Unit,
    onBack: () -> Unit,
) {
    val secondary = LocalContentColor.current.copy(alpha = 0.6f)

    Text(
        "Enter your account's email and we'll send you a link to choose a new password.",
        style = AppFont.subheadline,
        color = secondary,
        textAlign = TextAlign.Center,
    )

    AppTextField(
        text = email,
        onTextChange = onEmailChange,
        placeholder = "Email",
        textStyle = fieldStyle,
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.None,
            autoCorrectEnabled = false,
            keyboardType = KeyboardType.Email,
            imeAction = ImeAction.Send,
        ),
        keyboardActions = KeyboardActions(onSend = { onSubmit() }),
    )

    ErrorBanner(errorMessage)

    AnimatedVisibility(visible = notice != null, enter = fadeIn(), exit = fadeOut()) {
        var shownNotice by remember { mutableStateOf("") }
        notice?.let { shownNotice = it }
        Text(shownNotice, style = AppFont.footnote, color = secondary, textAlign = TextAlign.Center)
    }

    ProminentFormButton(
        title = if (notice == null) "Email Me a Link" else "Send Another Link",
        onClick = onSubmit,
        enabled = !isWorking,
        isWorking = isWorking,
    )

    Text(
        "Back to sign in",
        style = AppFont.footnote,
        color = LocalTint.current,
        modifier = Modifier.plainClickable(onClick = onBack),
    )
}

/** Entering the code that was emailed to `email`, which finishes signing up (or in). */
@Composable
private fun Verification(
    email: String,
    code: String,
    onCodeChange: (String) -> Unit,
    codeFocus: FocusRequester,
    codeSentAt: Long,
    errorMessage: String?,
    notice: String?,
    isWorking: Boolean,
    onVerify: () -> Unit,
    onResend: () -> Unit,
    onChangeEmail: () -> Unit,
) {
    val secondary = LocalContentColor.current.copy(alpha = 0.6f)

    Column(verticalArrangement = Arrangement.spacedBy(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("We sent a 6-digit code to", style = AppFont.subheadline, color = secondary, textAlign = TextAlign.Center)
        Text(email, style = AppFont.subheadline.bold, textAlign = TextAlign.Center)
    }

    AppTextField(
        text = code,
        onTextChange = onCodeChange,
        placeholder = "6-digit code",
        modifier = Modifier.focusRequester(codeFocus),
        textStyle = codeStyle,
        keyboardOptions = KeyboardOptions(
            autoCorrectEnabled = false,
            keyboardType = KeyboardType.NumberPassword,
            imeAction = ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(onDone = { onVerify() }),
    )
    LaunchedEffect(Unit) { codeFocus.requestFocus() }

    ErrorBanner(errorMessage)

    if (notice != null) {
        Text(notice, style = AppFont.footnote, color = secondary, textAlign = TextAlign.Center)
    }

    ProminentFormButton(
        title = "Confirm Email",
        onClick = onVerify,
        enabled = !isWorking,
        isWorking = isWorking,
    )

    Column(verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        // Ticks each second until the server will send another code.
        var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
        val wait = ((codeSentAt + resendIntervalMillis - now + 999) / 1000).coerceAtLeast(0)
        LaunchedEffect(codeSentAt) {
            while (true) {
                now = System.currentTimeMillis()
                if (now >= codeSentAt + resendIntervalMillis) break
                delay(1000 - now % 1000)
            }
        }
        val canResend = wait == 0L && !isWorking
        Text(
            if (wait > 0) "Send a new code in ${wait}s" else "Send a new code",
            style = AppFont.footnote,
            color = if (canResend) LocalTint.current else secondary,
            modifier = Modifier.plainClickable(enabled = canResend, onClick = onResend),
        )
        Text(
            "Use a different email",
            style = AppFont.footnote,
            color = LocalTint.current,
            modifier = Modifier.plainClickable(onClick = onChangeEmail),
        )
    }
}

/** The error under the fields, fading and scaling in and out. */
@Composable
internal fun ErrorBanner(errorMessage: String?) {
    // Keeps the last message while it fades out, so the box doesn't empty first.
    var shownError by remember { mutableStateOf("") }
    errorMessage?.let { shownError = it }
    AnimatedVisibility(
        visible = errorMessage != null,
        enter = fadeIn(AppAnimation.steepEase(errorDuration)) +
            scaleIn(AppAnimation.steepEase(errorDuration), initialScale = 0.95f, transformOrigin = TransformOrigin(0.5f, 0f)),
        exit = fadeOut(AppAnimation.steepEase(errorDuration)) +
            scaleOut(AppAnimation.steepEase(errorDuration), targetScale = 0.95f, transformOrigin = TransformOrigin(0.5f, 0f)),
    ) {
        Text(
            shownError,
            style = AppFont.footnote,
            color = Color.appError,
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.appError.copy(alpha = 0.15f), RoundedCornerShape(appFieldCornerRadius))
                .padding(14.dp)
                .animateContentSize(AppAnimation.steepEase(errorDuration)),
        )
    }
}

@Composable
private fun Header(mode: Mode, isVerifying: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(
            modifier = Modifier.padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            WravelMark(Modifier.width(72.dp))
            Text("wravel", style = AppFont.subheadline.medium.copy(letterSpacing = 1.sp))
        }
        Text(
            when {
                isVerifying -> "Confirm your email"
                mode == Mode.SignIn -> "Where are we going next?"
                mode == Mode.SignUp -> "Create your account"
                else -> "Reset your password"
            },
            color = LocalContentColor.current.copy(alpha = 0.6f),
        )
    }
}

/**
 * The password input: a field with an eye on its trailing edge that reveals or hides
 * the text. Switching keeps the keyboard up, since it's the same field throughout.
 */
@Composable
internal fun PasswordField(
    text: String,
    onTextChange: (String) -> Unit,
    onGo: () -> Unit,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester = remember { FocusRequester() },
) {
    var isRevealed by rememberSaveable { mutableStateOf(false) }
    Box(modifier, contentAlignment = Alignment.CenterEnd) {
        PlainTextField(
            text = text,
            onTextChange = onTextChange,
            placeholder = "Password",
            // Keep the text clear of the eye on both sides so it stays centered.
            modifier = Modifier
                .fillMaxWidth()
                .keepsInView()
                .edgesStartTyping(focusRequester)
                .appField()
                .padding(horizontal = 30.dp)
                .focusRequester(focusRequester),
            textStyle = fieldStyle,
            color = appFieldTextColor,
            placeholderColor = Color.Black.copy(alpha = 0.3f),
            visualTransformation = if (isRevealed) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(
                autoCorrectEnabled = false,
                keyboardType = if (isRevealed) KeyboardType.Text else KeyboardType.Password,
                imeAction = ImeAction.Go,
            ),
            keyboardActions = KeyboardActions(onGo = { onGo() }),
        )
        Box(
            modifier = Modifier
                .padding(end = 2.dp)
                .size(44.dp)
                .plainClickable { isRevealed = !isRevealed },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (isRevealed) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                contentDescription = if (isRevealed) "Hide password" else "Show password",
                tint = Color.Black.copy(alpha = 0.45f),
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

private val fieldStyle = AppFont.body.copy(textAlign = TextAlign.Center)

/** The code field: bigger, with digits of even width. */
private val codeStyle = AppFont.title3.copy(textAlign = TextAlign.Center, fontFeatureSettings = "tnum")

/** How many digits the emailed code has. */
private const val codeLength = 6

/** How long the server waits before it will send another code. */
private const val resendIntervalMillis = 60_000L

/** The gap between one field and the next. */
private val fieldSpacing = 12.dp

/** How long the error box takes to appear or go. */
private const val errorDuration = 0.4

@Preview
@Composable
private fun SignInViewPreview() {
    AppTheme { SignInView() }
}
