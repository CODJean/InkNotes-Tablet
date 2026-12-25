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
import com.inknotes.tablet.security.DeviceSecurityAuditor
import com.inknotes.tablet.security.NetworkGuard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.Request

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
     * Silently resolves a fresh OAuth access token for Drive or Gemini calls,
     * falling back to a manually entered token if Google Sign-In is unavailable.
     */
    suspend fun getValidAccessToken(
        context: Context,
        fallbackStoredToken: String,
        includeAiScope: Boolean
    ): String? {
        val signedIn = lastSignedInAccount(context)
        if (signedIn != null) {
            when (val res = authorizeScopes(context, includeAiScope)) {
                is AuthorizationOutcome.ImmediateToken -> return res.accessToken
                else -> Unit
            }
        }
        return fallbackStoredToken.trim().takeIf { it.isNotBlank() }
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
