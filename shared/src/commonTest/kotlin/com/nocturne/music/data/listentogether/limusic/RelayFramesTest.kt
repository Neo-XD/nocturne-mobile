// Server frames captured from upstream limusic sync-server @843dda1c by plans/audits/relaytest/relay_test.py.
package com.nocturne.music.data.listentogether.limusic

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/** Every server message type the relay actually sent decodes to its model type with a payload. */
class RelayFramesTest {
    private val codec = MessageCodec()

    private val frames = mapOf(
        MessageTypes.ROOM_CREATED to """{"type":"room_created","room_code":"LR3RH0DW","user_id":"user_1795886459980947100_33","session_token":"fd6fe58d860d69f685fe2db0b809d6d4","state":{"room_code":"LR3RH0DW","host_id":"user_1795886459980947100_33","users":[{"user_id":"user_1795886459980947100_33","username":"Host","is_host":true,"is_connected":true}],"current_track":null,"is_playing":false,"position_ms":0,"last_update_ms":0,"volume":1.0,"queue":[]}}""",
        MessageTypes.JOIN_REQUEST to """{"type":"join_request","user_id":"user_1795886459983586800_3192","username":"Guest1"}""",
        MessageTypes.JOIN_APPROVED to """{"type":"join_approved","user_id":"user_1795886459983586800_3192","session_token":"1f12f94339299936e1f2326314059221","state":{"room_code":"LR3RH0DW","host_id":"user_1795886459980947100_33","users":[{"user_id":"user_1795886459980947100_33","username":"Host","is_host":true,"is_connected":true},{"user_id":"user_1795886459983586800_3192","username":"Guest1","is_host":false,"is_connected":true}],"current_track":null,"is_playing":false,"position_ms":0,"last_update_ms":1795886459983,"volume":1.0,"queue":[]}}""",
        MessageTypes.JOIN_REJECTED to """{"type":"join_rejected","reason":"The host declined your request."}""",
        MessageTypes.USER_JOINED to """{"type":"user_joined","user":{"user_id":"user_1795886459983586800_3192","username":"Guest1","is_host":false,"is_connected":true}}""",
        MessageTypes.USER_LEFT to """{"type":"user_left","user_id":"user_1795886462543694700_7206"}""",
        MessageTypes.USER_DISCONNECTED to """{"type":"user_disconnected","user_id":"user_1795886459983586800_3192"}""",
        MessageTypes.USER_RECONNECTED to """{"type":"user_reconnected","user_id":"user_1795886459983586800_3192"}""",
        MessageTypes.HOST_CHANGED to """{"type":"host_changed","host_id":"user_1795886459983586800_3192"}""",
        MessageTypes.SYNC_PLAYBACK to """{"type":"sync_playback","kind":"change_track","position_ms":0,"server_time_ms":0,"track":{"id":"vid00000001","title":"Song 1","artist":"Artist","thumbnail":null,"duration_ms":200000},"queue":[{"id":"vid00000002","title":"Song 2","artist":"Artist","thumbnail":null,"duration_ms":200000},{"id":"vid00000003","title":"Song 3","artist":"Artist","thumbnail":null,"duration_ms":200000}],"playing":true,"volume":1.0}""",
        MessageTypes.SYNC_STATE to """{"type":"sync_state","state":{"room_code":"LR3RH0DW","host_id":"user_1795886459980947100_33","users":[{"user_id":"user_1795886459980947100_33","username":"Host","is_host":true,"is_connected":true},{"user_id":"user_1795886459983586800_3192","username":"Guest1","is_host":false,"is_connected":true}],"current_track":{"id":"vid00000001","title":"Song 1","artist":"Artist","thumbnail":null,"duration_ms":200000},"is_playing":true,"position_ms":6507,"last_update_ms":1795886461516,"volume":0.4,"queue":[{"id":"vid00000010","title":"Song 10","artist":"Artist","thumbnail":null,"duration_ms":200000},{"id":"vid00000011","title":"Song 11","artist":"Artist","thumbnail":null,"duration_ms":200000},{"id":"vid00000012","title":"Song 12","artist":"Artist","thumbnail":null,"duration_ms":200000}]}}""",
        MessageTypes.SUGGESTION_RECEIVED to """{"type":"suggestion_received","suggestion":{"id":"bf0a430c1bad69b12e93076b126d21be","from_user_id":"user_1795886459983586800_3192","from_username":"Guest1","track":{"id":"vid00000077","title":"Song 77","artist":"Artist","thumbnail":null,"duration_ms":200000}}}""",
        MessageTypes.SUGGESTION_APPROVED to """{"type":"suggestion_approved","id":"bf0a430c1bad69b12e93076b126d21be"}""",
        MessageTypes.SUGGESTION_REJECTED to """{"type":"suggestion_rejected","id":"96bfe25624c417a16b7db568db1887d0","reason":"The host declined your suggestion."}""",
        MessageTypes.RECONNECTED to """{"type":"reconnected","user_id":"user_1795886459983586800_3192","is_host":false,"state":{"room_code":"LR3RH0DW","host_id":"user_1795886459980947100_33","users":[{"user_id":"user_1795886459980947100_33","username":"Host","is_host":true,"is_connected":true},{"user_id":"user_1795886459983586800_3192","username":"Guest1","is_host":false,"is_connected":true}],"current_track":{"id":"vid00000001","title":"Song 1","artist":"Artist","thumbnail":null,"duration_ms":200000},"is_playing":true,"position_ms":7116,"last_update_ms":1795886462125,"volume":0.4,"queue":[{"id":"vid00000010","title":"Song 10","artist":"Artist","thumbnail":null,"duration_ms":200000},{"id":"vid00000011","title":"Song 11","artist":"Artist","thumbnail":null,"duration_ms":200000},{"id":"vid00000012","title":"Song 12","artist":"Artist","thumbnail":null,"duration_ms":200000}]}}""",
        MessageTypes.KICKED to """{"type":"kicked","reason":"The host removed you from the room."}""",
        MessageTypes.ERROR to """{"type":"error","code":"room_not_found","message":"No room with that code."}""",
        MessageTypes.PONG to """{"type":"pong"}""",
        MessageTypes.LINK_JOINED to """{"type":"link_joined","state":{"room_code":"","host_id":"","users":[{"user_id":"3c97ae05-ec1d-42df-a291-4bc8cb4da0f6","username":"desktop","is_host":false,"is_connected":true}],"current_track":null,"is_playing":false,"position_ms":0,"last_update_ms":1795886463875,"volume":1.0,"queue":[]}}""",
        MessageTypes.PAIR_CODE to """{"type":"pair_code","code":"NVPQU3","expires_in_s":120}""",
        MessageTypes.PAIRED to """{"type":"paired","secret":"r3Wx-UCcSaIUkDApZVkV6-jRhLobMtmGjau1m5CYvsE"}""",
        MessageTypes.REMOTE to """{"type":"remote","from":"9300d022-e36a-4819-8dbb-40a2cd25288e","action":{"kind":"seek","position_ms":61000}}""",
        MessageTypes.LINK_STATUS to """{"type":"link_status","status":{"autoplay":true,"current":0,"items":[{"artist":"Artist","duration_ms":200000,"id":"vid00000001","thumbnail":null,"title":"Song 1"},{"artist":"Artist","duration_ms":200000,"id":"vid00000002","queued":true,"queued_from":"Album","thumbnail":null,"title":"Song 2"}],"offset":0,"repeat":"off","shuffle":false,"x_nocturne":{"future":1}}}""",
    )

    @Test
    fun everyCapturedFrameDecodes() {
        frames.forEach { (expected, json) ->
            val (type, payload) = assertNotNull(codec.decode(json), json)
            assertEquals(expected, type, json)
            if (expected != MessageTypes.PONG) assertNotNull(payload, json)
        }
    }
}
