/*
 * SPDX-FileCopyrightText: 2026 VideoPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.shorts

import java.io.Serializable
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.VideoStream
import org.schabi.newpipe.util.StreamTypeUtil
import org.schabi.newpipe.util.image.ImageStrategy

/** The little that has to be known about a short before it is loaded. */
data class Short(
    val serviceId: Int,
    val url: String,
    val title: String,
    val uploader: String,
    val thumbnailUrl: String?
) : Serializable {
    /** The same short has different urls, depending on where it was found. */
    val id: String
        get() = runCatching {
            NewPipe.getService(serviceId).streamLHFactory.getId(url)
        }.getOrDefault(url)

    companion object {
        private const val serialVersionUID = 1L
        private const val MAX_DURATION_SECONDS = 180L

        @JvmStatic
        fun of(item: StreamInfoItem) = Short(
            item.serviceId,
            item.url,
            item.name.orEmpty(),
            item.uploaderName.orEmpty(),
            ImageStrategy.choosePreferredImage(item.thumbnails)
        )

        @JvmStatic
        fun of(info: StreamInfo) = Short(
            info.serviceId,
            info.url,
            info.name.orEmpty(),
            info.uploaderName.orEmpty(),
            ImageStrategy.choosePreferredImage(info.thumbnails)
        )

        /** Lists tell which items are shorts, but the page of a video does not. */
        @JvmStatic
        fun isShort(info: StreamInfo): Boolean = info.isShortFormContent ||
            info.serviceId == ServiceList.YouTube.serviceId &&
            !StreamTypeUtil.isLiveStream(info.streamType) &&
            looksLikeShort(info.duration, info.videoOnlyStreams + info.videoStreams)

        fun looksLikeShort(durationSeconds: Long, streams: List<VideoStream>): Boolean = durationSeconds in 1..MAX_DURATION_SECONDS &&
            streams.firstOrNull { it.width > 0 && it.height > 0 }
                ?.let { it.height > it.width } == true
    }
}
