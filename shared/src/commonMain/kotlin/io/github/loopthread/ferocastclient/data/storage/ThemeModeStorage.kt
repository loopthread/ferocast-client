package io.github.loopthread.ferocastclient.data.storage

/**
 * The two Ferocast themes. Dark is the signature look from the web UI and the only
 * theme offered on Android TV; Light keeps the same accents on a bright background.
 */
enum class ThemeMode(val displayName: String, val isDark: Boolean) {
    FEROCAST_DARK("Ferocast Dark", true),
    FEROCAST_LIGHT("Ferocast Light", false),
    ;

    companion object {
        val DEFAULT = FEROCAST_DARK

        /**
         * Reads a persisted value, including the names written by the old
         * SYSTEM / LIGHT / DARK theme selector, so existing installs keep a
         * sensible theme instead of falling back to an unexpected one.
         */
        fun fromStoredValue(raw: String?): ThemeMode = when (raw) {
            FEROCAST_DARK.name -> FEROCAST_DARK
            FEROCAST_LIGHT.name -> FEROCAST_LIGHT
            "DARK", "SYSTEM" -> FEROCAST_DARK
            "LIGHT" -> FEROCAST_LIGHT
            else -> DEFAULT
        }
    }
}

/** Stores the non-secret theme preference on every supported platform. */
expect class ThemeModeStorage() {
    fun getMode(): ThemeMode
    fun setMode(mode: ThemeMode)
}
