package io.github.loopthread.ferocastclient.util

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class UtilsTest {
    @Test
    fun recognizesCommonVideoExtensionsCaseInsensitively() {
        assertTrue(isVideoFile("Movies/Example.MKV"))
        assertTrue(isVideoFile("shows/episode.mp4"))
        assertFalse(isVideoFile("extras/subtitles.srt"))
    }

    @Test
    fun extractsFileNameFromEitherPathSeparator() {
        assertEquals("episode.mkv", videoFileName("shows/episode.mkv"))
        assertEquals("episode.mkv", videoFileName("shows\\episode.mkv"))
    }

    @Test
    fun progressIsClampedAndHandlesUnknownTotals() {
        assertEquals(0, percent(10, 0))
        assertEquals(50, percent(5, 10))
        assertEquals(100, percent(20, 10))
    }

    @Test
    fun formatsSpeedWithoutPlatformSpecificFormatting() {
        assertEquals("—", formatSpeed(0.0))
        assertEquals("2 Mb/s", formatSpeed(2.0))
        assertEquals("2.3 Mb/s", formatSpeed(2.34))
    }
}
