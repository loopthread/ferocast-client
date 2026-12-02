package io.github.loopthread.ferocastclient.data.storage

/** Durable, non-secret storage for playback checkpoints that still need to reach the server. */
interface PlaybackProgressStorage {
    fun read(): String?
    fun write(value: String?)
}

expect class PlatformPlaybackProgressStorage() : PlaybackProgressStorage {
    override fun read(): String?
    override fun write(value: String?)
}
