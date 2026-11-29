package com.nocturne.music

import com.nocturne.music.data.spotify.CallbackPage
import com.nocturne.music.data.spotify.SpotifyCallback
import com.nocturne.music.data.spotify.awaitCallback
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.Callable
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class LoopbackCallbackTest {

    private lateinit var server: ServerSocket
    private lateinit var executor: ExecutorService
    private val page = CallbackPage(
        successHtml = "<html><body>signed in</body></html>",
        failureHtml = "<html><body>sign in failed</body></html>",
    )

    @Before
    fun setUp() {
        server = ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))
        executor = Executors.newSingleThreadExecutor()
    }

    @After
    fun tearDown() {
        server.close()
        executor.shutdownNow()
    }

    @Test
    fun awaitCallback_ignoresNonCallbackPathsAndReturnsCode() {
        val future: Future<SpotifyCallback> = executor.submit(
            Callable { awaitCallback(server, "fake-state", page) },
        )

        val faviconResponse = sendRequest("GET /favicon.ico HTTP/1.1\r\nHost: x\r\n\r\n")
        assertTrue(faviconResponse.startsWith("HTTP/1.1 404"))

        val callbackResponse = sendRequest(
            "GET /callback?code=fake-code&state=fake-state HTTP/1.1\r\nHost: x\r\n\r\n",
        )
        assertTrue(callbackResponse.startsWith("HTTP/1.1 200"))
        assertTrue(callbackResponse.contains(page.successHtml))
        assertEquals(SpotifyCallback.Code("fake-code"), future.get())
    }

    @Test
    fun awaitCallback_returnsInvalidAndFailureHtmlOnWrongState() {
        val future: Future<SpotifyCallback> = executor.submit(
            Callable { awaitCallback(server, "fake-state", page) },
        )

        val response = sendRequest(
            "GET /callback?code=fake-code&state=wrong-state HTTP/1.1\r\nHost: x\r\n\r\n",
        )
        assertTrue(response.startsWith("HTTP/1.1 200"))
        assertTrue(response.contains(page.failureHtml))
        assertTrue(future.get() is SpotifyCallback.Invalid)
    }

    @Test
    fun awaitCallback_throwsSocketTimeoutWhenNoClientConnects() {
        server.soTimeout = 200
        assertThrows(SocketTimeoutException::class.java) {
            awaitCallback(server, "fake-state", page)
        }
    }

    @Test
    fun awaitCallback_skipsSilentConnectionAndServesCallback() {
        val future: Future<SpotifyCallback> = executor.submit(
            Callable { awaitCallback(server, "fake-state", page, requestReadTimeoutMs = 200) },
        )

        val silent = Socket(InetAddress.getByName("127.0.0.1"), server.localPort)
        try {
            val response = sendRequest(
                "GET /callback?code=fake-code&state=fake-state HTTP/1.1\r\nHost: x\r\n\r\n",
            )
            assertTrue(response.startsWith("HTTP/1.1 200"))
            assertTrue(response.contains(page.successHtml))
            assertEquals(SpotifyCallback.Code("fake-code"), future.get())
        } finally {
            silent.close()
        }
    }

    private fun sendRequest(rawRequest: String): String =
        Socket(InetAddress.getByName("127.0.0.1"), server.localPort).use { client ->
            client.getOutputStream().write(rawRequest.toByteArray(Charsets.US_ASCII))
            client.getOutputStream().flush()
            BufferedReader(InputStreamReader(client.getInputStream(), Charsets.UTF_8)).readText()
        }
}
