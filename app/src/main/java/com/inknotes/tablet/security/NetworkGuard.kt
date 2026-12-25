package com.inknotes.tablet.security

import okhttp3.ConnectionSpec
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * Hardened networking policy to protect user tokens and note contents:
 * - Strict HTTPS-only (`cleartext` rejected at OkHttp interceptor level + Android NSC).
 * - Host allowlist (`generativelanguage.googleapis.com`, `www.googleapis.com`,
 *   `oauth2.googleapis.com`, `api.notion.com`).
 * - Blocks sensitive credentials (`key`, `access_token`, `client_secret`, `token`) in URL query strings.
 * - Disables HTTP redirects to prevent leaking `Authorization` / `x-goog-api-key` headers.
 * - Enforces `ConnectionSpec.MODERN_TLS` (TLS 1.2 / 1.3 strong ciphers only).
 */
object NetworkGuard {
    val ALLOWED_API_HOSTS = setOf(
        "generativelanguage.googleapis.com",
        "www.googleapis.com",
        "oauth2.googleapis.com",
        "api.notion.com"
    )

    private val FORBIDDEN_QUERY_SECRETS = setOf(
        "key",
        "access_token",
        "client_secret",
        "api_key",
        "token"
    )

    fun validateHttpsEndpoint(url: String): HttpUrl {
        val parsed = url.toHttpUrlOrNull()
            ?: throw SecurityException("URL inválida bloqueada por NetworkGuard.")
        if (!parsed.isHttps) {
            throw SecurityException("Conexión insegura (HTTP) bloqueada: se requiere HTTPS.")
        }
        val host = parsed.host.lowercase()
        if (host !in ALLOWED_API_HOSTS) {
            throw SecurityException("Dominio externo no autorizado bloqueado: $host")
        }
        for (name in parsed.queryParameterNames) {
            if (name.lowercase() in FORBIDDEN_QUERY_SECRETS) {
                throw SecurityException("Se bloqueó credencial expuesta en URL (?$name=). Usa encabezados HTTP.")
            }
        }
        return parsed
    }

    private val securityInterceptor = Interceptor { chain ->
        val req = chain.request()
        validateHttpsEndpoint(req.url.toString())
        chain.proceed(req)
    }

    fun buildHardenedHttpClient(
        connectTimeoutSec: Long = 20,
        readTimeoutSec: Long = 90,
        writeTimeoutSec: Long = 90
    ): OkHttpClient = OkHttpClient.Builder()
        .connectionSpecs(listOf(ConnectionSpec.MODERN_TLS))
        .followRedirects(false)
        .followSslRedirects(false)
        .addInterceptor(securityInterceptor)
        .connectTimeout(connectTimeoutSec, TimeUnit.SECONDS)
        .readTimeout(readTimeoutSec, TimeUnit.SECONDS)
        .writeTimeout(writeTimeoutSec, TimeUnit.SECONDS)
        .build()
}
