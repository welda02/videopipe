/*
 * SPDX-FileCopyrightText: 2026 VideoPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.player.sponsorblock

/**
 * Decides where to continue when a segment is reached. Every segment is skipped only once, so that
 * the user can seek back to watch it.
 */
class SkipTracker(val segments: List<SponsorSegment>) {
    private val skipped = mutableSetOf<SponsorSegment>()

    /**
     * @return the segments to skip at the position, which are from now on considered to be skipped;
     * there may be several, as segments can overlap or follow each other
     */
    fun skipAt(positionMs: Long): List<SponsorSegment> {
        val toSkip = mutableListOf<SponsorSegment>()
        var position = positionMs
        while (true) {
            val segment = segments.firstOrNull {
                it !in skipped && position >= it.startMs && position < it.endMs
            } ?: break
            skipped += segment
            if (segment.endMs - position >= MIN_SKIP_MS) {
                toSkip += segment
                position = segment.endMs
            }
        }
        return toSkip
    }

    /** @return how long until the next segment that is going to be skipped, null if there is none */
    fun timeToNextSegment(positionMs: Long): Long? = segments
        .filter { it !in skipped && it.startMs > positionMs }
        .minOfOrNull { it.startMs - positionMs }

    /** The video starts over: skip everything again. */
    fun reset() = skipped.clear()

    companion object {
        /** It is not worth interrupting the playback for less than this. */
        const val MIN_SKIP_MS = 500L
    }
}
