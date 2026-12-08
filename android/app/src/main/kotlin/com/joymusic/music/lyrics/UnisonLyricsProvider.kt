/**
 * JOY MUSIC Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.joymusic.music.lyrics

import android.content.Context
import com.joymusic.music.betterlyrics.TTMLParser
import com.joymusic.music.constants.EnableUnisonKey
import com.joymusic.music.utils.dataStore
import com.joymusic.music.utils.get
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.serialization.Serializable

@Serializable
private data class UnisonData(
    val lyrics: String? = null,
    val format: String? = null,
)

@Serializable
private data class UnisonResponse(
    val success: Boolean = false,
    val data: UnisonData? = null,
)

object UnisonLyricsProvider : LyricsProvider {
    override val name = "Unison"

    override fun isEnabled(context: Context): Boolean = context.dataStore[EnableUnisonKey] ?: true

    override suspend fun getLyrics(
        context: Context,
        id: String,
        title: String,
        artist: String,
        duration: Int,
        album: String?,
    ): Result<String> = runCatching {
        if (id.isNotBlank()) {
            fetchLyrics {
                parameter("v", id)
            }?.let { return@runCatching it }
        }

        if (title.isNotBlank()) {
            fetchLyrics {
                parameter("song", title)
                if (artist.isNotBlank()) parameter("artist", artist)
                if (!album.isNullOrBlank()) parameter("album", album)
                if (duration > 0) parameter("duration", duration)
            }?.let { return@runCatching it }
        }

        throw IllegalStateException("Lyrics unavailable")
    }

    private suspend fun fetchLyrics(builder: HttpRequestBuilder.() -> Unit): String? {
        val response = LyricsHttpClient.client.get("https://unison.boidu.dev/lyrics") {
            builder()
            header("Accept", "application/json")
        }
        if (!response.status.isSuccess()) return null

        val bodyText = response.bodyAsText()
        if (bodyText.isBlank()) return null

        val body = LyricsHttpClient.json.decodeFromString<UnisonResponse>(bodyText)
        if (!body.success) return null
        val data = body.data ?: return null
        val rawLyrics = data.lyrics?.trim()?.takeIf { it.isNotEmpty() } ?: return null

        return when (data.format?.lowercase()) {
            "ttml" -> {
                val parsed = TTMLParser.parseTTML(rawLyrics)
                if (parsed.isEmpty()) return null
                TTMLParser.toLRC(parsed).takeIf { it.isNotBlank() }
            }
            else -> rawLyrics
        }
    }
}
