//
//  AccountAPI.kt
//  wravel
//

package app.wravel

import app.wravel.auth.LegalName
import app.wravel.networking.Endpoint
import app.wravel.networking.HTTPMethod
import app.wravel.networking.jsonBody
import kotlinx.serialization.Serializable

/**
 * The signed-in user's account: its profile, whether it can be deleted, and what
 * deleting it does.
 */
object AccountAPI {
    /**
     * `UserUpdate`: body for `PATCH /users/me`. Every field is sent, so the account ends
     * up exactly as edited; "" clears a part of the legal name.
     */
    @Serializable
    data class ProfileUpdate(
        val displayName: String,
        val firstName: String,
        val middleName: String,
        val lastName: String,
    )

    /** Saves the display name and legal name; returns the account as it is now. */
    fun updateProfile(displayName: String, legalName: LegalName) = Endpoint(
        path = "/users/me",
        method = HTTPMethod.PATCH,
        body = jsonBody(
            ProfileUpdate(
                displayName = displayName,
                firstName = legalName.first.orEmpty(),
                middleName = legalName.middle.orEmpty(),
                lastName = legalName.last.orEmpty(),
            )
        ),
    )

    /**
     * `AccountDeletionEligibility`: what deleting the account would do, for the delete
     * account page.
     */
    @Serializable
    data class DeletionEligibility(
        /** False while any trip is blocking. */
        val canDelete: Boolean,
        /** Forfeited with the account: credits aren't cashed out. */
        val creditsBalanceCents: Int,
        /** Owned trips that must be handed off, emptied or deleted first. */
        val blockingTrips: List<BlockingTrip> = emptyList(),
        /**
         * Owned trips with nobody else on them, or only guests without an account,
         * which are deleted with the account.
         */
        val tripsToDelete: List<DeletedTrip> = emptyList(),
        /**
         * Trips they're on but don't own, which they stay on as a guest without an
         * account: the email and any name the organizer gave them.
         */
        val tripsAsGuest: List<TripRef> = emptyList(),
    )

    /** `TripRef`: a trip named in the eligibility check. */
    @Serializable
    data class TripRef(
        val id: String,
        override val title: String,
        /** "yyyy-MM-dd", as on `Trip`. */
        override val startDate: String,
        override val endDate: String,
    ) : DatedTrip

    /** `BlockingTrip`: an owned trip that stops the account from being deleted, and why. */
    @Serializable
    data class BlockingTrip(
        val id: String,
        override val title: String,
        override val startDate: String,
        override val endDate: String,
        /**
         * Why it blocks. A string rather than an enum, so a reason added on the server
         * later still decodes and shows its `message`.
         */
        val reason: String,
        /** The same as `reason`, written for a person. */
        val message: String,
        /**
         * For `RegisteredMembers`: the others on the trip with an account, who it can
         * be handed to. Organizers first, then in roster order.
         */
        val registeredMembers: List<TripMember> = emptyList(),
    ) : DatedTrip {
        /** The reasons this app knows how to show; anything else falls back to `message`. */
        enum class Reason(val rawValue: String) {
            /** Someone else with a Wravel account is on the trip. */
            RegisteredMembers("registered_members"),
        }

        val knownReason: Reason? get() = Reason.entries.firstOrNull { it.rawValue == reason }
    }

    /** `DeletedTrip`: an owned trip that goes with the account. */
    @Serializable
    data class DeletedTrip(
        val id: String,
        override val title: String,
        override val startDate: String,
        override val endDate: String,
        /** Others on it without an account, who lose the plan with it. */
        val guests: List<TripMember> = emptyList(),
    ) : DatedTrip

    val deletionEligibility = Endpoint(path = "/users/me/deletion-eligibility")

    /** `AccountDeletionRequest`: the password, checked again before anything goes. */
    @Serializable
    data class DeletionRequest(val password: String)

    /**
     * Deletes the account for good. 401 for a wrong password; 409 while a trip still
     * blocks it (the eligibility check says which).
     */
    fun delete(password: String) = Endpoint(
        path = "/users/me",
        method = HTTPMethod.DELETE,
        body = jsonBody(DeletionRequest(password = password)),
        checksPassword = true,
    )
}
