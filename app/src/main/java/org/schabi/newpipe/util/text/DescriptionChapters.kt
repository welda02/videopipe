package org.schabi.newpipe.util.text

import androidx.core.text.HtmlCompat
import org.schabi.newpipe.extractor.stream.Description
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamSegment

/**
 * Finds the chapters that are written in the description of a video, one on each line, for when
 * the service does not provide them itself.
 */
object DescriptionChapters {
    // the same rules as YouTube
    private const val MIN_CHAPTERS = 3
    private const val MIN_LENGTH_SECONDS = 10

    /** Some write when a chapter ends, too: 0:00 - 1:15 Intro. */
    private val END_TIME_REGEX = Regex("""^(\d+:)?\d?\d:\d\d(?!\d)""")

    private val SEPARATORS = charArrayOf(
        ' ', '\t', '\u00a0', '-', '–', '—', ':', '|', '•', '·', '►', '▶', '→', '(', ')', '[', ']'
    )

    /**
     * Adds the chapters of the description to the video if it has none.
     */
    @JvmStatic
    fun addIfMissing(info: StreamInfo): StreamInfo {
        val description = info.description
        if (info.streamSegments.isNullOrEmpty() && description != null && info.duration > 0) {
            val text = if (description.type == Description.Type.HTML) {
                HtmlCompat.fromHtml(description.content, HtmlCompat.FROM_HTML_MODE_LEGACY).toString()
            } else {
                description.content
            }
            info.streamSegments = find(text, info.duration)
        }
        return info
    }

    /**
     * @param description     the description as plain text
     * @param durationSeconds the duration of the video
     * @return the chapters, or an empty list if there are only some unrelated timestamps
     */
    fun find(description: String, durationSeconds: Long): List<StreamSegment> {
        val chapters = mutableListOf<StreamSegment>()
        for (line in description.lines()) {
            val matcher = TimestampExtractor.TIMESTAMPS_PATTERN.matcher(line)
            if (!matcher.find()) {
                continue
            }
            val timestamp = TimestampExtractor.getTimestampFromMatcher(matcher, line) ?: continue
            // the title is on either side of the timestamp
            val title = line.substring(timestamp.timestampEnd).trim(*SEPARATORS)
                .replace(END_TIME_REGEX, "").trim(*SEPARATORS)
                .ifEmpty { line.substring(0, timestamp.timestampStart).trim(*SEPARATORS) }
            if (title.isEmpty()) {
                continue
            }

            val previous = chapters.lastOrNull()
            if (previous == null) {
                if (timestamp.seconds != 0) {
                    continue
                }
            } else if (timestamp.seconds < previous.startTimeSeconds + MIN_LENGTH_SECONDS) {
                // no longer in order, so this is the end of the list
                break
            }
            if (timestamp.seconds >= durationSeconds) {
                break
            }
            chapters.add(StreamSegment(title, timestamp.seconds))
        }
        return if (chapters.size >= MIN_CHAPTERS) chapters else emptyList()
    }
}
