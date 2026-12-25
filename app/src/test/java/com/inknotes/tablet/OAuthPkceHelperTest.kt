package com.inknotes.tablet

import com.inknotes.tablet.auth.OAuthPkceHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OAuthPkceHelperTest {

    @Test
    fun matchesRfc7636AppendixBChallengeVector() {
        val verifier = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"
        val challenge = OAuthPkceHelper.computeS256Challenge(verifier)
        assertEquals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM", challenge)
    }

    @Test
    fun buildsGoogleAndNotionAuthorizeUrlsProperly() {
        val googleUrl = OAuthPkceHelper.buildGoogleAuthorizeUrl(
            clientId = "12345.apps.googleusercontent.com",
            redirectUri = "http://127.0.0.1:45678/oauth2callback",
            state = "st_abc",
            codeChallenge = "ch_xyz",
            includeAiScope = true,
            loginHint = "alumno@gmail.com"
        )
        assertTrue(googleUrl.startsWith("https://accounts.google.com/o/oauth2/v2/auth?"))
        assertTrue(googleUrl.contains("code_challenge_method=S256"))
        assertTrue(googleUrl.contains("code_challenge=ch_xyz"))
        assertTrue(googleUrl.contains("state=st_abc"))
        assertTrue(googleUrl.contains("drive.file"))
        assertTrue(googleUrl.contains("generative-language"))
        assertTrue(googleUrl.contains("access_type=offline"))
        assertTrue(googleUrl.contains("login_hint=alumno%40gmail.com"))

        val notionUrl = OAuthPkceHelper.buildNotionAuthorizeUrl(
            clientId = "notion-client-id-123",
            state = "nstate_789"
        )
        assertTrue(notionUrl.startsWith("https://api.notion.com/v1/oauth/authorize?"))
        assertTrue(notionUrl.contains("client_id=notion-client-id-123"))
        assertTrue(notionUrl.contains("response_type=code"))
        assertTrue(notionUrl.contains("owner=user"))
        assertTrue(notionUrl.contains("state=nstate_789"))
        assertTrue(notionUrl.contains("http%3A%2F%2Flocalhost%3A18923%2Fnotion-callback"))
    }

    @Test
    fun parsesValidCallbackCode() {
        val code = OAuthPkceHelper.parseCallbackQuery(
            callbackUri = "http://localhost:18923/notion-callback?code=abc%2F123&state=expected_state",
            expectedState = "expected_state"
        )
        assertEquals("abc/123", code)
    }

    @Test(expected = SecurityException::class)
    fun rejectsCsrfStateMismatch() {
        OAuthPkceHelper.parseCallbackQuery(
            callbackUri = "http://localhost:18923/notion-callback?code=valid_code&state=wrong_state",
            expectedState = "expected_state"
        )
    }

    @Test
    fun surfacesFriendlySpanishMessageOnAccessDenied() {
        val error = runCatching {
            OAuthPkceHelper.parseCallbackQuery(
                callbackUri = "http://127.0.0.1:45678/oauth2callback?error=access_denied&state=s1",
                expectedState = "s1"
            )
        }.exceptionOrNull()
        assertTrue(error is IllegalStateException)
        assertTrue(error?.message.orEmpty().contains("cancelada", ignoreCase = true))
    }

    @Test
    fun derivesReadableDisplayNameFromEmail() {
        assertEquals("Juan Perez", OAuthPkceHelper.deriveDisplayNameFromEmail("juan.perez@gmail.com"))
    }
}
