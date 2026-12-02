package io.github.loopthread.ferocastclient.platform

import android.app.Activity
import androidx.core.view.WindowCompat
import io.github.loopthread.ferocastclient.data.storage.AppContextHolder

actual fun applySystemBarAppearance(dark: Boolean) {
    val activity = AppContextHolder.context as? Activity ?: return
    val controller = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
    controller.isAppearanceLightStatusBars = !dark
    controller.isAppearanceLightNavigationBars = !dark
}
