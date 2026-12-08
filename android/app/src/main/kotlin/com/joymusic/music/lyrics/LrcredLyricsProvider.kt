/**
 * JOY MUSIC Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.joymusic.music.lyrics

import android.content.Context
import com.joymusic.music.betterlyrics.TTMLParser
import com.joymusic.music.constants.EnableLrcredKey
import com.joymusic.music.utils.dataStore
import com.joymusic.music.utils.get
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.math.abs

@Serializable
private data class LrcredSearchResponse(
    val results: List<LrcredResult> = emptyList(),
)

@Serializable
private data class LrcredResult(
    val id: String? = null,
    val isrc: String? = null,
    @SerialName("track_name")
    val trackName: String? = null,
    @SerialName("artist_name")
    val artistName: String? = null,
    @SerialName("album_name")
    val albumName: String? = null,
    val duration: Double? = null,
    val lyricsUrl: String? = null,
    @SerialName("timing_type")
    val timingType: String? = null,
)

object LrcredLyricsProvider : LyricsProvider {
    private const val LRCRED_BASE_URL = "https://lrc.red/api/v1"

    private val NON_ALPHANUMERIC_OR_SPACE = Regex("""[^\p{L}\p{N}\s]""")
    private val MULTIPLE_SPACES = Regex("""\s+""")
    private val BRACKETED_FEAT =
        Regex("""[\(\[](?:feat\.?|ft\.?|with|prod\.?|bonus track|remaster(?:ed)?)[^\)\]]*[\)\]]""", RegexOption.IGNORE_CASE)
    private val TRAILING_FEAT =
        Regex("""\b(?:feat\.?|ft\.?|with)\s+.*$""", RegexOption.IGNORE_CASE)
    private val BRACKETED_MEDIA_TAGS =
        Regex(
            """[\(\[](?:official|music video|video|audio|lyrics?|visualizer|album version|explicit)[^\)\]]*[\)\]]""",
            RegexOption.IGNORE_CASE,
        )
    private val ARTIST_DELIMITER =
        Regex("""[,&/]|(?:\b(?:feat\.?|ft\.?|with|x)\b)""", RegexOption.IGNORE_CASE)
    private val VIDEO_TAG_REMOVAL =
        Regex(
            """\s*[\(\[](?:Official\s*(?:Music\s*)?Video|Music\s*Video|Official\s*Audio|Audio|Lyric\s*Video|Official\s*Lyric\s*Video)[\)\]]""",
            RegexOption.IGNORE_CASE,
        )

    private val MODIFIER_KEYWORDS = listOf(
        "slowed", "reverb", "remix", "mixed", "dj mix", "mashup", "cover",
        "tribute", "karaoke", "instrumental", "acoustic", "sped up", "speed up",
        "live", "edit", "versión", "version", "bpm", "guitar", "piano",
        "lofi", "lo-fi", "nightcore", "club mix", "extended mix", "radio edit",
    )

    override val name = "lrc.red"

    override fun isEnabled(context: Context): Boolean = context.dataStore[EnableLrcredKey] ?: true

    override suspend fun getLyrics(
        context: Context,
        id: String,
        title: String,
        artist: String,
        duration: Int,
        album: String?,
    ): Result<String> = runCatching {
        fetchFromApi(title, artist, duration, album)?.let { return@runCatching it }

        val cleanTitle = title.replace(VIDEO_TAG_REMOVAL, "").trim()
        if (cleanTitle != title || duration > 0) {
            fetchFromApi(cleanTitle, artist, duration = -1, album = album)?.let { return@runCatching it }
        }

        throw IllegalStateException("Lyrics unavailable")
    }

    private suspend fun fetchFromApi(
        title: String,
        artist: String,
        duration: Int,
        album: String?,
    ): String? {
        val query = "$title $artist".trim()
        if (query.isEmpty()) return null

        val response = LyricsHttpClient.client.get(LRCRED_BASE_URL) {
            parameter("q", query)
        }
        if (!response.status.isSuccess()) return null

        val body = response.bodyAsText()
        if (body.isBlank()) return null

        val data = LyricsHttpClient.json.decodeFromString<LrcredSearchResponse>(body)
        if (data.results.isEmpty()) return null

        val match = findBestMatch(
            results = data.results,
            title = title,
            artist = artist,
            durationSec = if (duration > 0) duration.toLong() else 0L,
            album = album,
        ) ?: return null

        val lyricsUrl = match.lyricsUrl?.takeIf { it.isNotBlank() } ?: return null
        val fullLyricsUrl = if (lyricsUrl.startsWith("/")) "https://lrc.red$lyricsUrl" else lyricsUrl

        val lyricsResponse = LyricsHttpClient.client.get(fullLyricsUrl)
        if (!lyricsResponse.status.isSuccess()) return null

        val rawText = lyricsResponse.bodyAsText().trim()
        if (rawText.isBlank()) return null

        return if (rawText.contains("<tt", ignoreCase = true) || rawText.contains("<p ", ignoreCase = true)) {
            val parsed = TTMLParser.parseTTML(rawText)
            if (parsed.isEmpty()) return null
            TTMLParser.toLRC(parsed).takeIf { it.isNotBlank() }
        } else {
            rawText
        }
    }

    private fun normalize(str: String?): String {
        if (str.isNullOrBlank()) return ""
        return str
            .lowercase()
            .replace(NON_ALPHANUMERIC_OR_SPACE, " ")
            .replace(MULTIPLE_SPACES, " ")
            .trim()
    }

    private fun cleanBaseTitle(str: String?): String {
        if (str.isNullOrBlank()) return ""
        var s = str.lowercase()
        s = s.replace(BRACKETED_FEAT, "")
        s = s.replace(TRAILING_FEAT, "")
        s = s.replace(BRACKETED_MEDIA_TAGS, "")
        return normalize(s)
    }

    private fun extractArtists(str: String?): List<String> {
        if (str.isNullOrBlank()) return emptyList()
        return str
            .split(ARTIST_DELIMITER)
            .map { normalize(it) }
            .filter { it.isNotEmpty() }
    }

    private fun findBestMatch(
        results: List<LrcredResult>,
        title: String,
        artist: String,
        durationSec: Long,
        album: String?,
    ): LrcredResult? {
        if (results.isEmpty()) return null

        val targetDuration = durationSec.toDouble()
        val targetFullTitle = normalize(title)
        val targetBaseTitle = cleanBaseTitle(title)
        val targetArtist = normalize(artist)
        val targetAlbum = normalize(album)

        val targetTitleLower = title.lowercase()
        val targetAlbumLower = album?.lowercase().orEmpty()
        val targetModifiers = MODIFIER_KEYWORDS.filter { kw ->
            targetTitleLower.contains(kw) || targetAlbumLower.contains(kw)
        }

        var bestItem: LrcredResult? = null
        var maxScore = Double.NEGATIVE_INFINITY

        for (item in results) {
            val itemDuration = item.duration ?: 0.0
            if (targetDuration > 0 && itemDuration > 0) {
                if (abs(itemDuration - targetDuration) > 2.0) {
                    continue
                }
            }

            val itemFullTitle = normalize(item.trackName)
            val itemBaseTitle = cleanBaseTitle(item.trackName)
            val itemArtist = normalize(item.artistName)
            val itemAlbum = normalize(item.albumName)

            var score = 0.0

            if (targetFullTitle.isNotEmpty() && itemFullTitle.isNotEmpty() && targetFullTitle == itemFullTitle) {
                score += 50.0
            } else if (targetBaseTitle.isNotEmpty() && itemBaseTitle.isNotEmpty()) {
                if (targetBaseTitle == itemBaseTitle) {
                    score += 35.0
                } else if (itemBaseTitle.contains(targetBaseTitle) || targetBaseTitle.contains(itemBaseTitle)) {
                    score += 15.0
                } else {
                    score -= 40.0
                }
            }

            if (targetArtist.isNotEmpty() && itemArtist.isNotEmpty()) {
                if (targetArtist == itemArtist) {
                    score += 30.0
                } else if (itemArtist.contains(targetArtist) || targetArtist.contains(itemArtist)) {
                    score += 15.0
                } else {
                    val targetArtists = extractArtists(artist)
                    val itemArtists = extractArtists(item.artistName)
                    val hasOverlap = targetArtists.any { ta ->
                        itemArtists.any { ia -> ia == ta || ia.contains(ta) || ta.contains(ia) }
                    }
                    if (hasOverlap) {
                        score += 10.0
                    } else {
                        continue
                    }
                }
            }

            if (targetAlbum.isNotEmpty() && itemAlbum.isNotEmpty()) {
                if (targetAlbum == itemAlbum) {
                    score += 35.0
                } else if (itemAlbum.contains(targetAlbum) || targetAlbum.contains(itemAlbum)) {
                    score += 20.0
                }

                val targetIsSingle = targetAlbum.contains("single")
                val itemIsSingle = itemAlbum.contains("single")
                if (!targetIsSingle && itemIsSingle) {
                    score -= 15.0
                } else if (targetIsSingle && itemIsSingle) {
                    score += 10.0
                }
            }

            if (targetDuration > 0 && itemDuration > 0) {
                val diff = abs(itemDuration - targetDuration)
                if (diff == 0.0) {
                    score += 25.0
                } else if (diff <= 1.0) {
                    score += 20.0
                } else if (diff <= 2.0) {
                    score += 15.0
                }
            }

            when (item.timingType?.lowercase()) {
                "word" -> score += 15.0
                "line" -> score += 8.0
                else -> score -= 10.0
            }

            val itemTrackLower = item.trackName?.lowercase().orEmpty()
            val itemAlbumLower = item.albumName?.lowercase().orEmpty()
            val itemModifiers = MODIFIER_KEYWORDS.filter { kw ->
                itemTrackLower.contains(kw) || itemAlbumLower.contains(kw)
            }
            for (kw in itemModifiers) {
                if (kw !in targetModifiers) {
                    score -= 30.0
                }
            }

            if (score > maxScore) {
                maxScore = score
                bestItem = item
            }
        }

        if (bestItem != null && maxScore > 0.0) {
            return bestItem
        }
        return null
    }
}
