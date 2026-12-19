package io.github.loopthread.ferocastclient.player

import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Platform
import com.sun.jna.Pointer
import com.sun.jna.ptr.PointerByReference

internal interface LibMpv : Library {
    fun mpv_create(): Pointer?
    fun mpv_initialize(ctx: Pointer): Int
    fun mpv_terminate_destroy(ctx: Pointer)
    fun mpv_set_option_string(ctx: Pointer, name: String, data: String): Int
    fun mpv_set_property_string(ctx: Pointer, name: String, data: String): Int
    fun mpv_get_property_string(ctx: Pointer, name: String): Pointer?
    fun mpv_get_property(ctx: Pointer, name: String, format: Int, data: Pointer): Int
    fun mpv_command(ctx: Pointer, args: Pointer): Int
    fun mpv_wait_event(ctx: Pointer, timeout: Double): Pointer
    fun mpv_free(data: Pointer)
    fun mpv_error_string(error: Int): Pointer?
    fun mpv_render_context_create(res: PointerByReference, ctx: Pointer, params: Pointer): Int
    fun mpv_render_context_update(ctx: Pointer): Long
    fun mpv_render_context_render(ctx: Pointer, params: Pointer): Int
    fun mpv_render_context_report_swap(ctx: Pointer)
    fun mpv_render_context_free(ctx: Pointer)
}

internal class MpvException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)

internal class MpvUnavailableException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)

internal interface LibC : Library {
    fun setlocale(category: Int, locale: String): Pointer?
}

internal object MpvLibraryLoader {
    private const val EXPLICIT_PATH_PROPERTY = "ferocast.mpv.library"
    private const val EXPLICIT_PATH_ENV = "FEROCAST_MPV_LIBRARY"

    private val localeReady: Unit by lazy {
        // libmpv refuses to create a player unless LC_NUMERIC is "C". The JVM does not
        // initialise the C locale from the process environment, so set it before first use.
        val category = if (Platform.isLinux()) 1 else 4 // LC_NUMERIC: glibc vs macOS/Windows CRT
        val names = if (Platform.isWindows()) listOf("ucrtbase", "msvcrt") else listOf("c")
        for (name in names) {
            val result = runCatching {
                Native.load(name, LibC::class.java).setlocale(category, "C")
            }.getOrNull()
            if (result != null) break
        }
    }

    fun load(): LibMpv {
        localeReady
        val explicit = System.getProperty(EXPLICIT_PATH_PROPERTY)?.takeIf { it.isNotBlank() }
            ?: System.getenv(EXPLICIT_PATH_ENV)?.takeIf { it.isNotBlank() }
        val bundled = explicit ?: NativeBundle.extractLibMpv()?.absolutePath
        val libraryName = bundled ?: "mpv"
        return try {
            Native.load(libraryName, LibMpv::class.java)
        } catch (e: LinkageError) {
            throw MpvUnavailableException(unavailableMessage(e), e)
        } catch (e: RuntimeException) {
            throw MpvUnavailableException(unavailableMessage(e), e)
        }
    }

    private fun unavailableMessage(cause: Throwable): String {
        val detail = cause.message
            ?.lineSequence()
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() && !it.startsWith("Native library") && !it.startsWith("at ") }
            ?.take(2)
            ?.joinToString(" ")
            ?.takeIf { it.isNotBlank() }
        val suffix = detail?.let { ": $it" }.orEmpty()
        return "Could not load libmpv$suffix. Install an LGPL libmpv build or set $EXPLICIT_PATH_ENV to its library path."
    }
}
