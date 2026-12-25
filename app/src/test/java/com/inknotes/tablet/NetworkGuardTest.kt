package com.inknotes.tablet

import com.inknotes.tablet.security.NetworkGuard
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkGuardTest {

    @Test
    fun allowsOnlyAuthorizedHttpsHostsWithoutUrlSecrets() {
        val ok1 = NetworkGuard.validateHttpsEndpoint("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent")
        val ok2 = NetworkGuard.validateHttpsEndpoint("https://api.notion.com/v1/pages")
        val ok3 = NetworkGuard.validateHttpsEndpoint("https://www.googleapis.com/drive/v3/files")
        assertTrue(ok1.isHttps && ok2.isHttps && ok3.isHttps)
    }

    @Test(expected = SecurityException::class)
    fun blocksCleartextHttp() {
        NetworkGuard.validateHttpsEndpoint("http://api.notion.com/v1/pages")
    }

    @Test(expected = SecurityException::class)
    fun blocksUntrustedExternalHost() {
        NetworkGuard.validateHttpsEndpoint("https://evil.example.com/steal-notes")
    }

    @Test(expected = SecurityException::class)
    fun blocksApiKeyLeakInUrlQueryString() {
        NetworkGuard.validateHttpsEndpoint("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=SECRET123")
    }
}
