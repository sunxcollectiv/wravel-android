//
//  AuthStore.kt
//  wravel
//

@file:UseSerializers(InstantSerializer::class)

package app.wravel.auth

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import app.wravel.AccountAPI
import app.wravel.WravelApp
import app.wravel.PushNotifications
import app.wravel.networking.APIClient
import app.wravel.networking.APIError
import app.wravel.networking.InstantSerializer
import app.wravel.networking.Keychain
import app.wravel.networking.ResponseCache
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import kotlinx.serialization.encodeToString
import java.time.Instant

/**
 * `UserRead` from the backend. JSON snake_case keys map to these camelCase
 * properties automatically.
 */
@Serializable
data class User(
    val id: String,
    val email: String,
    val displayName: String,
    val avatarUrl: String? = null,
    val createdAt: Instant,
    /**
     * The legal name, which only the account itself sees. Used to match imported
     * bookings to this person; empty parts are null.
     */
    val firstName: String? = null,
    val middleName: String? = null,
    val lastName: String? = null,
)

/**
 * A legal name as on a passport, split the way bookings print it. Every part is
 * optional (some passports have no surname); blank parts become null.
 */
class LegalName(first: String? = null, middle: String? = null, last: String? = null) {
    val first: String? = clean(first)
    val middle: String? = clean(middle)
    val last: String? = clean(last)

    override fun equals(other: Any?) =
        other is LegalName && first == other.first && middle == other.middle && last == other.last

    override fun hashCode() = listOf(first, middle, last).hashCode()

    override fun toString() = "LegalName(first=$first, middle=$middle, last=$last)"

    private companion object {
        fun clean(part: String?): String? = part?.trimWhitespaces()?.takeIf { it.isNotEmpty() }
    }
}

sealed class AuthError(message: String) : Exception(message) {
    class MissingFields : AuthError("Please fill in all fields.")
    class InvalidEmail : AuthError("Please enter a valid email address.")
    class PasswordTooShort : AuthError("Password must be at least 8 characters.")
    class MissingCode : AuthError("Enter the 6-digit code from the email.")
    class MissingDisplayName : AuthError("Enter a display name.")

    /**
     * The password was right but the email isn't confirmed yet. The server has emailed
     * a new code to `email`, so the next step is entering it.
     */
    class EmailUnverified(val email: String) : AuthError("Confirm your email to sign in.")
}

/**
 * Holds the signed-in user and decides which screen the app shows.
 *
 * The auth token lives in the `Keychain`; the user profile is cached in the app's
 * preferences so the app can show the main screen immediately on launch, then
 * refreshes it from `/me` in the background.
 */
class AuthStore(private val api: APIClient = APIClient.shared) {
    var currentUser by mutableStateOf<User?>(null)
        private set

    val isSignedIn: Boolean get() = currentUser != null

    /**
     * Counts the sessions started while the app is open. A password reset signs in
     * afresh even when someone is already signed in here, and the screens under it
     * start over on the new session.
     */
    var sessionNumber by mutableIntStateOf(0)
        private set

    private val userKey = "auth.currentUser"

    init {
        val token = Keychain.string(tokenKey)
        val user = WravelApp.defaults.getString(userKey, null)?.let {
            try {
                APIClient.json.decodeFromString<User>(it)
            } catch (_: Exception) {
                null
            }
        }
        if (token != null && user != null) {
            api.token = token
            currentUser = user
        }
    }

    /**
     * Throws `AuthError.EmailUnverified` when the account hasn't confirmed its email
     * yet; the server has sent a new code, so go on to `verifyEmail`.
     */
    suspend fun signIn(email: String, password: String) {
        val validEmail = validate(email, password)
        val session = try {
            api.send<AuthAPI.Session>(AuthAPI.login(email = validEmail, password = password))
        } catch (error: APIError.Server) {
            // Login's only 403: right password, email not verified yet.
            if (error.status == 403) throw AuthError.EmailUnverified(validEmail)
            throw error
        }
        save(session)
    }

    /**
     * Creates the account and has the server email a code to confirm the address.
     * Doesn't sign in: that's `verifyEmail` with the code. Returns the email the code
     * went to.
     */
    suspend fun signUp(name: String, legalName: LegalName, email: String, password: String): String {
        val trimmedName = name.trimWhitespaces()
        if (trimmedName.isEmpty()) throw AuthError.MissingFields()
        val validEmail = validate(email, password)
        val sent = api.send<AuthAPI.VerificationSent>(
            AuthAPI.register(email = validEmail, password = password, displayName = trimmedName, legalName = legalName)
        )
        return sent.email
    }

    /**
     * Confirms `email` with the code it was sent and the password it was registered
     * (or just signed in) with, which signs in.
     */
    suspend fun verifyEmail(email: String, code: String, password: String) {
        val digits = code.filter { it in '0'..'9' }
        if (digits.isEmpty()) throw AuthError.MissingCode()
        val session = api.send<AuthAPI.Session>(
            AuthAPI.verifyEmail(email = email, code = digits, password = password)
        )
        save(session)
    }

    /**
     * Has the server email a link for choosing a new password. It answers the same
     * whether or not the email has an account, so this can't tell which do.
     */
    suspend fun requestPasswordReset(email: String) {
        val trimmed = email.trimWhitespaces().lowercase()
        if (trimmed.isEmpty()) throw AuthError.MissingFields()
        if (!trimmed.contains("@") || !trimmed.contains(".")) throw AuthError.InvalidEmail()
        api.sendIgnoringResponse(AuthAPI.forgotPassword(email = trimmed))
    }

    /**
     * Sets a new password with the token from a reset link, which signs in as that
     * account. The server signs out every other device, and drops this one's push
     * registration too, so the screens after it register again.
     */
    suspend fun resetPassword(token: String, newPassword: String) {
        if (newPassword.isEmpty()) throw AuthError.MissingFields()
        if (newPassword.length < 8) throw AuthError.PasswordTooShort()
        val session = api.send<AuthAPI.Session>(AuthAPI.resetPassword(token = token, password = newPassword))
        // The link may be for a different account than the one signed in here; that
        // account's saved trips mustn't show for this one.
        val user = currentUser
        if (user != null && user.id != session.user.id) ResponseCache.shared.removeAll()
        save(session)
    }

    /**
     * Asks for a new code. The server sends at most one a minute, and answers the same
     * whether or not it sent one.
     */
    suspend fun resendCode(email: String) {
        api.sendIgnoringResponse(AuthAPI.resendCode(email = email))
    }

    fun signOut() {
        // Tell the server to stop pushing here and end the session, but sign out
        // locally regardless of the result. `clear()` drops the shared client's token
        // right away, so these go through a client that keeps it.
        api.token?.let { token ->
            val client = APIClient()
            client.token = token
            WravelApp.scope.launch {
                PushNotifications.shared.unregister(client)
                try {
                    client.sendIgnoringResponse(AuthAPI.logout)
                } catch (_: APIError) {
                    // Signed out here either way; the session just runs out on the server.
                }
            }
        }
        clear()
    }

    /**
     * Deletes the account after the server checks `password`, then signs out here.
     * The server ends every session and drops the push devices with the account, so
     * there's nothing to tell it on the way out.
     */
    suspend fun deleteAccount(password: String) {
        api.sendIgnoringResponse(AccountAPI.delete(password = password))
        clear()
    }

    /**
     * Saves the display name and legal name from the Profile page. The display name
     * can't be blank; blank parts of the legal name are cleared.
     */
    suspend fun updateProfile(names: NameDraft) {
        val displayName = names.displayName.trimWhitespaces()
        if (displayName.isEmpty()) throw AuthError.MissingDisplayName()
        setUser(api.send<User>(AccountAPI.updateProfile(displayName = displayName, legalName = names.legalName)))
    }

    /** Re-fetches the user so profile changes show up, and signs out if the token is no longer valid. */
    suspend fun refreshUser() {
        if (!isSignedIn) return
        val token = api.token
        try {
            val user = api.send<User>(AuthAPI.me)
            // Unless the user signed out (or in again) while this was in flight.
            if (api.token == token) setUser(user)
        } catch (_: APIError.Unauthorized) {
            if (api.token == token) clear()
        } catch (_: APIError) {
            // Offline or server hiccup: keep the cached user.
        }
    }

    private fun validate(email: String, password: String): String {
        val trimmed = email.trimWhitespaces().lowercase()
        if (trimmed.isEmpty() || password.isEmpty()) throw AuthError.MissingFields()
        if (!trimmed.contains("@") || !trimmed.contains(".")) throw AuthError.InvalidEmail()
        if (password.length < 8) throw AuthError.PasswordTooShort()
        return trimmed
    }

    private fun save(session: AuthAPI.Session) {
        api.token = session.token
        Keychain.set(session.token, tokenKey)
        setUser(session.user)
        sessionNumber++
    }

    private fun clear() {
        api.token = null
        Keychain.set(null, tokenKey)
        // Saved trips belong to this user; the next one to sign in starts fresh.
        ResponseCache.shared.removeAll()
        setUser(null)
    }

    private fun setUser(user: User?) {
        currentUser = user
        val editor = WravelApp.defaults.edit()
        if (user != null) {
            editor.putString(userKey, APIClient.cacheJson.encodeToString(user))
        } else {
            editor.remove(userKey)
        }
        editor.apply()
    }

    companion object {
        /** Where the auth token is kept in the `Keychain`. */
        const val tokenKey = "auth.token"
    }
}

/** Without the spaces and tabs at either end, like Swift's `trimmingCharacters(in: .whitespaces)`. */
private fun String.trimWhitespaces(): String =
    trim { it == '\t' || Character.getType(it) == Character.SPACE_SEPARATOR.toInt() }

/** The app's `AuthStore`, provided at the root by `MainActivity`. */
val LocalAuthStore = staticCompositionLocalOf<AuthStore> { error("No AuthStore provided") }
