package com.joymusic.android.playback

import com.joymusic.shared.model.SongItem
import com.joymusic.shared.playback.PlaybackErrorContext
import com.joymusic.shared.youtube.playback.PlaybackResource

internal object PlaybackErrorReporter {
    fun setActivePlayback(
        song: SongItem,
        resource: PlaybackResource?,
    ) = Unit

    fun clearActivePlayback() = Unit

    fun report(
        error: Throwable,
        context: PlaybackErrorContext,
    ) = Unit
}
