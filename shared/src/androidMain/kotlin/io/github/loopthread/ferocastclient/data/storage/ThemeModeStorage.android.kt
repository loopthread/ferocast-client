package io.github.loopthread.ferocastclient.data.storage

actual class ThemeModeStorage {
    actual fun getMode(): ThemeMode = ThemeMode.fromStoredValue(ThemePreferences.getStoredMode(null))

    actual fun setMode(mode: ThemeMode) = ThemePreferences.setMode(null, mode)
}
