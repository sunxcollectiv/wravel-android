//
//  PasswordResetLinkTests.kt
//  wravelTests
//

package app.wravel.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PasswordResetLinkTests {
    @Test
    fun readsTheTokenFromAnAppLink() {
        assertEquals(PasswordResetLink("abc-123_X"), PasswordResetLink.from("https://api.wravel.app/reset-password#token=abc-123_X"))
    }

    @Test
    fun readsTheTokenFromTheDevServer() {
        assertEquals(PasswordResetLink("abc"), PasswordResetLink.from("http://10.0.2.2:4830/reset-password#token=abc"))
    }

    @Test
    fun readsTheTokenFromTheAppScheme() {
        assertEquals(PasswordResetLink("abc"), PasswordResetLink.from("wravel://reset-password#token=abc"))
        assertEquals(PasswordResetLink("abc"), PasswordResetLink.from("WRAVEL://reset-password#token=abc"))
    }

    @Test
    fun decodesTheToken() {
        assertEquals(PasswordResetLink("a+b/c="), PasswordResetLink.from("wravel://reset-password#token=a%2Bb%2Fc%3D"))
    }

    @Test
    fun findsTheTokenAmongOtherFragmentParts() {
        assertEquals(PasswordResetLink("abc"), PasswordResetLink.from("wravel://reset-password#from=email&token=abc"))
    }

    @Test
    fun ignoresLinksWithoutAToken() {
        assertNull(PasswordResetLink.from("https://api.wravel.app/reset-password"))
        assertNull(PasswordResetLink.from("https://api.wravel.app/reset-password#token="))
        assertNull(PasswordResetLink.from("wravel://reset-password#code=abc"))
        // In the query, the browser would have sent it to the server; the server never links that way.
        assertNull(PasswordResetLink.from("https://api.wravel.app/reset-password?token=abc"))
    }

    @Test
    fun ignoresOtherLinks() {
        assertNull(PasswordResetLink.from("https://api.wravel.app/trips#token=abc"))
        assertNull(PasswordResetLink.from("wravel://trips#token=abc"))
        assertNull(PasswordResetLink.from("ftp://api.wravel.app/reset-password#token=abc"))
        assertNull(PasswordResetLink.from("not a url"))
    }
}
