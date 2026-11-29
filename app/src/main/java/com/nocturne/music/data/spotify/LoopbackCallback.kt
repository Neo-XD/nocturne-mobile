package com.nocturne.music.data.spotify

import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException

private const val CALLBACK_PATH = "/callback"
private const val REQUEST_READ_TIMEOUT_MS = 5_000

data class CallbackPage(val successHtml: String, val failureHtml: String)

fun awaitCallback(
    server: ServerSocket,
    expectedState: String,
    page: CallbackPage,
    requestReadTimeoutMs: Int = REQUEST_READ_TIMEOUT_MS,
): SpotifyCallback {
    while (true) {
        server.accept().use { socket ->
            socket.soTimeout = requestReadTimeoutMs
            val target = try {
                readRequestTarget(socket)
            } catch (_: SocketTimeoutException) {
                // Speculative browser preconnects can hold a socket open without sending a request.
                continue
            } ?: continue
            if (target.substringBefore('?') != CALLBACK_PATH) {
                writeHttpResponse(socket.getOutputStream(), "404 Not Found", "text/plain; charset=utf-8", "")
                continue
            }
            val result = parseCallback(target, expectedState)
            val html = if (result is SpotifyCallback.Code) page.successHtml else page.failureHtml
            writeHttpResponse(socket.getOutputStream(), "200 OK", "text/html; charset=utf-8", html)
            return result
        }
    }
}

private fun readRequestTarget(socket: Socket): String? {
    // Do not close the reader directly because closing it would close the socket before writing the response.
    val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.US_ASCII))
    val requestLine = reader.readLine() ?: return null
    val parts = requestLine.split(' ')
    if (parts.size < 2 || parts[0] != "GET") return ""
    return parts[1]
}

private fun writeHttpResponse(
    output: OutputStream,
    status: String,
    contentType: String,
    body: String,
) {
    val bodyBytes = body.toByteArray(Charsets.UTF_8)
    val headers = buildString {
        append("HTTP/1.1 ").append(status).append("\r\n")
        append("Content-Type: ").append(contentType).append("\r\n")
        append("Content-Length: ").append(bodyBytes.size).append("\r\n")
        append("Connection: close\r\n")
        append("\r\n")
    }
    output.write(headers.toByteArray(Charsets.US_ASCII))
    output.write(bodyBytes)
    output.flush()
}
