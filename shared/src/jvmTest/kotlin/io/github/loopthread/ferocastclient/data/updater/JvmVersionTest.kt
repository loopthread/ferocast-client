package io.github.loopthread.ferocastclient.data.updater

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class JvmVersionTest {
    @Test
    fun generatedDesktopVersionIsComparable() {
        val version = parseReleaseVersion(currentAppVersion())

        assertNotNull(version)
        assertEquals(currentAppVersion(), version.toString())
    }
}
