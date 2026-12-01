package com.nocturne.music.data.listentogether.limusic

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.websocket.WebSockets
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterIsInstance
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
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The client over a real socket: server fallback, and a room created through the session. */
class ListenTogetherClientTest {
    private val server = MockWebServer()
    private val received = LinkedBlockingQueue<String>()
    private val http = HttpClient(OkHttp) { install(WebSockets) }

    @BeforeTest
    fun start() {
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
                            webSocket.send(
                                """{"type":"room_created","room_code":"ABCD1234","user_id":"u1","session_token":"tok",""" +
                                    """"state":{"room_code":"ABCD1234","host_id":"u1","users":[],"current_track":null,""" +
                                    """"is_playing":false,"position_ms":0,"last_update_ms":0,"volume":1.0,"queue":[]}}""",
                            )
                        }
                    }

                    override fun onOpen(webSocket: WebSocket, response: Response) = Unit
                },
            ),
        )
        server.start()
    }

    @AfterTest
    fun stop() {
        http.close()
        server.shutdown()
    }

    private fun client(urls: List<String>) =
        ListenTogetherClient(
            http = http,
            serverUrls = { urls },
            elapsedRealtime = { System.nanoTime() / 1_000_000 },
            appVisible = MutableStateFlow(true),
            hasNetwork = MutableStateFlow(true),
            // Never emits, like a device that stays on one network; an empty flow would end every wait at once.
            networkChanges = MutableSharedFlow(),
        )

    @Test
    fun fallsBackToTheNextServerAndPinsIt() =
        runBlocking {
            // Port 1 refuses: the first address fails and the client moves to the second.
            val dead = "ws://127.0.0.1:1/ws"
            val live = server.url("/ws").toString().replaceFirst("http", "ws")
            val client = client(listOf(dead, live))
            client.connect()
            val connected = withTimeout(15_000) { client.events.filterIsInstance<ListenTogetherEvent.Connected>().first() }
            assertEquals(live, connected.serverUrl)
            assertEquals(live, client.activeServerUrl)
            client.release()
        }

    @Test
    fun aCreatedRoomReachesTheSessionState() =
        runBlocking {
            val live = server.url("/ws").toString().replaceFirst("http", "ws")
            val session = ListenTogetherSession(client(listOf(live)))
            session.connect()
            withTimeout(10_000) { session.state.first { it.isConnected } }
            session.createRoom("Nyx")
            val state = withTimeout(10_000) { session.state.filter { it.inRoom }.first() }
            assertEquals("ABCD1234", state.roomCode)
            assertTrue(state.isHost)
            assertEquals("Nyx", state.members.single().username)
            // The keepalive can go out before the create, so pings are skipped.
            val sent = generateSequence { received.poll(5, TimeUnit.SECONDS) }.first { !it.contains("\"ping\"") }
            assertEquals("""{"type":"create_room","username":"Nyx"}""", sent)
            session.release()
        }
}
