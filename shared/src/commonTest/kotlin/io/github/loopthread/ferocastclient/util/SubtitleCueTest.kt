package io.github.loopthread.ferocastclient.util

import io.github.loopthread.ferocastclient.data.model.parseSubtitleTracks
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SubtitleCueTest {
    @Test
    fun parsesWebVttAndSrtTimingAndStripsMarkup() {
        val webVtt = """
            WEBVTT

            cue-1
            00:01.000 --> 00:03.500 align:start
            Hello <b>world</b>
            second line

            01:02:03,250 --> 01:02:05,000
            Later &amp; done
        """.trimIndent()
        val cues = parseSubtitleCues(webVtt)
        assertEquals(2, cues.size)
        assertEquals("Hello world\nsecond line", cues.textAt(2.0))
        assertEquals("Later & done", cues.textAt(3_724.0))
        assertNull(cues.textAt(10.0))
    }

    @Test
    fun parsesServerSubtitleTrackArray() {
        val element = Json.parseToJsonElement(
            """[{"index":2,"name":"English","title":"English CC","lang":"eng","format":"vtt","url":"/subs/x"}]"""
        )
        val tracks = parseSubtitleTracks(element)
        assertEquals(1, tracks.size)
        assertEquals(2, tracks.single().index)
        assertEquals("English CC", tracks.single().label)
        assertTrue(parseSubtitleTracks(Json.parseToJsonElement("{}")).isEmpty())
    }
}
