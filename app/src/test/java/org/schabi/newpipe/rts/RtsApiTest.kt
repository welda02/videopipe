/*
 * SPDX-FileCopyrightText: 2026 VideoPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.rts

import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class RtsApiTest {
    private fun composition(chapter: String) = RtsApi.parse(
        """{"chapterUrn":"urn:rts:video:1","chapterList":[{"urn":"urn:rts:video:1",$chapter}]}"""
    )

    private fun stream(vararg resources: String) = RtsApi.parseStream(composition(""""resourceList":[${resources.joinToString()}]"""))

    @Test
    fun `Channels are read`() {
        val json = """{"mediaList":[{"urn":"urn:rts:video:3608506","title":"RTS 1",
            "imageUrl":"https://img.rts.ch/1","blockReason":"GEOBLOCK"},{"title":"No urn"}]}"""
        assertEquals(
            listOf(RtsChannel("urn:rts:video:3608506", "RTS 1", "https://img.rts.ch/1")),
            RtsApi.parseChannels(RtsApi.parse(json))
        )
    }

    @Test
    fun `Blocked streams are reported`() {
        val error = assertThrows(RtsBlockedException::class.java) {
            RtsApi.parseStream(composition(""""blockReason":"GEOBLOCK""""))
        }
        assertTrue(error.isOutsideSwitzerland)
    }

    @Test
    fun `Unprotected streams in the best quality are preferred`() {
        val sd = """{"url":"sd","quality":"SD","streaming":"HLS","tokenType":"NONE"}"""
        val dash = """{"url":"dash","quality":"HD","streaming":"DASH","tokenType":"NONE"}"""
        val hls = """{"url":"hls","quality":"HD","streaming":"HLS","tokenType":"NONE"}"""
        assertEquals(RtsStream("hls", false, null, false), stream(sd, dash, hls))
    }

    @Test
    fun `Only Widevine is supported for protected streams`() {
        val fairplay = """{"url":"a","quality":"HD","streaming":"HLS",
            "drmList":[{"type":"FAIRPLAY","licenseUrl":"f"}]}"""
        val widevine = """{"url":"b","quality":"HD","streaming":"DASH","tokenType":"AKAMAI",
            "drmList":[{"type":"PLAYREADY","licenseUrl":"p"},{"type":"WIDEVINE","licenseUrl":"w"}]}"""
        assertEquals(RtsStream("b", true, "w", true), stream(fairplay, widevine))
        assertThrows(IOException::class.java) { stream(fairplay) }
    }
}
