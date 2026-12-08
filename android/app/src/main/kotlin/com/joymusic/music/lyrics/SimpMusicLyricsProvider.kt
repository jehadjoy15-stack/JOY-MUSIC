/**
 * JOY MUSIC Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.joymusic.music.lyrics

import android.content.Context
import com.joymusic.music.constants.EnableSimpMusicKey
import com.joymusic.music.utils.dataStore
import com.joymusic.music.utils.get
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.math.abs

object SimpMusicLyricsProvider : LyricsProvider {
    private const val BASE_URL = "https://api-lyrics.simpmusic.org/v1"
    private val TIMESTAMP_PREFIX_REGEX = Regex("""^\[\d{1,2}:\d{2}(?:\.\d{2,3})?]""")
    private val METADATA_TAG_REGEX = Regex("""^\[(?:ti|ar|al|by|au|length|re|ve):.*]$""", RegexOption.IGNORE_CASE)

    override val name = "SimpMusic"

    override fun isEnabled(context: Context): Boolean = context.dataStore[EnableSimpMusicKey] ?: true

    override suspend fun getLyrics(
        context: Context,
        id: String,
        title: String,
        artist: String,
        duration: Int,
        album: String?,
    ): Result<String> = runCatching {
        if (id.isBlank()) throw IllegalStateException("Missing video ID")

        val tracks = fetchTracks(id).filter { extractLyrics(it) != null }
        if (tracks.isEmpty()) throw IllegalStateException("Lyrics unavailable")

        val filtered = filterByDuration(tracks, duration)
        if (filtered.isEmpty()) throw IllegalStateException("No lyrics matching song duration")

        val best = filtered.sortedWith(trackComparator(duration)).firstOrNull()
            ?: throw IllegalStateException("Lyrics unavailable")

        extractLyrics(best) ?: throw IllegalStateException("Lyrics unavailable")
    }

    override suspend fun getAllLyrics(
        context: Context,
        id: String,
        title: String,
        artist: String,
        duration: Int,
        album: String?,
        callback: (String) -> Unit,
    ) {
        if (id.isBlank()) return
        runCatching {
            val tracks = fetchTracks(id)
                .filter { extractLyrics(it) != null }
                .let { filterByDuration(it, duration) }
                .sortedWith(trackComparator(duration))
            tracks.forEach { obj ->
                extractLyrics(obj)?.let(callback)
            }
        }
    }

    private fun filterByDuration(tracks: List<JsonObject>, duration: Int): List<JsonObject> {
        if (duration <= 0) return tracks
        return tracks.filter { obj ->
            val trackDuration = obj["durationSeconds"]?.jsonPrimitive?.intOrNull ?: 0
            trackDuration > 0 && abs(trackDuration - duration) <= 5
        }
    }

    private fun trackComparator(duration: Int): Comparator<JsonObject> =
        compareBy<JsonObject>(
            { qualityRank(it) },
            { if (duration > 0) abs((it["durationSeconds"]?.jsonPrimitive?.intOrNull ?: 0) - duration) else 0 },
            { -(it["vote"]?.jsonPrimitive?.intOrNull ?: 0) },
        )

    private fun qualityRank(obj: JsonObject): Int = when {
        !obj["richSyncLyrics"]?.jsonPrimitive?.contentOrNull.isNullOrBlank() -> 0
        !obj["syncedLyrics"]?.jsonPrimitive?.contentOrNull.isNullOrBlank() -> 1
        else -> 2
    }

    private suspend fun fetchTracks(videoId: String): List<JsonObject> {
        val response = LyricsHttpClient.client.get("$BASE_URL/$videoId") {
            header("User-Agent", "SimpMusicLyrics/1.0")
            header("Accept", "application/json")
        }
        if (!response.status.isSuccess()) return emptyList()

        val responseText = response.bodyAsText()
        if (responseText.isBlank()) return emptyList()

        val root = LyricsHttpClient.json.parseToJsonElement(responseText).jsonObject
        if (root["type"]?.jsonPrimitive?.content != "success") return emptyList()

        val data = root["data"]?.jsonArray ?: return emptyList()
        return data.map { it.jsonObject }
    }

    private fun extractLyrics(obj: JsonObject): String? {
        val rich = obj["richSyncLyrics"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
        if (rich != null) {
            return normalizeTimedLyrics(rich).takeIf { it.isNotBlank() }
        }

        val synced = obj["syncedLyrics"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
        if (synced != null) {
            return normalizeTimedLyrics(synced).takeIf { it.isNotBlank() }
        }

        val plain = obj["plainLyric"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
        return plain?.replace("\r\n", "\n")?.trim()?.takeIf { it.isNotBlank() }
    }

    private fun normalizeTimedLyrics(raw: String): String {
        val mergedLines = mutableListOf<String>()
        for (rawLine in raw.replace("\r\n", "\n").lines()) {
            val line = rawLine.trim()
            if (line.isEmpty() || METADATA_TAG_REGEX.matches(line)) continue

            val strippedText = line.replace(Regex("""^(?:\[\d{1,2}:\d{2}(?:\.\d{2,3})?])+"""), "").trim()
            if (strippedText.equals("Synced by Noob.exe", ignoreCase = true)) continue

            if (TIMESTAMP_PREFIX_REGEX.containsMatchIn(line) || mergedLines.isEmpty()) {
                mergedLines.add(line)
            } else {
                // Join wrapped continuation lines onto the previous timestamped line
                val lastIndex = mergedLines.lastIndex
                mergedLines[lastIndex] = "${mergedLines[lastIndex]} $line"
            }
        }
        return mergedLines.joinToString("\n").trim()
    }
}
