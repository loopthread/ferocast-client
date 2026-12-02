package io.github.loopthread.ferocastclient.data.storage

import android.content.Context
import io.github.loopthread.ferocastclient.data.storage.AppContextHolder

actual class PlatformPlaybackProgressStorage : PlaybackProgressStorage {
    private val preferences get() = AppContextHolder.context
        ?.getSharedPreferences("ferocast_playback_progress", Context.MODE_PRIVATE)

    actual override fun read(): String? = preferences?.getString(KEY, null)

    actual override fun write(value: String?) {
        val editor = preferences?.edit() ?: return
        if (value == null) editor.remove(KEY) else editor.putString(KEY, value)
        editor.commit()
    }

    private companion object {
        const val KEY = "pending"
    }
}
