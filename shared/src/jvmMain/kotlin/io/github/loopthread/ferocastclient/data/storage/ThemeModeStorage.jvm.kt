package io.github.loopthread.ferocastclient.data.storage

import java.io.File

actual class ThemeModeStorage {
    private val file = File(System.getProperty("user.home"), ".ferocast/theme_mode.txt")

    actual fun getMode(): ThemeMode {
        val raw = runCatching { file.takeIf { it.exists() }?.readText()?.trim() }.getOrNull()
        return ThemeMode.fromStoredValue(raw)
    }

    actual fun setMode(mode: ThemeMode) {
        runCatching {
            file.parentFile?.mkdirs()
            file.writeText(mode.name)
        }
    }
}
