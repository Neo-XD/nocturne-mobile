package com.nocturne.music.data

import com.nocturne.music.data.model.SearchFilter
import com.nocturne.music.data.model.SearchResult
import com.nocturne.music.data.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Uses Google's Gemini API (user-supplied API key) to generate playlist tracklists from
 * natural-language prompts, and resolves tracks via YouTube Music search.
 * Also builds custom mixes seeded by user-chosen genres, artists, and songs.
 */
object GeminiPlaylistGenerator {

    data class GeneratedPlaylist(
        val title: String,
        val songs: List<Song>,
    )

    suspend fun generateAiPlaylist(
        apiKey: String,
        prompt: String,
        trackCount: Int = 18,
    ): Result<GeneratedPlaylist> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanKey = apiKey.trim()
            require(cleanKey.isNotBlank()) { "Please enter your Gemini API key first." }
            val cleanPrompt = prompt.trim()
            require(cleanPrompt.isNotBlank()) { "Please describe the playlist you want." }

            val systemPrompt = buildString {
                append("Create a music playlist matching this request: \"$cleanPrompt\". ")
                append("Return ONLY valid JSON with this exact schema: ")
                append("{\"title\":\"Short Playlist Name\",\"tracks\":[{\"title\":\"Song Title\",\"artist\":\"Primary Artist\"}]}. ")
                append("Include $trackCount real, well-known or fitting songs. No markdown fences or extra text.")
            }

            val body = JSONObject().apply {
                put(
                    "contents",
                    JSONArray().put(
                        JSONObject().put(
                            "parts",
                            JSONArray().put(JSONObject().put("text", systemPrompt)),
                        ),
                    ),
                )
                put(
                    "generationConfig",
                    JSONObject().apply {
                        put("responseMimeType", "application/json")
                        put("temperature", 0.9)
                    },
                )
            }

            val encodedKey = URLEncoder.encode(cleanKey, "UTF-8")
            val endpoint =
                "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=$encodedKey"
            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15_000
                readTimeout = 30_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            }

            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }

            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val rawResponse = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            conn.disconnect()

            if (code !in 200..299) {
                val msg = runCatching {
                    JSONObject(rawResponse).optJSONObject("error")?.optString("message")
                }.getOrNull()?.takeIf { it.isNotBlank() } ?: "Gemini API returned HTTP $code"
                throw IllegalStateException(msg)
            }

            val root = JSONObject(rawResponse)
            val text = root
                .optJSONArray("candidates")
                ?.optJSONObject(0)
                ?.optJSONObject("content")
                ?.optJSONArray("parts")
                ?.optJSONObject(0)
                ?.optString("text")
                .orEmpty()
                .trim()
                .removePrefix("```json")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()

            val parsed = JSONObject(text)
            val playlistTitle = parsed.optString("title").trim().ifBlank {
                cleanPrompt.take(36).replaceFirstChar { it.uppercase() }
            }
            val tracksJson = parsed.optJSONArray("tracks") ?: JSONArray()
            val queries = buildList {
                for (i in 0 until tracksJson.length()) {
                    val obj = tracksJson.optJSONObject(i) ?: continue
                    val t = obj.optString("title").trim()
                    val a = obj.optString("artist").trim()
                    if (t.isNotBlank()) add(if (a.isNotBlank()) "$t $a" else t)
                }
            }
            require(queries.isNotEmpty()) { "Gemini did not return any tracks." }

            val resolved = resolveQueries(queries, perQuery = 1, maxTotal = 25)
            require(resolved.isNotEmpty()) { "Could not match suggested tracks on YouTube Music." }
            GeneratedPlaylist(title = playlistTitle, songs = resolved)
        }
    }

    suspend fun buildCustomMix(
        genres: List<String>,
        seeds: List<String>,
        historySongs: List<Song>,
        maxTotal: Int = 30,
    ): List<Song> = withContext(Dispatchers.IO) {
        val cleanGenres = genres.map { it.trim() }.filter { it.isNotBlank() }
        val cleanSeeds = seeds.map { it.trim() }.filter { it.isNotBlank() }

        if (cleanGenres.isEmpty() && cleanSeeds.isEmpty()) {
            return@withContext historySongs
                .distinctBy { it.videoId }
                .filter { it.videoId.isNotBlank() }
                .take(maxTotal)
        }

        val queries = buildList {
            cleanSeeds.forEach { seed -> add(seed) }
            cleanGenres.forEach { genre ->
                if (cleanSeeds.isNotEmpty()) {
                    add("${cleanSeeds.first()} $genre")
                } else {
                    add("$genre music mix")
                }
            }
        }.distinct().take(10)

        val perQuery = (maxTotal / queries.size.coerceAtLeast(1)).coerceIn(3, 8)
        val searched = resolveQueries(queries, perQuery = perQuery, maxTotal = maxTotal)

        // Blend in matching tracks from listening history if any match the chosen seeds.
        val historyMatches = if (cleanSeeds.isNotEmpty()) {
            historySongs.filter { song ->
                cleanSeeds.any { seed ->
                    song.artist.contains(seed, ignoreCase = true) ||
                        song.title.contains(seed, ignoreCase = true)
                }
            }
        } else {
            emptyList()
        }

        (historyMatches + searched)
            .distinctBy { it.videoId }
            .filter { it.videoId.isNotBlank() }
            .shuffled()
            .take(maxTotal)
    }

    private suspend fun resolveQueries(
        queries: List<String>,
        perQuery: Int,
        maxTotal: Int,
    ): List<Song> = coroutineScope {
        val batches = queries.map { q ->
            async(Dispatchers.IO) {
                val results = YtMusicRepository.search(q, SearchFilter.SONGS).getOrNull().orEmpty()
                results.mapNotNull { r ->
                    when (r) {
                        is SearchResult.TopTrack -> r.song
                        is SearchResult.Track -> r.song
                        else -> null
                    }
                }.filter { it.videoId.isNotBlank() }.take(perQuery)
            }
        }.awaitAll()

        batches
            .flatten()
            .distinctBy { it.videoId }
            .take(maxTotal)
    }
}
