/*
 * SPDX-FileCopyrightText: 2026 VideoPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.shorts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.stream.VideoStream

class ShortTest {
    private fun stream(width: Int, height: Int): VideoStream = mock(VideoStream::class.java).also {
        `when`(it.width).thenReturn(width)
        `when`(it.height).thenReturn(height)
    }

    @Test
    fun `Only brief upright videos look like shorts`() {
        assertTrue(Short.looksLikeShort(45, listOf(stream(1080, 1920))))
        assertTrue(Short.looksLikeShort(180, listOf(stream(0, 0), stream(720, 1280))))
        assertFalse(Short.looksLikeShort(181, listOf(stream(1080, 1920))))
        assertFalse(Short.looksLikeShort(45, listOf(stream(1920, 1080))))
        assertFalse(Short.looksLikeShort(45, listOf(stream(0, 0))))
        assertFalse(Short.looksLikeShort(0, listOf(stream(1080, 1920))))
        assertFalse(Short.looksLikeShort(45, emptyList()))
    }

    @Test
    fun `The same short is recognized by different urls`() {
        fun short(url: String) = Short(ServiceList.YouTube.serviceId, url, "", "", null)
        assertEquals(
            short("https://www.youtube.com/watch?v=dQw4w9WgXcQ").id,
            short("https://www.youtube.com/shorts/dQw4w9WgXcQ").id
        )
    }

    @Test
    fun `The page is only filled if little is cut off`() {
        assertTrue(ShortsAdapter.shouldFill(9 / 16f, 9 / 17f))
        assertFalse(ShortsAdapter.shouldFill(9 / 16f, 9 / 20f))
        assertFalse(ShortsAdapter.shouldFill(9 / 16f, 16 / 10f))
    }
}
