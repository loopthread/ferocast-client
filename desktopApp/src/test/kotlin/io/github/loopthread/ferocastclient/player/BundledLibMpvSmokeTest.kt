package io.github.loopthread.ferocastclient.player

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * End-to-end check of the bundled libmpv: it must load with no explicit library override,
 * play a real media file, and produce video frames through the software renderer.
 *
 * Skipped when no native bundle is staged, so a plain `:desktopApp:test` still works.
 */
class BundledLibMpvSmokeTest {
    @Test
    fun bundledLibMpvPlaysAndRenders() {
        assumeTrue("FEROCAST_MPV_LIBRARY must not be set", System.getenv("FEROCAST_MPV_LIBRARY").isNullOrBlank())
        assumeTrue("ferocast.mpv.library must not be set", System.getProperty("ferocast.mpv.library").isNullOrBlank())
        val platform = NativeBundle.platformId()
        assumeTrue("unsupported platform", platform != null)
        assumeTrue(
            "no native libmpv bundle staged for $platform",
            javaClass.getResource("/native/$platform/manifest.txt") != null,
        )
        val media = File(requireNotNull(javaClass.getResource("/fixtures/sample.mp4")).toURI())

        LibMpvPlayer(options = mapOf("ao" to "null")).use { player ->
            player.load(media.absolutePath, 0.0)
            val deadline = System.currentTimeMillis() + 20_000
            var frame: MpvVideoFrame? = null
            while (frame == null && System.currentTimeMillis() < deadline) {
                player.drainEvents()
                frame = player.renderFrame(320, 240)
                if (frame == null) Thread.sleep(16)
            }

            assertNotNull("libmpv did not render a video frame", frame)
            var duration = player.snapshot().durationSeconds
            while (duration <= 0.0 && System.currentTimeMillis() < deadline) {
                Thread.sleep(50)
                duration = player.snapshot().durationSeconds
            }
            assertTrue("libmpv reported no duration", duration > 0.0)
        }
    }
}
