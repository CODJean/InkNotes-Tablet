package com.inknotes.tablet.auth

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.BindException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.SocketTimeoutException
import java.nio.charset.StandardCharsets

/**
 * Strictly loopback-bound (`127.0.0.1`) ephemeral HTTP listener for RFC 8252
 * OAuth 2.0 redirects from the external system browser.
 */
object LocalOAuthLoopbackServer {

    @Volatile
    private var activeServerSocket: ServerSocket? = null

    fun cancelActive() {
        val current = activeServerSocket
        activeServerSocket = null
        runCatching { current?.close() }
    }

    class BoundLoopback(
        val port: Int,
        val path: String,
        val useLocalhostHostName: Boolean,
        private val serverSocket: ServerSocket
    ) {
        val redirectUri: String =
            "http://${if (useLocalhostHostName) "localhost" else "127.0.0.1"}:$port$path"

        suspend fun awaitCallbackUri(timeoutMs: Long = 180_000L): String = withContext(Dispatchers.IO) {
            val deadlineMs = System.currentTimeMillis() + timeoutMs
            var resultUri: String? = null
            try {
                while (resultUri == null) {
                    val remaining = (deadlineMs - System.currentTimeMillis()).coerceAtLeast(1_000L)
                    serverSocket.soTimeout = remaining.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()

                    val client = try {
                        serverSocket.accept()
                    } catch (e: SocketTimeoutException) {
                        throw IllegalStateException("Tiempo de espera agotado al esperar el inicio de sesión en el navegador.")
                    }

                    var matchedTarget: String? = null
                    client.use { socket ->
                        socket.soTimeout = 10_000
                        val reader = BufferedReader(InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8))
                        val requestLine = reader.readLine().orEmpty()
                        // Consume HTTP headers without loading body
                        while (true) {
                            val line = reader.readLine() ?: break
                            if (line.isEmpty()) break
                        }

                        val parts = requestLine.split(" ")
                        val requestTarget = parts.getOrNull(1).orEmpty()
                        val reqPath = requestTarget.substringBefore("?")

                        when {
                            reqPath == "/favicon.ico" -> {
                                val resp = "HTTP/1.1 204 No Content\r\nConnection: close\r\n\r\n"
                                socket.getOutputStream().write(resp.toByteArray(StandardCharsets.UTF_8))
                                socket.getOutputStream().flush()
                            }
                            reqPath.startsWith(path) -> {
                                matchedTarget = requestTarget
                                writeConfirmationHtml(socket)
                            }
                            else -> {
                                val body = "InkNotes OAuth listener activo.".toByteArray(StandardCharsets.UTF_8)
                                val resp = "HTTP/1.1 404 Not Found\r\nContent-Type: text/plain; charset=utf-8\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n"
                                socket.getOutputStream().write(resp.toByteArray(StandardCharsets.UTF_8))
                                socket.getOutputStream().write(body)
                                socket.getOutputStream().flush()
                            }
                        }
                    }

                    val target = matchedTarget
                    if (target != null) {
                        val host = if (useLocalhostHostName) "localhost" else "127.0.0.1"
                        resultUri = "http://$host:$port$target"
                    }
                }
            } finally {
                if (activeServerSocket === serverSocket) {
                    activeServerSocket = null
                }
                runCatching { serverSocket.close() }
            }
            resultUri ?: throw IllegalStateException("No se recibió respuesta del navegador.")
        }

        fun close() {
            if (activeServerSocket === serverSocket) {
                activeServerSocket = null
            }
            runCatching { serverSocket.close() }
        }

        private fun writeConfirmationHtml(socket: java.net.Socket) {
            val html = """
                <!DOCTYPE html>
                <html lang="es">
                <head>
                  <meta charset="utf-8" />
                  <meta name="viewport" content="width=device-width, initial-scale=1" />
                  <title>InkNotes — Sesión conectada</title>
                  <style>
                    body { font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif; background: #0f172a; color: #f8fafc; display: flex; align-items: center; justify-content: center; min-height: 100vh; margin: 0; padding: 24px; }
                    .card { background: #1e293b; border-radius: 20px; padding: 32px; max-width: 420px; text-align: center; box-shadow: 0 20px 50px rgba(0,0,0,0.45); }
                    .check { font-size: 46px; margin-bottom: 12px; }
                    h1 { font-size: 22px; margin: 0 0 8px; }
                    p { font-size: 14px; color: #cbd5e1; line-height: 1.5; margin: 0 0 20px; }
                    a { display: inline-block; background: #4f46e5; color: #fff; text-decoration: none; font-weight: 600; padding: 12px 24px; border-radius: 12px; }
                  </style>
                </head>
                <body>
                  <div class="card">
                    <div class="check">✅</div>
                    <h1>¡Sesión conectada con InkNotes!</h1>
                    <p>Ya puedes cerrar esta pestaña o volver a la aplicación.</p>
                    <a href="inknotes://auth-complete">Volver a InkNotes</a>
                  </div>
                  <script>setTimeout(function(){ window.location.href = "inknotes://auth-complete"; }, 450);</script>
                </body>
                </html>
            """.trimIndent().toByteArray(StandardCharsets.UTF_8)

            val headers = buildString {
                append("HTTP/1.1 200 OK\r\n")
                append("Content-Type: text/html; charset=utf-8\r\n")
                append("Content-Length: ${html.size}\r\n")
                append("Cache-Control: no-store\r\n")
                append("Connection: close\r\n\r\n")
            }.toByteArray(StandardCharsets.UTF_8)

            val out = socket.getOutputStream()
            out.write(headers)
            out.write(html)
            out.flush()
        }
    }

    fun bind(
        preferredPort: Int = 0,
        path: String,
        useLocalhostHostName: Boolean = false
    ): BoundLoopback {
        cancelActive()
        val loopback = InetAddress.getByName("127.0.0.1")
        val socket = ServerSocket().apply { reuseAddress = true }
        try {
            socket.bind(InetSocketAddress(loopback, preferredPort), 4)
        } catch (e: BindException) {
            runCatching { socket.close() }
            if (preferredPort > 0) {
                throw IllegalStateException(
                    "El puerto local $preferredPort está ocupado temporalmente. Cierra otras ventanas de inicio de sesión o usa la ventana integrada."
                )
            }
            throw e
        }
        activeServerSocket = socket
        return BoundLoopback(
            port = socket.localPort,
            path = path,
            useLocalhostHostName = useLocalhostHostName,
            serverSocket = socket
        )
    }
}
