package io.github.loopthread.ferocastclient.data.storage

import platform.Foundation.NSUserDefaults

actual class PlatformPlaybackProgressStorage : PlaybackProgressStorage {
    actual override fun read(): String? = NSUserDefaults.standardUserDefaults.stringForKey(KEY)

    actual override fun write(value: String?) {
        val defaults = NSUserDefaults.standardUserDefaults
        if (value == null) defaults.removeObjectForKey(KEY) else defaults.setObject(value, KEY)
    }

    private companion object {
        const val KEY = "ferocast_playback_progress"
    }
}
