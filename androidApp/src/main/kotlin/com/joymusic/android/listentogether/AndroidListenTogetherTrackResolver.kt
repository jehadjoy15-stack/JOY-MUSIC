package com.joymusic.android.listentogether

import com.joymusic.shared.listentogether.ListenTogetherTrackResolver
import com.joymusic.shared.listentogether.toSongItem
import com.joymusic.shared.model.SongItem

internal fun androidListenTogetherTrackResolver(
    metadata: suspend (String) -> SongItem?,
    fallbackArtist: suspend () -> String,
): ListenTogetherTrackResolver =
    ListenTogetherTrackResolver { track ->
        metadata(track.id) ?: track.toSongItem(
            fallbackArtist = fallbackArtist(),
            omitNonPositiveDuration = true,
        )
    }
