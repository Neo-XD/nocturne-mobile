package com.nocturne.music.data.lyrics

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Base64
import com.nocturne.music.data.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Client for Limusic community lyrics (`https://lyrics.limusic.app`):
 * anonymous or linked OAuth sessions (Discord/GitHub), submitting synced/plain
 * lyrics revisions, and reading moderation notes.
 */
object LimusicLyricsClient {
    private const val BASE_URL = "https://lyrics.limusic.app"
    private const val PREFS_NAME = "nocturne_limusic_lyrics"
    private const val KEY_TOKEN = "token"
    private const val KEY_HANDLE = "handle"
    private const val KEY_ANONYMOUS = "anonymous"
    private const val USER_AGENT = "Nocturne-Mobile/1.1 (https://github.com/Neo-XD/nocturne-mobile)"
    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
    private val LRC_LINE_REGEX = Regex("""^\[(\d{1,2}):(\d{2})(?:\.(\d{1,3}))?]\s*(.*)$""")

    data class Providers(val providers: List<String> = emptyList(), val anonymous: Boolean = false)

    data class Account(
        val handle: String?,
        val anonymous: Boolean,
        val score: Long,
        val role: String,
        val trusted: Boolean,
        val unreadNotes: Long,
    )

    data class ModerationNote(
        val id: Long,
        val revision: Long,
        val videoId: String,
        val title: String,
        val artist: String,
        val verdict: String,
        val fixed: Boolean,
        val reason: String?,
        val unread: Boolean,
    )

    sealed class SubmitResult {
        data class Published(val revision: Long) : SubmitResult()
        data class Pending(val revision: Long) : SubmitResult()
        data class Failed(val code: String, val detail: String? = null) : SubmitResult()
    }

    data class PendingAuth(val verifier: String, val code: String, val provider: String)

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun savedToken(context: Context): String? = prefs(context).getString(KEY_TOKEN, null)?.takeIf { it.isNotBlank() }

    fun savedHandle(context: Context): String? = prefs(context).getString(KEY_HANDLE, null)?.takeIf { it.isNotBlank() }

    fun isAnonymous(context: Context): Boolean = prefs(context).getBoolean(KEY_ANONYMOUS, true)

    private fun saveSession(context: Context, token: String, handle: String?, anonymous: Boolean) {
        prefs(context).edit()
            .putString(KEY_TOKEN, token)
            .putString(KEY_HANDLE, handle)
            .putBoolean(KEY_ANONYMOUS, anonymous)
            .apply()
    }

    private fun clearSession(context: Context) {
        prefs(context).edit().clear().apply()
    }

    private fun request(method: String, path: String, token: String? = null, body: JSONObject? = null): Pair<Int, JSONObject?>? {
        val builder = Request.Builder()
            .url("$BASE_URL$path")
            .header("User-Agent", USER_AGENT)
        if (!token.isNullOrBlank()) {
            builder.header("Authorization", "Bearer $token")
        }
        val reqBody = body?.toString()?.toRequestBody(JSON_MEDIA)
        when (method) {
            "GET" -> builder.get()
            "POST" -> builder.post(reqBody ?: "{}".toRequestBody(JSON_MEDIA))
            "PATCH" -> builder.patch(reqBody ?: "{}".toRequestBody(JSON_MEDIA))
            "PUT" -> builder.put(reqBody ?: "{}".toRequestBody(JSON_MEDIA))
        }
        return runCatching {
            Http.client.newCall(builder.build()).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                val json = raw.takeIf { it.isNotBlank() }?.let { runCatching { JSONObject(it) }.getOrNull() }
                resp.code to json
            }
        }.getOrNull()
    }

    suspend fun providers(): Providers = withContext(Dispatchers.IO) {
        val (code, body) = request("GET", "/v1/auth/providers") ?: return@withContext Providers()
        if (code != 200 || body == null) return@withContext Providers()
        val arr = body.optJSONArray("providers")
        val list = buildList {
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val p = arr.optString(i).trim()
                    if (p.isNotEmpty() && p.all { it in 'a'..'z' }) add(p)
                }
            }
        }
        Providers(providers = list, anonymous = body.optBoolean("anonymous", false))
    }

    suspend fun me(context: Context): Account? = withContext(Dispatchers.IO) {
        val token = savedToken(context) ?: return@withContext null
        val (code, body) = request("GET", "/v1/me", token = token) ?: return@withContext null
        if (code == 401) {
            clearSession(context)
            return@withContext null
        }
        if (code != 200 || body == null) return@withContext null
        val account = parseAccount(body)
        saveSession(context, token, account.handle, account.anonymous)
        account
    }

    suspend fun startSignIn(context: Context, provider: String): PendingAuth? = withContext(Dispatchers.IO) {
        val bytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val verifier = Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        val digest = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.UTF_8))
        val challenge = Base64.encodeToString(digest, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        val upper = challenge.uppercase()
        val confirmCode = "${upper.take(4)}-${upper.drop(4).take(2)}"

        val existingToken = savedToken(context)
        if (existingToken != null && isAnonymous(context)) {
            request("POST", "/v1/auth/link", token = existingToken, body = JSONObject().put("challenge", challenge))
        }

        val url = "$BASE_URL/v1/auth/$provider/start?challenge=$challenge"
        withContext(Dispatchers.Main) {
            runCatching {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            }
        }
        PendingAuth(verifier = verifier, code = confirmCode, provider = provider)
    }

    /** Polls `/v1/auth/token` until confirmed, expired, or cancelled by the caller's coroutine. */
    suspend fun pollSignIn(context: Context, pending: PendingAuth): Account? = withContext(Dispatchers.IO) {
        repeat(180) {
            delay(2_000)
            val resp = request("POST", "/v1/auth/token", body = JSONObject().put("verifier", pending.verifier))
                ?: return@repeat
            val (code, body) = resp
            if (code == 200 && body != null) {
                val token = body.optString("token").takeIf { it.isNotBlank() } ?: return@withContext null
                val acctJson = body.optJSONObject("account") ?: body
                val account = parseAccount(acctJson)
                saveSession(context, token, account.handle, account.anonymous)
                return@withContext account
            }
            if (code == 404 || code == 410) return@withContext null
        }
        null
    }

    suspend fun signOut(context: Context) = withContext(Dispatchers.IO) {
        val token = savedToken(context)
        if (token != null) {
            request("POST", "/v1/auth/logout", token = token)
        }
        clearSession(context)
    }

    suspend fun notes(context: Context): List<ModerationNote> = withContext(Dispatchers.IO) {
        val token = savedToken(context) ?: return@withContext emptyList()
        val (code, body) = request("GET", "/v1/me/notes", token = token) ?: return@withContext emptyList()
        if (code != 200 || body == null) return@withContext emptyList()
        val arr = body.optJSONArray("notes") ?: return@withContext emptyList()
        buildList {
            for (i in 0 until arr.length()) {
                val n = arr.optJSONObject(i) ?: continue
                add(
                    ModerationNote(
                        id = n.optLong("id"),
                        revision = n.optLong("revision"),
                        videoId = n.optString("video_id"),
                        title = n.optString("title"),
                        artist = n.optString("artist"),
                        verdict = n.optString("verdict"),
                        fixed = n.optBoolean("fixed", false),
                        reason = n.optString("reason").takeIf { it.isNotBlank() && it != "null" },
                        unread = n.optBoolean("unread", false),
                    ),
                )
            }
        }
    }

    suspend fun submitLrc(
        context: Context,
        videoId: String,
        title: String,
        artist: String,
        album: String?,
        durationSec: Double?,
        lrcText: String,
        instrumental: Boolean,
    ): SubmitResult = withContext(Dispatchers.IO) {
        val cleanId = videoId.trim()
        if (cleanId.isEmpty() || cleanId.contains('/')) {
            return@withContext SubmitResult.Failed("invalid", "Missing YouTube video ID")
        }
        val token = ensureSession(context)
            ?: return@withContext SubmitResult.Failed("unavailable", "Could not start Limusic session")

        val baseRevision = fetchLiveRevision(cleanId)
        val body = JSONObject().apply {
            put("title", title.trim())
            put("artist", artist.trim())
            if (baseRevision != null) put("base_revision", baseRevision) else put("base_revision", JSONObject.NULL)
            if (!album.isNullOrBlank()) put("album", album.trim())
            if (durationSec != null && durationSec.isFinite() && durationSec > 0.0) {
                put("duration", Math.round(durationSec))
            }
            if (instrumental) {
                put("instrumental", true)
            } else {
                val lines = parseLrcLines(lrcText)
                if (lines.length() == 0) {
                    return@withContext SubmitResult.Failed("empty", "Enter at least one lyric line")
                }
                put("lines", lines)
            }
        }

        val resp = request("POST", "/v1/lyrics/$cleanId/revisions", token = token, body = body)
            ?: return@withContext SubmitResult.Failed("unavailable", "Service unreachable")
        val (status, respBody) = resp
        if (status == 201 && respBody != null) {
            val rev = respBody.optLong("revision", 0L)
            return@withContext if (respBody.optString("status") == "published") {
                SubmitResult.Published(rev)
            } else {
                SubmitResult.Pending(rev)
            }
        }
        val errCode = respBody?.optString("error")?.takeIf { it.isNotBlank() }
            ?: if (status == 401) "unauthorized" else if (status == 429) "rate_limited" else "unavailable"
        val detail = respBody?.optString("detail")?.takeIf { it.isNotBlank() && it != "null" }
        SubmitResult.Failed(errCode, detail)
    }

    private fun ensureSession(context: Context): String? {
        savedToken(context)?.let { return it }
        val (code, body) = request("POST", "/v1/auth/anonymous") ?: return null
        if (code !in 200..201 || body == null) return null
        val token = body.optString("token").takeIf { it.isNotBlank() } ?: return null
        saveSession(context, token, null, anonymous = true)
        return token
    }

    private fun fetchLiveRevision(videoId: String): Long? {
        val (code, body) = request("GET", "/v1/lyrics/$videoId/state") ?: return null
        if (code != 200 || body == null) return null
        val rev = body.optLong("revision", -1L)
        return rev.takeIf { it > 0L }
    }

    private fun parseLrcLines(raw: String): JSONArray {
        val arr = JSONArray()
        for (line in raw.lines()) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue
            val m = LRC_LINE_REGEX.matchEntire(trimmed)
            if (m != null) {
                val mins = m.groupValues[1].toLongOrNull() ?: 0L
                val secs = m.groupValues[2].toLongOrNull() ?: 0L
                val fracRaw = m.groupValues[3]
                val fracSec = when (fracRaw.length) {
                    1 -> (fracRaw.toDoubleOrNull() ?: 0.0) / 10.0
                    2 -> (fracRaw.toDoubleOrNull() ?: 0.0) / 100.0
                    3 -> (fracRaw.toDoubleOrNull() ?: 0.0) / 1000.0
                    else -> 0.0
                }
                val startSec = mins * 60.0 + secs + fracSec
                val text = m.groupValues[4].trim()
                if (text.isNotEmpty()) {
                    arr.put(JSONObject().put("text", text).put("start", startSec))
                }
            } else {
                arr.put(JSONObject().put("text", trimmed))
            }
        }
        return arr
    }

    private fun parseAccount(json: JSONObject): Account = Account(
        handle = json.optString("handle").takeIf { it.isNotBlank() && it != "null" },
        anonymous = json.optBoolean("anonymous", true),
        score = json.optLong("score", 0L),
        role = json.optString("role", ""),
        trusted = json.optBoolean("trusted", false),
        unreadNotes = json.optLong("unread_notes", 0L),
    )
}
