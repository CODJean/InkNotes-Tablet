package com.inknotes.tablet.auth

import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.Locale

/**
 * Pure-JVM OAuth 2.0 PKCE (RFC 7636) and authorize/callback URL helpers
 * for Google Installed-App OAuth and Notion OAuth 2.0.
 *
 * Intentionally avoids Android-only APIs (`android.net.Uri`) so all logic
 * runs directly in JVM unit tests.
 */
object OAuthPkceHelper {
    const val NOTION_LOOPBACK_PORT = 18923
    const val NOTION_LOOPBACK_PATH = "/notion-callback"
    const val NOTION_LOOPBACK_REDIRECT_URI = "http://localhost:$NOTION_LOOPBACK_PORT$NOTION_LOOPBACK_PATH"
    const val GOOGLE_LOOPBACK_PATH = "/oauth2callback"

    private const val GOOGLE_AUTH_ENDPOINT = "https://accounts.google.com/o/oauth2/v2/auth"
    private const val NOTION_AUTH_ENDPOINT = "https://api.notion.com/v1/oauth/authorize"

    private const val SCOPE_DRIVE_FILE = "https://www.googleapis.com/auth/drive.file"
    private const val SCOPE_GEMINI_AI = "https://www.googleapis.com/auth/generative-language"

    private val secureRandom = SecureRandom()

    fun generateCodeVerifier(): String {
        val bytes = ByteArray(32)
        secureRandom.nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    fun computeS256Challenge(codeVerifier: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(codeVerifier.toByteArray(StandardCharsets.US_ASCII))
        return Base64.getUrlEncoder().withoutPadding().encodeToString(digest)
    }

    fun generateState(): String {
        val bytes = ByteArray(18)
        secureRandom.nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    fun buildGoogleAuthorizeUrl(
        clientId: String,
        redirectUri: String,
        state: String,
        codeChallenge: String,
        includeAiScope: Boolean,
        loginHint: String = ""
    ): String {
        val cleanClientId = clientId.trim()
        require(cleanClientId.isNotEmpty()) { "Introduce el OAuth Client ID de Google." }
        val scopes = buildList {
            add("openid")
            add("email")
            add("profile")
            add(SCOPE_DRIVE_FILE)
            if (includeAiScope) add(SCOPE_GEMINI_AI)
        }.joinToString(" ")

        val params = buildList {
            add("client_id" to cleanClientId)
            add("redirect_uri" to redirectUri)
            add("response_type" to "code")
            add("scope" to scopes)
            add("state" to state)
            add("code_challenge" to codeChallenge)
            add("code_challenge_method" to "S256")
            add("access_type" to "offline")
            add("prompt" to "consent")
            val hint = loginHint.trim()
            if (hint.isNotEmpty()) add("login_hint" to hint)
        }
        return "$GOOGLE_AUTH_ENDPOINT?${encodeQueryParams(params)}"
    }

    fun buildNotionAuthorizeUrl(
        clientId: String,
        redirectUri: String = NOTION_LOOPBACK_REDIRECT_URI,
        state: String
    ): String {
        val cleanClientId = clientId.trim()
        require(cleanClientId.isNotEmpty()) { "Introduce el OAuth Client ID de Notion." }
        val params = listOf(
            "client_id" to cleanClientId,
            "response_type" to "code",
            "owner" to "user",
            "redirect_uri" to redirectUri,
            "state" to state
        )
        return "$NOTION_AUTH_ENDPOINT?${encodeQueryParams(params)}"
    }

    fun parseCallbackQuery(callbackUri: String, expectedState: String): String {
        val parsed = runCatching { URI(callbackUri) }.getOrElse {
            throw IllegalStateException("La URL de respuesta OAuth no es válida.")
        }
        val query = parsed.rawQuery.orEmpty()
        val params = decodeQueryParams(query)

        val error = params["error"].orEmpty()
        if (error.isNotBlank()) {
            val friendly = when (error.lowercase(Locale.ROOT)) {
                "access_denied" -> "Autorización cancelada por el usuario."
                "invalid_client" -> "Client ID o Client Secret inválido. Revisa la configuración OAuth."
                "redirect_uri_mismatch" -> "La URI de redirección no coincide con la registrada en la consola OAuth."
                else -> "Error OAuth: $error"
            }
            throw IllegalStateException(friendly)
        }

        val state = params["state"].orEmpty()
        if (expectedState.isNotEmpty() && state != expectedState) {
            throw SecurityException("Validación de seguridad OAuth fallida (state no coincide).")
        }

        val code = params["code"].orEmpty().trim()
        if (code.isEmpty()) {
            throw IllegalStateException("No se recibió el código de autorización OAuth.")
        }
        return code
    }

    fun deriveDisplayNameFromEmail(email: String): String {
        val local = email.substringBefore("@").trim()
        if (local.isEmpty()) return "Cuenta Google"
        return local
            .split('.', '_', '-', '+')
            .filter { it.isNotBlank() }
            .joinToString(" ") { part ->
                part.replaceFirstChar { ch -> ch.titlecase(Locale.ROOT) }
            }
            .ifBlank { local }
    }

    private fun encodeQueryParams(params: List<Pair<String, String>>): String =
        params.joinToString("&") { (k, v) ->
            "${urlEncode(k)}=${urlEncode(v)}"
        }

    private fun decodeQueryParams(rawQuery: String): Map<String, String> {
        if (rawQuery.isBlank()) return emptyMap()
        val map = LinkedHashMap<String, String>()
        for (pair in rawQuery.split("&")) {
            if (pair.isBlank()) continue
            val idx = pair.indexOf('=')
            val key = if (idx >= 0) pair.substring(0, idx) else pair
            val value = if (idx >= 0) pair.substring(idx + 1) else ""
            map[urlDecode(key)] = urlDecode(value)
        }
        return map
    }

    private fun urlEncode(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8.name()).replace("+", "%20")

    private fun urlDecode(value: String): String =
        URLDecoder.decode(value, StandardCharsets.UTF_8.name())
}
