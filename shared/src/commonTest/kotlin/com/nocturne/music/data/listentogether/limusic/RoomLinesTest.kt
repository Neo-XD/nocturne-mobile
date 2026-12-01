package com.nocturne.music.data.listentogether.limusic

import kotlin.test.Test
import kotlin.test.assertEquals

/** Client room frames, byte for byte as `ClientMessage` in limusic's crates/listen-protocol serializes them. */
class RoomLinesTest {
    private val codec = MessageCodec()
    private val track = TrackInfo(id = "dQw4w9WgXcQ", title = "x", artist = "y", duration = 1000, thumbnail = "t")

    @Test
    fun roomControlLines() {
        assertEquals("""{"type":"create_room","username":"nyx"}""", codec.encode(MessageTypes.CREATE_ROOM, CreateRoomPayload("nyx")))
        assertEquals(
            """{"type":"join_room","room_code":"ABC123","username":"nyx"}""",
            codec.encode(MessageTypes.JOIN_ROOM, JoinRoomPayload("ABC123", "nyx")),
        )
        assertEquals("""{"type":"reconnect","session_token":"tok"}""", codec.encode(MessageTypes.RECONNECT, ReconnectPayload("tok")))
        assertEquals("""{"type":"approve_join","user_id":"u2"}""", codec.encode(MessageTypes.APPROVE_JOIN, ApproveJoinPayload("u2")))
        assertEquals("""{"type":"reject_join","user_id":"u2"}""", codec.encode(MessageTypes.REJECT_JOIN, RejectJoinPayload("u2")))
        assertEquals("""{"type":"kick_user","user_id":"u2"}""", codec.encode(MessageTypes.KICK_USER, KickUserPayload("u2")))
        assertEquals("""{"type":"transfer_host","user_id":"u2"}""", codec.encode(MessageTypes.TRANSFER_HOST, TransferHostPayload("u2")))
        assertEquals("""{"type":"request_sync"}""", codec.encode(MessageTypes.REQUEST_SYNC, null))
    }

    @Test
    fun suggestionLines() {
        assertEquals(
            """{"type":"suggest","track":{"id":"dQw4w9WgXcQ","title":"x","artist":"y","thumbnail":"t","duration_ms":1000}}""",
            codec.encode(MessageTypes.SUGGEST_TRACK, SuggestTrackPayload(track)),
        )
        assertEquals("""{"type":"approve_suggestion","id":"s1"}""", codec.encode(MessageTypes.APPROVE_SUGGESTION, ApproveSuggestionPayload("s1")))
        assertEquals("""{"type":"reject_suggestion","id":"s1"}""", codec.encode(MessageTypes.REJECT_SUGGESTION, RejectSuggestionPayload("s1")))
    }

    @Test
    fun playbackLinesFollowPlaybackFieldOrder() {
        // Rust `Playback`: kind, position_ms, server_time_ms, track?, queue?, playing, volume.
        assertEquals(
            """{"type":"playback","kind":"play","position_ms":1500,"server_time_ms":0,"playing":true,"volume":0.0}""",
            codec.encode(MessageTypes.PLAYBACK_ACTION, PlaybackActionPayload(action = PlaybackActions.PLAY, position = 1500)),
        )
        assertEquals(
            """{"type":"playback","kind":"pause","position_ms":1500,"server_time_ms":0,"playing":false,"volume":0.0}""",
            codec.encode(MessageTypes.PLAYBACK_ACTION, PlaybackActionPayload(action = PlaybackActions.PAUSE, position = 1500)),
        )
        assertEquals(
            """{"type":"playback","kind":"sync_queue","position_ms":0,"server_time_ms":0,""" +
                """"queue":[{"id":"dQw4w9WgXcQ","title":"x","artist":"y","thumbnail":"t","duration_ms":1000}],"playing":false,"volume":0.0}""",
            codec.encode(MessageTypes.PLAYBACK_ACTION, PlaybackActionPayload(action = PlaybackActions.SYNC_QUEUE, queue = listOf(track))),
        )
    }

    @Test
    fun aTrackWithoutAThumbnailFromRustDecodes() {
        // serde writes `"thumbnail":null` for None; the codec reads it as blank.
        val (_, payload) =
            codec.decode(
                """{"type":"suggestion_approved","id":"s1"}""",
            )!!
        assertEquals(SuggestionApprovedPayload("s1"), payload)
        val (_, sync) =
            codec.decode(
                """{"type":"sync_playback","kind":"play","position_ms":5,"server_time_ms":9,""" +
                    """"track":{"id":"a","title":"t","artist":"r","thumbnail":null,"duration_ms":0},"playing":true,"volume":1.0}""",
            )!!
        assertEquals("", (sync as PlaybackActionPayload).trackInfo?.thumbnail)
        assertEquals(9L, sync.capturedAtServerTime)
    }
}
