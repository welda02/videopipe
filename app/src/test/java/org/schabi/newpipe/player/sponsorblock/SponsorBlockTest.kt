/*
 * SPDX-FileCopyrightText: 2026 VideoPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.player.sponsorblock

import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SponsorBlockTest {
    private val json = """
        [
          {"videoID": "other", "segments": [
            {"category": "sponsor", "actionType": "skip", "segment": [1, 2], "UUID": "a"}
          ]},
          {"videoID": "dQw4w9WgXcQ", "segments": [
            {"category": "selfpromo", "actionType": "skip", "segment": [90, 100.5], "UUID": "b"},
            {"category": "sponsor", "actionType": "skip", "segment": [10.25, 30], "UUID": "c"},
            {"category": "sponsor", "actionType": "mute", "segment": [40, 50], "UUID": "d"},
            {"category": "sponsor", "actionType": "skip", "segment": [60, 60], "UUID": "e"},
            {"category": "sponsor", "actionType": "skip", "segment": [70], "UUID": "f"},
            {"category": "intro", "actionType": "skip", "segment": [0, 5], "UUID": "g"}
          ]}
        ]
    """.trimIndent()

    private fun sponsor(startMs: Long, endMs: Long) = SponsorSegment("sponsor", startMs, endMs)

    @Test
    fun `Only valid segments of the video and of the chosen categories are kept`() {
        assertEquals(
            listOf(sponsor(10_250, 30_000), SponsorSegment("selfpromo", 90_000, 100_500)),
            SponsorBlockApi.parse(json, "dQw4w9WgXcQ", setOf("sponsor", "selfpromo"))
        )
        assertTrue(SponsorBlockApi.parse("[]", "dQw4w9WgXcQ", setOf("sponsor")).isEmpty())
        assertThrows(IOException::class.java) {
            SponsorBlockApi.parse("<html>", "dQw4w9WgXcQ", setOf("sponsor"))
        }
    }

    @Test
    fun `The video id is not sent to the server`() {
        val url = SponsorBlockApi.buildUrl("dQw4w9WgXcQ", setOf("sponsor", "intro"))
        assertFalse(url.toString().contains("dQw4w9WgXcQ"))
        // echo -n dQw4w9WgXcQ | sha256sum | head -c 4
        assertEquals("5f6b", url.pathSegments.last())
        assertEquals("""["intro","sponsor"]""", url.queryParameter("categories"))
        assertEquals("""["skip"]""", url.queryParameter("actionTypes"))
    }

    @Test
    fun `A segment is skipped once until the video restarts`() {
        val tracker = SkipTracker(listOf(sponsor(10_000, 30_000)))
        assertTrue(tracker.skipAt(9_999).isEmpty())
        assertEquals(1L, tracker.timeToNextSegment(9_999))
        assertEquals(listOf(sponsor(10_000, 30_000)), tracker.skipAt(10_000))

        // the user sought back
        assertNull(tracker.timeToNextSegment(9_000))
        assertTrue(tracker.skipAt(15_000).isEmpty())

        tracker.reset()
        assertEquals(1, tracker.skipAt(15_000).size)
    }

    @Test
    fun `Overlapping and adjacent segments are skipped together`() {
        val segments = listOf(sponsor(0, 10_000), sponsor(5_000, 20_000), sponsor(20_000, 25_000))
        assertEquals(segments, SkipTracker(segments).skipAt(200))
    }

    @Test
    fun `The very end of a segment is not worth a skip`() {
        val tracker = SkipTracker(listOf(sponsor(0, 10_000)))
        assertTrue(tracker.skipAt(9_800).isEmpty())
    }
}
