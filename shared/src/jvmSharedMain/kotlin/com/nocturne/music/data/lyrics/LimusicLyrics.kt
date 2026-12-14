package com.nocturne.music.data.lyrics

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlin.math.roundToLong

/**
 * Community-synced lyrics from Limusic (`https://lyrics.limusic.app`), keyed on
 * the YouTube video id. Only `origin == "community"` responses are accepted.
 */
object LimusicLyrics {

    private const val BASE = "https://lyrics.limusic.app/v1/lyrics/"

    suspend fun lyrics(videoId: String): List<LyricLine>? =
        withContext(Dispatchers.IO) {
            val id = videoId.trim()
            if (id.isEmpty() || id.contains('/')) return@withContext null
            val body = lyricsGet(BASE + id) ?: return@withContext null
            val response = runCatching { lyricsJson.decodeFromString<Response>(body) }.getOrNull()
                ?: return@withContext null
            if (response.origin != "community" || response.instrumental) return@withContext null

            val parsed = response.lines.orEmpty().mapNotNull { line ->
                val text = line.text?.trim().orEmpty()
                if (text.isEmpty()) return@mapNotNull null
                val startMs = ((line.start ?: 0.0) * 1000.0).roundToLong().coerceAtLeast(0L)
                val endMs = line.end?.let { (it * 1000.0).roundToLong().coerceAtLeast(startMs) }
                val words = line.words.orEmpty().mapNotNull { w ->
                    val wText = w.text?.trim().orEmpty()
                    if (wText.isEmpty() || w.start == null) return@mapNotNull null
                    val ws = (w.start * 1000.0).roundToLong().coerceAtLeast(0L)
                    val we = ((w.end ?: w.start) * 1000.0).roundToLong().coerceAtLeast(ws)
                    LyricWord(startMs = ws, endMs = we, text = wText)
                }
                LyricLine(
                    timeMs = startMs,
                    text = text,
                    words = words,
                    sungUntilMs = endMs,
                    alignment = if (line.singer == 2) LyricAlignment.End else LyricAlignment.Start,
                )
            }
            parsed.takeIf { it.isNotEmpty() }
        }

    @Serializable
    data class Response(
        val origin: String = "",
        val instrumental: Boolean = false,
        val lines: List<Line>? = null,
    )

    @Serializable
    data class Line(
        val text: String? = null,
        val start: Double? = null,
        val end: Double? = null,
        val singer: Int? = null,
        val words: List<Word>? = null,
    )

    @Serializable
    data class Word(
        val text: String? = null,
        val start: Double? = null,
        val end: Double? = null,
    )
}
