package io.github.loopthread.ferocastclient.data.storage

import platform.Foundation.NSUserDefaults

actual class ThemeModeStorage {
    private val key = "ferocast_theme_mode"

    actual fun getMode(): ThemeMode =
        ThemeMode.fromStoredValue(NSUserDefaults.standardUserDefaults.stringForKey(key))

    actual fun setMode(mode: ThemeMode) {
        NSUserDefaults.standardUserDefaults.setObject(mode.name, key)
    }
}
