package io.github.loopthread.ferocastclient.data.updater

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReleaseVersionTest {
    @Test
    fun parsesSemanticVersionsWithOptionalVPrefix() {
        assertEquals(ReleaseVersion(1, 2, 3), parseReleaseVersion("v1.2.3"))
        assertEquals(ReleaseVersion(1, 2, 3), parseReleaseVersion("1.2.3"))
        assertEquals("1.2.3", parseReleaseVersion("1.2.3").toString())
    }

    @Test
    fun parsesPreReleaseAndBuildMetadata() {
        assertEquals(ReleaseVersion(1, 0, 0, "rc.1", "20260101"), parseReleaseVersion("v1.0.0-rc.1+20260101"))
        assertEquals("1.0.0-rc.1+20260101", parseReleaseVersion("1.0.0-rc.1+20260101").toString())
    }

    @Test
    fun ordersBySemVerPrecedence() {
        assertTrue(parseReleaseVersion("1.0.0")!! > parseReleaseVersion("1.0.0-rc.1")!!)
        assertTrue(parseReleaseVersion("1.0.0-rc.1")!! < parseReleaseVersion("1.0.0-rc.2")!!)
        assertTrue(parseReleaseVersion("1.0.0-rc.2")!! < parseReleaseVersion("1.0.0")!!)
        assertTrue(parseReleaseVersion("1.2.3")!! > parseReleaseVersion("1.2.2")!!)
        assertTrue(parseReleaseVersion("2.0.0")!! > parseReleaseVersion("1.9.9")!!)
    }

    @Test
    fun rejectsInvalidVersions() {
        assertNull(parseReleaseVersion(null))
        assertNull(parseReleaseVersion(""))
        assertNull(parseReleaseVersion("1.2"))
        assertNull(parseReleaseVersion("1.2.3.4"))
        assertNull(parseReleaseVersion("v01.2.3"))
        assertNull(parseReleaseVersion("1.02.3"))
        assertNull(parseReleaseVersion("1.2.03"))
        assertNull(parseReleaseVersion("not-a-version"))
    }
}