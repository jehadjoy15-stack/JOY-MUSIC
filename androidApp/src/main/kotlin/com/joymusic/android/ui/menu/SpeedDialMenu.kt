package com.joymusic.android.ui.menu

import androidx.compose.runtime.Composable
import com.joymusic.shared.db.MusicDatabase
import com.joymusic.shared.model.YTItem
import com.joymusic.shared.ui.menu.SpeedDialToggle
import org.koin.compose.koinInject
import com.joymusic.shared.ui.menu.rememberSpeedDialToggle as rememberSharedSpeedDialToggle

@Composable
internal fun rememberSpeedDialToggle(item: YTItem): SpeedDialToggle = rememberSharedSpeedDialToggle(item, koinInject<MusicDatabase>())
