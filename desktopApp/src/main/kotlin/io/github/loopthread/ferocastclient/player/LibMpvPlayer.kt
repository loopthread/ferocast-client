package io.github.loopthread.ferocastclient.player

import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.ptr.PointerByReference
import java.util.Locale

internal data class MpvPlaybackState(
    val positionSeconds: Double = 0.0,
    val durationSeconds: Double = 0.0,
    val paused: Boolean = false,
    val volume: Double = 100.0,
    val muted: Boolean = false,
    val buffering: Boolean = false,
    val eofReached: Boolean = false,
    val idle: Boolean = true,
)

internal data class MpvVideoFrame(
    val width: Int,
    val height: Int,
    val stride: Int,
    val pixels: ByteArray,
)

internal sealed interface MpvEvent {
    data object FileLoaded : MpvEvent
    data class EndFile(val reason: Int, val error: Int, val message: String?) : MpvEvent
}

/**
 * Thin JNA binding over the libmpv client and software render APIs.
 *
 * The software render target is simple and works on every desktop target, but it is CPU-heavy.
 * An OpenGL render target can replace [renderFrame] later without changing the player UI.
 */
internal class LibMpvPlayer(options: Map<String, String> = emptyMap()) : AutoCloseable {
    private val lib = MpvLibraryLoader.load()
    private val apiLock = Any()
    private val renderLock = Any()
    private val ctx: Pointer
    private val renderCtx: Pointer

    @Volatile
    private var closed = false
    private var buffer: RenderBuffer? = null

    init {
        check(Native.POINTER_SIZE == 8) { "libmpv desktop binding only supports 64-bit targets" }
        val handle = lib.mpv_create() ?: throw MpvException("libmpv could not create a player instance")
        try {
            configureOptions(handle)
            options.forEach { (name, value) ->
                checkResult(handle, lib.mpv_set_option_string(handle, name, value), "setting option $name")
            }
            checkResult(handle, lib.mpv_initialize(handle), "initializing libmpv")
            ctx = handle
            renderCtx = createRenderContext(handle)
        } catch (t: Throwable) {
            lib.mpv_terminate_destroy(handle)
            throw t
        }
    }

    private fun configureOptions(handle: Pointer) {
        val required = listOf(
            "config" to "no",
            "terminal" to "no",
            "idle" to "yes",
            "vo" to "libmpv",
            "osd-level" to "0",
            "osd-on-seek" to "no",
            "sub-auto" to "no",
            "audio-display" to "no",
            "input-default-bindings" to "no",
            "input-vo-keyboard" to "no",
            "keep-open" to "yes",
        )
        for ((name, value) in required) {
            val result = lib.mpv_set_option_string(handle, name, value)
            if (result < 0) checkResult(handle, result, "setting option $name")
        }
        // Optional tuning: older or minimal LGPL builds may not know every option.
        val optional = listOf(
            "osc" to "no",
            "hwdec" to "auto-safe",
            "video-timing-offset" to "0",
            "sw-fast" to "yes",
            "user-agent" to "Ferocast Desktop",
            "audio-client-name" to "Ferocast Client",
        )
        for ((name, value) in optional) {
            lib.mpv_set_option_string(handle, name, value)
        }
    }

    private fun createRenderContext(handle: Pointer): Pointer {
        val apiType = Memory(4)
        apiType.setString(0, "sw")
        val params = Memory(RENDER_PARAM_STRIDE * 2)
        writeRenderParam(params, 0, RENDER_PARAM_API_TYPE, apiType)
        writeRenderParam(params, 1, 0, null)
        val out = PointerByReference()
        checkResult(handle, lib.mpv_render_context_create(out, handle, params), "creating render context")
        return out.value ?: throw MpvException("libmpv returned no render context")
    }

    fun load(url: String, startSeconds: Double) {
        synchronized(apiLock) {
            val handle = requireOpen()
            val start = startSeconds.coerceAtLeast(0.0).let {
                if (it.isFinite()) String.format(Locale.US, "%.3f", it) else "0"
            }
            lib.mpv_set_property_string(handle, "start", start)
            lib.mpv_set_property_string(handle, "pause", "no")
            command(handle, "loadfile", url, "replace")
        }
    }

    fun setPaused(paused: Boolean) {
        synchronized(apiLock) {
            if (closed) return
            lib.mpv_set_property_string(ctx, "pause", if (paused) "yes" else "no")
        }
    }

    fun seekTo(seconds: Double) {
        if (!seconds.isFinite()) return
        synchronized(apiLock) {
            if (closed) return
            runCatching { command(ctx, "seek", String.format(Locale.US, "%.3f", seconds.coerceAtLeast(0.0)), "absolute+exact") }
        }
    }

    fun seekBy(deltaSeconds: Double) {
        if (!deltaSeconds.isFinite()) return
        synchronized(apiLock) {
            if (closed) return
            runCatching { command(ctx, "seek", String.format(Locale.US, "%.3f", deltaSeconds), "relative+exact") }
        }
    }

    fun setVolume(volume: Double) {
        synchronized(apiLock) {
            if (closed) return
            lib.mpv_set_property_string(ctx, "volume", String.format(Locale.US, "%.2f", volume.coerceIn(0.0, 100.0)))
        }
    }

    fun setMuted(muted: Boolean) {
        synchronized(apiLock) {
            if (closed) return
            lib.mpv_set_property_string(ctx, "mute", if (muted) "yes" else "no")
        }
    }

    fun replay() {
        synchronized(apiLock) {
            if (closed) return
            runCatching { command(ctx, "seek", "0", "absolute+exact") }
            lib.mpv_set_property_string(ctx, "pause", "no")
        }
    }

    fun drainEvents(): List<MpvEvent> {
        synchronized(apiLock) {
            if (closed) return emptyList()
            val events = mutableListOf<MpvEvent>()
            while (true) {
                val event = lib.mpv_wait_event(ctx, 0.0)
                val id = event.getInt(0)
                if (id == 0) break
                when (id) {
                    MPV_EVENT_FILE_LOADED -> events += MpvEvent.FileLoaded
                    MPV_EVENT_END_FILE -> {
                        val data = event.getPointer(EVENT_DATA_OFFSET) ?: continue
                        val reason = data.getInt(0)
                        val error = data.getInt(4)
                        val message = if (error < 0) errorString(error) else null
                        events += MpvEvent.EndFile(reason, error, message)
                    }
                }
            }
            return events
        }
    }

    fun snapshot(): MpvPlaybackState {
        synchronized(apiLock) {
            if (closed) return MpvPlaybackState()
            val position = getDouble("time-pos") ?: 0.0
            val duration = getDouble("duration") ?: 0.0
            val paused = getFlag("pause") ?: false
            val volume = getDouble("volume") ?: 100.0
            val muted = getFlag("mute") ?: false
            val buffering = getFlag("paused-for-cache") ?: false
            val eof = getFlag("eof-reached") ?: false
            val idle = getFlag("idle-active") ?: true
            return MpvPlaybackState(
                positionSeconds = if (position.isFinite()) position.coerceAtLeast(0.0) else 0.0,
                durationSeconds = if (duration.isFinite()) duration.coerceAtLeast(0.0) else 0.0,
                paused = paused,
                volume = volume.coerceIn(0.0, 100.0),
                muted = muted,
                buffering = buffering,
                eofReached = eof,
                idle = idle,
            )
        }
    }

    /**
     * Draws the latest video frame at the requested surface size. Returns null when no frame
     * needs rendering. Must be called from a single render worker.
     */
    fun renderFrame(width: Int, height: Int): MpvVideoFrame? {
        if (width <= 0 || height <= 0) return null
        synchronized(renderLock) {
            if (closed) return null
            val flags = lib.mpv_render_context_update(renderCtx)
            val current = ensureBuffer(width, height)
            val resized = current !== buffer
            buffer = current
            if ((flags and MPV_RENDER_UPDATE_FRAME) == 0L && !resized) return null
            current.updateSize(width, height)
            val status = lib.mpv_render_context_render(renderCtx, current.params)
            if (status < 0) {
                throw MpvException("Could not render video: ${errorString(status)}")
            }
            lib.mpv_render_context_report_swap(renderCtx)
            val pixels = current.alignedPointer.getByteArray(0, current.stride * height)
            return MpvVideoFrame(width, height, current.stride, pixels)
        }
    }

    private fun ensureBuffer(width: Int, height: Int): RenderBuffer {
        val existing = buffer
        if (existing != null && existing.width == width && existing.height == height) return existing
        return RenderBuffer(width, height)
    }

    private fun getDouble(name: String): Double? {
        val out = Memory(8)
        return if (lib.mpv_get_property(ctx, name, MPV_FORMAT_DOUBLE, out) >= 0) out.getDouble(0) else null
    }

    private fun getFlag(name: String): Boolean? {
        val out = Memory(4)
        return if (lib.mpv_get_property(ctx, name, MPV_FORMAT_FLAG, out) >= 0) out.getInt(0) != 0 else null
    }

    private fun requireOpen(): Pointer {
        check(!closed) { "Player is closed" }
        return ctx
    }

    private fun command(handle: Pointer, vararg args: String): Int {
        val strings = args.map { arg ->
            val bytes = arg.toByteArray(Charsets.UTF_8)
            Memory((bytes.size + 1).toLong()).apply {
                write(0, bytes, 0, bytes.size)
                setByte(bytes.size.toLong(), 0)
            }
        }
        val pointerSize = Native.POINTER_SIZE.toLong()
        val argv = Memory((strings.size + 1).toLong() * pointerSize)
        strings.forEachIndexed { index, memory ->
            argv.setPointer(index * pointerSize, memory)
        }
        argv.setPointer(strings.size * pointerSize, null)
        val result = lib.mpv_command(handle, argv)
        if (result < 0) checkResult(handle, result, "command ${args.firstOrNull().orEmpty()}")
        return result
    }

    private fun checkResult(handle: Pointer, result: Int, action: String) {
        if (result < 0) {
            throw MpvException("libmpv failed while $action: ${errorString(result)}")
        }
    }

    private fun errorString(code: Int): String =
        lib.mpv_error_string(code)?.getString(0) ?: "error $code"

    override fun close() {
        synchronized(renderLock) {
            synchronized(apiLock) {
                if (closed) return
                closed = true
                buffer = null
                lib.mpv_render_context_free(renderCtx)
                lib.mpv_terminate_destroy(ctx)
            }
        }
    }

    private inner class RenderBuffer(val width: Int, val height: Int) {
        val stride: Int = ((width * 4 + 63) / 64) * 64
        private val pixelMemory = Memory(stride.toLong() * height + ALIGNMENT)
        val alignedPointer: Pointer = Pointer(
            alignUp(Pointer.nativeValue(pixelMemory), ALIGNMENT.toLong()),
        )

        private val sizeMemory = Memory(8)
        private val formatMemory = Memory(5).apply { setString(0, "rgb0") }
        private val strideMemory = Memory(8)
        val params: Memory = Memory(RENDER_PARAM_STRIDE * 5)

        init {
            updateSize(width, height)
            writeRenderParam(params, 0, RENDER_PARAM_SW_SIZE, sizeMemory)
            writeRenderParam(params, 1, RENDER_PARAM_SW_FORMAT, formatMemory)
            writeRenderParam(params, 2, RENDER_PARAM_SW_STRIDE, strideMemory)
            writeRenderParam(params, 3, RENDER_PARAM_SW_POINTER, alignedPointer)
            writeRenderParam(params, 4, 0, null)
        }

        fun updateSize(width: Int, height: Int) {
            sizeMemory.setInt(0, width)
            sizeMemory.setInt(4, height)
            strideMemory.setLong(0, stride.toLong())
        }
    }

    private companion object {
        const val ALIGNMENT = 64

        const val MPV_FORMAT_FLAG = 3
        const val MPV_FORMAT_DOUBLE = 5

        const val MPV_EVENT_END_FILE = 7
        const val MPV_EVENT_FILE_LOADED = 8
        const val EVENT_ID_OFFSET = 0
        const val EVENT_DATA_OFFSET = 16L

        const val RENDER_PARAM_API_TYPE = 1
        const val RENDER_PARAM_SW_SIZE = 17
        const val RENDER_PARAM_SW_FORMAT = 18
        const val RENDER_PARAM_SW_STRIDE = 19
        const val RENDER_PARAM_SW_POINTER = 20
        const val RENDER_PARAM_STRIDE = 16L
        const val MPV_RENDER_UPDATE_FRAME = 1L

        fun writeRenderParam(params: Memory, index: Int, type: Int, data: Pointer?) {
            val offset = index * RENDER_PARAM_STRIDE
            params.setInt(offset, type)
            params.setPointer(offset + 8, data)
        }

        fun alignUp(value: Long, alignment: Long): Long = (value + alignment - 1) and -alignment
    }
}
