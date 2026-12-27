package org.schabi.newpipe.local

import java.time.OffsetDateTime
import java.time.ZoneOffset
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.schabi.newpipe.database.stream.model.StreamEntity
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.local.feed.item.StreamItem

class UpcomingStreamTest {
    private val now = OffsetDateTime.of(2026, 12, 27, 12, 0, 0, 0, ZoneOffset.UTC)

    private fun isUpcoming(date: OffsetDateTime?, type: StreamType = StreamType.VIDEO_STREAM) = StreamItem.isUpcoming(
        StreamEntity(
            serviceId = 0,
            url = "url",
            title = "title",
            streamType = type,
            duration = 0,
            uploader = "uploader",
            uploadDate = date
        ),
        now
    )

    @Test
    fun `only videos that have yet to start are upcoming`() {
        assertTrue(isUpcoming(now.plusHours(1)))
        assertFalse(isUpcoming(now.minusHours(1)))
        assertFalse(isUpcoming(null))
        assertFalse(isUpcoming(now.plusHours(1), StreamType.LIVE_STREAM))
    }
}
