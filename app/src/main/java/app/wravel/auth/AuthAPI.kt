//
//  AuthAPI.kt
//  wravel
//

@file:UseSerializers(InstantSerializer::class)

package app.wravel.auth

import app.wravel.networking.Endpoint
import app.wravel.networking.HTTPMethod
import app.wravel.networking.InstantSerializer
import app.wravel.networking.jsonBody
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import java.time.Instant

/**
 * Request and response shapes for the backend's auth endpoints.
 *
 *     POST /auth/login         { email, password }                    -> TokenRead
 *                                                                       (403 if the email isn't verified yet; a new code is sent)
 *     POST /auth/register      { email, password, display_name,       -> VerificationSent (202, a code is emailed)
 *                                first_name?, middle_name?, last_name?, ... }
 *     POST /auth/verify-email  { email, code, password }              -> TokenRead
 *     POST /auth/resend-code   { email }                              -> 204 (no body)
 *     POST /auth/forgot-password  { email }                           -> 204 (emails a reset link if there's an account)
 *     POST /auth/reset-password   { token, password }                 -> TokenRead
 *     POST /auth/logout                                               -> 204 (no body)
 *     GET  /users/me                                                  -> UserRead
 */
object AuthAPI {
    /** `Credentials`: body for `POST /auth/login`. */
    @Serializable
    data class LoginRequest(val email: String, val password: String)

    /** `UserCreate`: body for `POST /auth/register`. */
    @Serializable
    data class RegisterRequest(
        val email: String,
        val password: String,
        val displayName: String,
        /** The legal name, as on a passport; each part optional and left out when blank. */
        val firstName: String? = null,
        val middleName: String? = null,
        val lastName: String? = null,
        val avatarUrl: String? = null,
    )

    /**
     * `EmailVerificationRequest`: body for `POST /auth/verify-email`. The password is
     * the one registered with: registering an unverified email again replaces it, so
     * the code alone can't hand the account to whoever registered last.
     */
    @Serializable
    data class VerifyEmailRequest(val email: String, val code: String, val password: String)

    /** `ResendCodeRequest`: body for `POST /auth/resend-code`. */
    @Serializable
    data class ResendCodeRequest(val email: String)

    /** `ForgotPasswordRequest`: body for `POST /auth/forgot-password`. */
    @Serializable
    data class ForgotPasswordRequest(val email: String)

    /**
     * `PasswordResetRequest`: body for `POST /auth/reset-password`. `token` comes from
     * the emailed link (see `PasswordResetLink`).
     */
    @Serializable
    data class ResetPasswordRequest(val token: String, val password: String)

    /** `TokenRead`: returned by login, verify-email and reset-password. */
    @Serializable
    data class Session(val token: String, val expiresAt: Instant, val user: User)

    /** `VerificationSent`: returned by register: a code is on its way to `email`. */
    @Serializable
    data class VerificationSent(val email: String, val expiresAt: Instant)

    fun login(email: String, password: String) = Endpoint(
        path = "/auth/login",
        method = HTTPMethod.POST,
        body = jsonBody(LoginRequest(email = email, password = password)),
        requiresAuth = false,
    )

    fun register(
        email: String,
        password: String,
        displayName: String,
        legalName: LegalName = LegalName(),
        avatarUrl: String? = null,
    ) = Endpoint(
        path = "/auth/register",
        method = HTTPMethod.POST,
        body = jsonBody(
            RegisterRequest(
                email = email,
                password = password,
                displayName = displayName,
                firstName = legalName.first,
                middleName = legalName.middle,
                lastName = legalName.last,
                avatarUrl = avatarUrl,
            )
        ),
        requiresAuth = false,
    )

    fun verifyEmail(email: String, code: String, password: String) = Endpoint(
        path = "/auth/verify-email",
        method = HTTPMethod.POST,
        body = jsonBody(VerifyEmailRequest(email = email, code = code, password = password)),
        requiresAuth = false,
    )

    fun resendCode(email: String) = Endpoint(
        path = "/auth/resend-code",
        method = HTTPMethod.POST,
        body = jsonBody(ResendCodeRequest(email = email)),
        requiresAuth = false,
    )

    fun forgotPassword(email: String) = Endpoint(
        path = "/auth/forgot-password",
        method = HTTPMethod.POST,
        body = jsonBody(ForgotPasswordRequest(email = email)),
        requiresAuth = false,
    )

    fun resetPassword(token: String, password: String) = Endpoint(
        path = "/auth/reset-password",
        method = HTTPMethod.POST,
        body = jsonBody(ResetPasswordRequest(token = token, password = password)),
        requiresAuth = false,
    )

    val logout = Endpoint(path = "/auth/logout", method = HTTPMethod.POST)

    val me = Endpoint(path = "/users/me")
}
