//
//  LegalNameTests.kt
//  wravelTests
//

package app.wravel.auth

import app.wravel.AccountAPI
import app.wravel.networking.APIClient
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LegalNameTests {
    @Test
    fun trimsEachPart() {
        assertEquals(LegalName(first = "Ana", middle = "María", last = "López"), LegalName(" Ana ", "\tMaría", "López  "))
    }

    @Test
    fun blankPartsBecomeNull() {
        val name = LegalName(first = "Suharto", middle = "   ", last = "")
        assertEquals("Suharto", name.first)
        assertNull(name.middle)
        assertNull(name.last)
    }

    @Test
    fun registerSendsTheLegalNameInSnakeCase() {
        val request = AuthAPI.RegisterRequest(
            email = "a@example.com",
            password = "password1",
            displayName = "Ana",
            firstName = "Ana",
            middleName = "María",
            lastName = "López",
        )
        val body = APIClient.json.encodeToJsonElement(request).jsonObject
        assertEquals(JsonPrimitive("Ana"), body["first_name"])
        assertEquals(JsonPrimitive("María"), body["middle_name"])
        assertEquals(JsonPrimitive("López"), body["last_name"])
    }

    @Test
    fun registerLeavesOutMissingParts() {
        val legalName = LegalName(first = "Ana")
        val request = AuthAPI.RegisterRequest(
            email = "a@example.com",
            password = "password1",
            displayName = "Ana",
            firstName = legalName.first,
            middleName = legalName.middle,
            lastName = legalName.last,
        )
        val body: JsonObject = APIClient.json.encodeToJsonElement(request).jsonObject
        assertEquals(setOf("email", "password", "display_name", "first_name"), body.keys)
    }

    @Test
    fun userReadsTheLegalNameBack() {
        val user = APIClient.json.decodeFromString<User>(
            """{"id":"u1","email":"a@example.com","display_name":"Ana","created_at":"2026-01-01T00:00:00Z",""" +
                """"first_name":"Ana","middle_name":null,"last_name":"López"}"""
        )
        assertEquals("Ana", user.firstName)
        assertNull(user.middleName)
        assertEquals("López", user.lastName)
    }

    @Test
    fun profileUpdateSendsBlankPartsAsEmptyToClearThem() {
        val draft = NameDraft(displayName = "Ana", firstName = " Ana ", middleName = "  ", lastName = "")
        val body = APIClient.json.encodeToJsonElement(
            AccountAPI.ProfileUpdate(
                displayName = "Ana",
                firstName = draft.legalName.first.orEmpty(),
                middleName = draft.legalName.middle.orEmpty(),
                lastName = draft.legalName.last.orEmpty(),
            )
        ).jsonObject
        assertEquals(
            mapOf(
                "display_name" to JsonPrimitive("Ana"),
                "first_name" to JsonPrimitive("Ana"),
                "middle_name" to JsonPrimitive(""),
                "last_name" to JsonPrimitive(""),
            ),
            body.toMap(),
        )
    }

    @Test
    fun draftStartsFromTheAccountWithMissingPartsBlank() {
        val user = User(
            id = "u1",
            email = "a@example.com",
            displayName = "Ana",
            createdAt = java.time.Instant.EPOCH,
            lastName = "López",
        )
        assertEquals(NameDraft(displayName = "Ana", lastName = "López"), NameDraft.of(user))
    }
}
