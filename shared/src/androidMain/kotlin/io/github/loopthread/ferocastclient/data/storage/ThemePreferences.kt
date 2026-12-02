package io.github.loopthread.ferocastclient.data.storage

import android.content.Context
import android.content.SharedPreferences

object ThemePreferences {
    private const val FILE = "ferocast_prefs"
    private const val KEY = "theme_mode"

    /** Returns the raw stored name so legacy SYSTEM/LIGHT/DARK values can be migrated. */
    fun getStoredMode(context: Context?): String? {
        val ctx = context ?: AppContextHolder.context ?: return null
        return runCatching { prefs(ctx).getString(KEY, null) }.getOrNull()
    }

    fun setMode(context: Context?, mode: ThemeMode) {
        val ctx = context ?: AppContextHolder.context ?: return
        runCatching {
            prefs(ctx).edit().putString(KEY, mode.name).apply()
        }
    }

    private fun prefs(ctx: Context): SharedPreferences =
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
}
