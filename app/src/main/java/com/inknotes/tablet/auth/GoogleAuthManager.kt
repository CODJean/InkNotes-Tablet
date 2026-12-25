package com.inknotes.tablet.auth

import android.content.Context
import android.content.Intent
import android.content.IntentSender
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInAccount
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import com.inknotes.tablet.data.AppSettings
import com.inknotes.tablet.security.DeviceSecurityAuditor
import com.inknotes.tablet.security.NetworkGuard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.Request
import org.json.JSONObject

data class GoogleOAuthSession(
    val accessToken: String,
    val refreshToken: String,
    val expiresAtEpochMs: Long,
    val email: String,
    val displayName: String
)

sealed interface AuthorizationOutcome {
    data class ImmediateToken(val accessToken: String) : AuthorizationOutcome
    data class NeedsConsent(val intentSender: IntentSender) : AuthorizationOutcome
    data class Error(val messageEs: String, val isOAuthConfigMissing: Boolean = false, val sha1: String = "") : AuthorizationOutcome
}

/**
 * Unified Google Sign-In & least-privilege OAuth authorization for BOTH:
 * - **Google Drive (`drive.file`)**: can only read/write files created by InkNotes, never unrelated user files.
 * - **Gemini AI (`generative-language`)**: lets signed-in users summarize PDFs directly without manual API keys.
 */
object GoogleAuthManager {
    val SCOPE_DRIVE_FILE = Scope("https://www.googleapis.com/auth/drive.file")
    val SCOPE_GEMINI_AI = Scope("https://www.googleapis.com/auth/generative-language")

    private val httpClient = NetworkGuard.buildHardenedHttpClient(connectTimeoutSec = 15, readTimeoutSec = 20)

    fun buildSignInOptions(includeAiScope: Boolean = true): GoogleSignInOptions {
        val builder = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestEmail()
            .requestProfile()
            .requestScopes(
                SCOPE_DRIVE_FILE,
                *(if (includeAiScope) arrayOf(SCOPE_GEMINI_AI) else emptyArray())
            )
        return builder.build()
    }

    fun buildSignInIntent(context: Context, includeAiScope: Boolean = true): Intent {
        return GoogleSignIn.getClient(context, buildSignInOptions(includeAiScope)).signInIntent
    }

    fun lastSignedInAccount(context: Context): GoogleSignInAccount? =
        runCatching { GoogleSignIn.getLastSignedInAccount(context) }.getOrNull()

    fun requestedScopes(includeAiScope: Boolean): List<Scope> = buildList {
        add(SCOPE_DRIVE_FILE)
        if (includeAiScope) add(SCOPE_GEMINI_AI)
    }

    suspend fun authorizeScopes(
        context: Context,
        includeAiScope: Boolean = true
    ): AuthorizationOutcome = withContext(Dispatchers.IO) {
        val sha1 = DeviceSecurityAuditor.computeApkSha1Fingerprint(context)
        try {
            val request = AuthorizationRequest.Builder()
                .setRequestedScopes(requestedScopes(includeAiScope))
                .build()
            val result = Identity.getAuthorizationClient(context)
                .authorize(request)
                .await()
            val pending = result.pendingIntent
            val token = result.accessToken
            when {
                result.hasResolution() && pending != null ->
                    AuthorizationOutcome.NeedsConsent(pending.intentSender)
                !token.isNullOrBlank() ->
                    AuthorizationOutcome.ImmediateToken(token)
                else ->
                    AuthorizationOutcome.Error("Google no devolvió un token de acceso válido. Inténtalo de nuevo.")
            }
        } catch (ex: ApiException) {
            when (ex.statusCode) {
                10 -> AuthorizationOutcome.Error(
                    messageEs = "Falta registrar el cliente OAuth Android en Google Cloud Console (paquete \"${context.packageName}\" y SHA-1: $sha1). Mientras tanto puedes usar la Carpeta Directa de Google Drive o una API Key opcional.",
                    isOAuthConfigMissing = true,
                    sha1 = sha1
                )
                12501 -> AuthorizationOutcome.Error("Inicio de sesión cancelado.")
                else -> AuthorizationOutcome.Error("Error de autenticación de Google (código ${ex.statusCode}).")
            }
        } catch (ex: Exception) {
            AuthorizationOutcome.Error("No se pudo autorizar la cuenta Google: ${ex.message}")
        }
    }

    /**
     * Exchanges an RFC 8252 PKCE authorization code from the external system browser
     * at `https://oauth2.googleapis.com/token` and fetches basic user profile metadata.
     */
    suspend fun exchangePkceCode(
        clientId: String,
        clientSecret: String,
        code: String,
        codeVerifier: String,
        redirectUri: String
    ): GoogleOAuthSession = withContext(Dispatchers.IO) {
        val form = FormBody.Builder()
            .add("client_id", clientId.trim())
            .add("code", code.trim())
            .add("code_verifier", codeVerifier)
            .add("grant_type", "authorization_code")
            .add("redirect_uri", redirectUri)
            .apply {
                val sec = clientSecret.trim()
                if (sec.isNotEmpty()) add("client_secret", sec)
            }
            .build()

        val req = Request.Builder()
            .url("https://oauth2.googleapis.com/token")
            .post(form)
            .build()

        val tokenObj = httpClient.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                val detail = runCatching {
                    val obj = JSONObject(raw)
                    obj.optString("error_description").ifBlank { obj.optString("error") }
                }.getOrNull().orEmpty()
                throw IllegalStateException(
                    "Google rechazó el intercambio OAuth (${resp.code}). ${detail.ifBlank { "Revisa el Client ID/Secret." }}"
                )
            }
            JSONObject(raw)
        }

        val accessToken = tokenObj.optString("access_token")
        require(accessToken.isNotBlank()) { "Google no devolvió un access_token válido." }
        val refreshToken = tokenObj.optString("refresh_token", "")
        val expiresInSec = tokenObj.optLong("expires_in", 3600L).coerceAtLeast(60L)
        val expiresAtMs = System.currentTimeMillis() + expiresInSec * 1000L

        var email = ""
        var displayName = ""
        runCatching {
            val infoReq = Request.Builder()
                .url("https://www.googleapis.com/oauth2/v3/userinfo")
                .header("Authorization", "Bearer $accessToken")
                .get()
                .build()
            httpClient.newCall(infoReq).execute().use { resp ->
                if (resp.isSuccessful) {
                    val info = JSONObject(resp.body?.string().orEmpty())
                    email = info.optString("email", "")
                    displayName = info.optString("name", "")
                }
            }
        }

        GoogleOAuthSession(
            accessToken = accessToken,
            refreshToken = refreshToken,
            expiresAtEpochMs = expiresAtMs,
            email = email,
            displayName = displayName.ifBlank { OAuthPkceHelper.deriveDisplayNameFromEmail(email) }
        )
    }

    suspend fun refreshOAuthToken(
        clientId: String,
        clientSecret: String,
        refreshToken: String
    ): Pair<String, Long> = withContext(Dispatchers.IO) {
        val form = FormBody.Builder()
            .add("client_id", clientId.trim())
            .add("refresh_token", refreshToken.trim())
            .add("grant_type", "refresh_token")
            .apply {
                val sec = clientSecret.trim()
                if (sec.isNotEmpty()) add("client_secret", sec)
            }
            .build()

        val req = Request.Builder()
            .url("https://oauth2.googleapis.com/token")
            .post(form)
            .build()

        httpClient.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException("Tu sesión OAuth de Google expiró (${resp.code}). Vuelve a iniciar sesión.")
            }
            val obj = JSONObject(raw)
            val newToken = obj.optString("access_token")
            require(newToken.isNotBlank()) { "Google no devolvió un nuevo token al renovar." }
            val expiresInSec = obj.optLong("expires_in", 3600L).coerceAtLeast(60L)
            newToken to (System.currentTimeMillis() + expiresInSec * 1000L)
        }
    }

    /**
     * Silently resolves a fresh OAuth access token via Play Services OR PKCE refresh_token,
     * invoking [onTokenRefreshed] when a new token is minted so it can be persisted securely.
     */
    suspend fun getValidAccessToken(
        context: Context,
        settings: AppSettings,
        includeAiScope: Boolean,
        onTokenRefreshed: ((String, Long) -> Unit)? = null
    ): String? {
        if (settings.googleAuthMode == "PLAY_SERVICES" && lastSignedInAccount(context) != null) {
            when (val res = authorizeScopes(context, includeAiScope)) {
                is AuthorizationOutcome.ImmediateToken -> return res.accessToken
                else -> Unit
            }
        }
        if (settings.googleOAuthRefreshToken.isNotBlank() && settings.driveOAuthClientId.isNotBlank()) {
            val cached = settings.driveOAuthAccessToken.trim()
            if (cached.isNotBlank() && System.currentTimeMillis() + 60_000L < settings.googleOAuthExpiresAtMs) {
                return cached
            }
            val refreshed = runCatching {
                refreshOAuthToken(
                    clientId = settings.driveOAuthClientId,
                    clientSecret = settings.driveOAuthClientSecret,
                    refreshToken = settings.googleOAuthRefreshToken
                )
            }.getOrNull()
            if (refreshed != null) {
                onTokenRefreshed?.invoke(refreshed.first, refreshed.second)
                return refreshed.first
            }
        }
        return settings.driveOAuthAccessToken.trim().takeIf { it.isNotBlank() }
    }

    /**
     * Revokes the current OAuth token via POST body (never URL query params) and clears Play Services session.
     */
    suspend fun signOutAndRevoke(context: Context, currentToken: String?) = withContext(Dispatchers.IO) {
        if (!currentToken.isNullOrBlank()) {
            runCatching {
                val form = FormBody.Builder().add("token", currentToken.trim()).build()
                val req = Request.Builder()
                    .url("https://oauth2.googleapis.com/revoke")
                    .post(form)
                    .build()
                httpClient.newCall(req).execute().close()
            }
        }
        runCatching {
            val client = GoogleSignIn.getClient(context, buildSignInOptions(includeAiScope = true))
            client.revokeAccess().await()
        }
        runCatching {
            val client = GoogleSignIn.getClient(context, buildSignInOptions(includeAiScope = true))
            client.signOut().await()
        }
    }
}
