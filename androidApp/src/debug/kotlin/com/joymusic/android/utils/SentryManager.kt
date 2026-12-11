package com.joymusic.android.utils

import android.app.Application
import com.joymusic.shared.settings.Settings

object SentryManager {
    fun initialize(application: Application) = Unit

    fun setEnabled(enabled: Boolean) {
        Settings.shared.sentryEnabled = enabled
    }
}
