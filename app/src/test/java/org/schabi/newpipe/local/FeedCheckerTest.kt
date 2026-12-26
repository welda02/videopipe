package org.schabi.newpipe.local

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.schabi.newpipe.local.feed.service.FeedChecker

class FeedCheckerTest {
    @Test
    fun `the same video has the same id whatever its url`() {
        listOf(
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
            "https://www.youtube.com/watch?list=x&v=dQw4w9WgXcQ&t=3",
            "https://www.youtube.com/shorts/dQw4w9WgXcQ",
            "https://www.youtube.com/live/dQw4w9WgXcQ",
            "https://youtu.be/dQw4w9WgXcQ"
        ).forEach { assertEquals("dQw4w9WgXcQ", FeedChecker.videoId(it)) }
        assertEquals("https://example.com/a", FeedChecker.videoId("https://example.com/a"))
    }

    @Test
    fun `the signature only depends on the channel and its videos`() {
        val signature = FeedChecker.signatureOf("channel", listOf("a", "b"))
        assertEquals(signature, FeedChecker.signatureOf("channel", listOf("b", "a")))
        assertNotEquals(signature, FeedChecker.signatureOf("channel", listOf("a", "c")))
        assertNotEquals(signature, FeedChecker.signatureOf("channel", listOf("a")))
        assertNotEquals(signature, FeedChecker.signatureOf("other", listOf("a", "b")))
    }
}
