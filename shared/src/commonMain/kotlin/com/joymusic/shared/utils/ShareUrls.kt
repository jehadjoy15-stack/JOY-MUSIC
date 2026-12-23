package com.joymusic.shared.utils

object ShareUrls {
    private const val MUSIC_DOMAIN = "https://joymusic.site"
    private const val YOUTUBE_DOMAIN = "https://music.youtube.com"

    fun song(
        videoId: String,
        startSeconds: Long? = null,
    ): String = "$MUSIC_DOMAIN/watch?v=$videoId" + (startSeconds?.let { "&t=${it.coerceAtLeast(0)}s" } ?: "")

    fun youtubeSong(
        videoId: String,
        startSeconds: Long? = null,
    ): String = "$YOUTUBE_DOMAIN/watch?v=$videoId" + (startSeconds?.let { "&t=${it.coerceAtLeast(0)}s" } ?: "")

    fun party(
        roomCode: String,
        usePartyParam: Boolean = true,
    ): String =
        if (usePartyParam) {
            "https://joymusic.site/party?r=$roomCode"
        } else {
            "https://joymusic.site/listen?code=$roomCode"
        }

    fun playlist(playlistId: String): String = "$MUSIC_DOMAIN/playlist?list=${playlistId.removePrefix("VL")}"

    fun youtubePlaylist(playlistId: String): String = "$YOUTUBE_DOMAIN/playlist?list=${playlistId.removePrefix("VL")}"

    fun album(albumId: String): String = "$MUSIC_DOMAIN/browse/$albumId"

    fun youtubeAlbum(albumId: String): String = "$YOUTUBE_DOMAIN/browse/$albumId"

    fun artist(artistId: String): String = "$MUSIC_DOMAIN/channel/$artistId"

    fun youtubeArtist(artistId: String): String = "$YOUTUBE_DOMAIN/channel/$artistId"

    fun podcast(podcastId: String): String = "$MUSIC_DOMAIN/browse/$podcastId"

    fun youtubePodcast(podcastId: String): String = "$YOUTUBE_DOMAIN/browse/$podcastId"
}
