package io.github.loopthread.ferocastclient.player

import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Platform
import com.sun.jna.Pointer
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

/**
 * Extracts the native libmpv bundle shipped with the desktop app and makes its sibling
 * libraries discoverable by the platform loader.
 *
 * Bundled libraries are packaged under `native/<platform>/` with a manifest that names the
 * entry library. They are extracted under the user's Ferocast data directory, keyed by the
 * manifest hash so an app update stages a fresh copy instead of overwriting a loaded one.
 */
internal object NativeBundle {
    private const val RESOURCE_ROOT = "native"
    private const val MANIFEST = "manifest.txt"
    private const val LIBRARY_PREFIX = "library="

    /** Absolute path to the bundled libmpv, or null when no bundle ships for this platform. */
    fun extractLibMpv(): File? {
        val platform = platformId() ?: return null
        val resourceDir = "$RESOURCE_ROOT/$platform"
        val manifest = readResource(resourceDir, MANIFEST)?.decodeToString() ?: return null
        val lines = manifest.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        val libraryName = lines.firstOrNull { it.startsWith(LIBRARY_PREFIX) }
            ?.removePrefix(LIBRARY_PREFIX)
            ?.takeIf { it.isNotBlank() }
            ?: return null
        val files = lines.filterNot { it.startsWith(LIBRARY_PREFIX) }.mapNotNull { line ->
            val parts = line.split(' ', limit = 2)
            if (parts.size != 2) null else parts[1].trim() to parts[0]
        }
        if (files.none { it.first == libraryName }) return null

        val key = sha256(manifest.toByteArray()).take(16)
        val platformRoot = File(File(System.getProperty("user.home"), ".ferocast/native"), platform)
        val targetDir = File(platformRoot, key)
        if (!File(targetDir, libraryName).isFile) {
            try {
                extract(resourceDir, files, targetDir)
            } catch (_: Exception) {
                // A corrupt or incomplete bundle falls back to the system loader.
                return null
            }
        }
        // Drop bundles from earlier app versions; they can no longer be in use.
        platformRoot.listFiles()?.forEach { dir ->
            if (dir != targetDir) dir.deleteRecursively()
        }
        prepareSearchPath(targetDir)
        return File(targetDir, libraryName)
    }

    fun platformId(): String? {
        val os = System.getProperty("os.name").orEmpty().lowercase()
        val arch = System.getProperty("os.arch").orEmpty().lowercase()
        val osPart = when {
            os.contains("win") -> "windows"
            os.contains("mac") || os.contains("darwin") -> "macos"
            os.contains("linux") -> "linux"
            else -> return null
        }
        val archPart = when (arch) {
            "amd64", "x86_64", "x86-64" -> "x86_64"
            "aarch64", "arm64" -> "aarch64"
            else -> return null
        }
        return "$osPart-$archPart"
    }

    private fun extract(resourceDir: String, files: List<Pair<String, String>>, targetDir: File) {
        targetDir.parentFile?.mkdirs()
        val tempDir = Files.createTempDirectory(targetDir.parentFile.toPath(), "ferocast-native-").toFile()
        try {
            for ((name, expectedHash) in files) {
                val bytes = readResource(resourceDir, name)
                    ?: throw IllegalStateException("Missing bundled native file $name")
                if (sha256(bytes) != expectedHash) {
                    throw IllegalStateException("Bundled native file $name failed its hash check")
                }
                val out = File(tempDir, name)
                out.writeBytes(bytes)
                makeExecutable(out)
            }
            try {
                Files.move(tempDir.toPath(), targetDir.toPath(), StandardCopyOption.ATOMIC_MOVE)
            } catch (e: Exception) {
                // Another process may have staged the same bundle first.
                if (!targetDir.isDirectory) throw e
            }
        } finally {
            tempDir.deleteRecursively()
        }
    }

    private fun readResource(resourceDir: String, name: String): ByteArray? =
        NativeBundle::class.java.getResourceAsStream("/$resourceDir/$name")?.use { it.readBytes() }

    private fun makeExecutable(file: File) {
        if (Platform.isWindows()) return
        runCatching { file.setExecutable(true, true) }
    }

    private fun prepareSearchPath(directory: File) {
        val dir = directory.absolutePath
        val existing = System.getProperty("jna.library.path").orEmpty()
        val entries = existing.split(File.pathSeparatorChar).filter { it.isNotBlank() }
        if (dir !in entries) {
            System.setProperty("jna.library.path", (listOf(dir) + entries).joinToString(File.pathSeparator))
        }
        if (Platform.isWindows()) {
            runCatching { Kernel32.INSTANCE.SetDefaultDllDirectories(LOAD_LIBRARY_SEARCH_DEFAULT_DIRS) }
            runCatching { Kernel32.INSTANCE.AddDllDirectory(dir) }
        }
        preloadDependencies(directory)
    }

    /**
     * Loads sibling libraries before the entry library so their sonames are already registered
     * in the process. This is what lets libmpv find the bundled FFmpeg libraries without
     * platform-specific rpath/install-name editing. Libraries are retried until no further
     * progress is possible, which resolves their dependency order automatically.
     */
    private fun preloadDependencies(directory: File) {
        synchronized(preloaded) {
            if (preloaded.isNotEmpty()) return
            val pending = directory.listFiles().orEmpty()
                .filter { it.isFile && isNativeLibrary(it.name) && !it.name.startsWith("libmpv") && !it.name.startsWith("mpv-") }
                .sortedBy { it.name }
                .toMutableList()
            var progress = true
            while (pending.isNotEmpty() && progress) {
                progress = false
                val iterator = pending.iterator()
                while (iterator.hasNext()) {
                    val file = iterator.next()
                    try {
                        System.load(file.absolutePath)
                        preloaded += file.name
                        iterator.remove()
                        progress = true
                    } catch (_: UnsatisfiedLinkError) {
                        // A dependency is not loaded yet; retry after the rest of the round.
                    } catch (_: SecurityException) {
                        iterator.remove()
                    }
                }
            }
        }
    }

    private val preloaded = mutableSetOf<String>()

    private fun isNativeLibrary(name: String): Boolean =
        name.contains(".so") || name.endsWith(".dylib") || name.endsWith(".dll")

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private const val LOAD_LIBRARY_SEARCH_DEFAULT_DIRS = 0x00001000

    private interface Kernel32 : Library {
        fun AddDllDirectory(path: String): Pointer?
        fun SetDefaultDllDirectories(directoryFlags: Int): Boolean

        companion object {
            val INSTANCE: Kernel32 by lazy { Native.load("kernel32", Kernel32::class.java) }
        }
    }
}
