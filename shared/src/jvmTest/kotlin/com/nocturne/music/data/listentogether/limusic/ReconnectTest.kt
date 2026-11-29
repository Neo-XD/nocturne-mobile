package com.nocturne.music.data.listentogether.limusic

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.websocket.WebSockets
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A dropped socket comes back into the same room through `reconnect`, or loses it on `session_expired`. */
class ReconnectTest {
    private val server = MockWebServer()
    private val received = LinkedBlockingQueue<String>()
    private val http = HttpClient(OkHttp) { install(WebSockets) }
    private val sockets = LinkedBlockingQueue<WebSocket>()

    @AfterTest
    fun stop() {
        // MockWebServer waits for every socket it upgraded, and the resumed one is still open.
        sockets.forEach { it.close(1000, null) }
        http.close()
        server.shutdown()
    }

    /** First socket creates a room and is then cut; the second answers the resume with [answer]. */
    private fun relay(answer: String) {
        server.enqueue(
            MockResponse().withWebSocketUpgrade(
                object : WebSocketListener() {
                    // Answer the client's close, or the socket stays half-closed and shutdown() waits on it.
                    override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                        webSocket.close(code, null)
                    }

                    override fun onMessage(webSocket: WebSocket, text: String) {
                        received.add(text)
                        if (text.contains("\"create_room\"")) {
                            webSocket.send(ROOM_CREATED)
                            webSocket.close(1001, "network gone")
                        }
                    }
                },
            ),
        )
        server.enqueue(
            MockResponse().withWebSocketUpgrade(
                object : WebSocketListener() {
                    // Answer the client's close, or the socket stays half-closed and shutdown() waits on it.
                    override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                        webSocket.close(code, null)
                    }

                    override fun onMessage(webSocket: WebSocket, text: String) {
                        received.add(text)
                        if (text.contains("\"reconnect\"")) webSocket.send(answer)
                    }

                    override fun onOpen(webSocket: WebSocket, response: Response) {
                        sockets.add(webSocket)
                    }
                },
            ),
        )
        server.start()
    }

    private fun session(): ListenTogetherSession {
        val url = server.url("/ws").toString().replaceFirst("http", "ws")
        val client =
            ListenTogetherClient(
                http = http,
                serverUrls = { listOf(url) },
                elapsedRealtime = { System.nanoTime() / 1_000_000 },
                appVisible = MutableStateFlow(true),
                hasNetwork = MutableStateFlow(true),
                networkChanges = MutableSharedFlow(),
            )
        return ListenTogetherSession(client)
    }

    private fun receivedUntil(type: String): String {
        while (true) {
            val frame = received.poll(10, TimeUnit.SECONDS) ?: error("no $type frame")
            if (frame.contains("\"$type\"")) return frame
        }
    }

    @Test
    fun aDroppedHostResumesTheSameRoom() =
        runBlocking {
            relay(
                """{"type":"reconnected","user_id":"u1","is_host":true,"state":{"room_code":"ABCD1234","host_id":"u1",""" +
                    """"users":[{"user_id":"u1","username":"Nyx","is_host":true,"is_connected":true},""" +
                    """{"user_id":"u2","username":"Eos","is_host":false,"is_connected":false}],""" +
                    """"current_track":null,"is_playing":false,"position_ms":0,"last_update_ms":0,"volume":1.0,"queue":[]}}""",
            )
            val session = session()
            session.connect()
            withTimeout(10_000) { session.state.first { it.isConnected } }
            session.createRoom("Nyx")
            assertEquals("""{"type":"reconnect","session_token":"tok"}""", receivedUntil("reconnect"))
            val back = withTimeout(10_000) { session.state.first { it.isConnected && it.members.size == 2 } }
            assertEquals("ABCD1234", back.roomCode)
            assertTrue(back.isHost)
            assertFalse(back.members.single { it.userId == "u2" }.isConnected)
            session.release()
        }

    @Test
    fun anExpiredSessionLeavesTheRoom() =
        runBlocking {
            relay("""{"type":"error","code":"session_expired","message":"Your session has expired."}""")
            val session = session()
            session.connect()
            withTimeout(10_000) { session.state.first { it.isConnected } }
            session.createRoom("Nyx")
            receivedUntil("reconnect")
            val gone = withTimeout(10_000) { session.state.first { it.error != null } }
            assertNull(gone.roomCode)
            assertEquals("Your session has expired.", gone.error)
            session.release()
        }

    @Test
    fun resumingKeepsWhoIsStillWaiting() {
        val before =
            ListenTogetherState(
                roomCode = "ABCD1234",
                isHost = true,
                joinRequests = listOf(PendingJoin("u3", "Hemera")),
            )
        val after = before.resumed(ReconnectedPayload(roomCode = "ABCD1234", userId = "u1", isHost = true))
        assertEquals(before.joinRequests, after.joinRequests)
        assertEquals("u1", after.selfUserId)
    }

    private companion object {
        const val ROOM_CREATED =
            """{"type":"room_created","room_code":"ABCD1234","user_id":"u1","session_token":"tok",""" +
                """"state":{"room_code":"ABCD1234","host_id":"u1","users":[],"current_track":null,""" +
                """"is_playing":false,"position_ms":0,"last_update_ms":0,"volume":1.0,"queue":[]}}"""
    }
}
