/*
 * SPDX-FileCopyrightText: 2026 NewPipe e.V. <https://newpipe-ev.de>
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package org.schabi.newpipe.views;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.math.MathUtils;

import org.schabi.newpipe.R;
import org.schabi.newpipe.extractor.stream.StreamSegment;
import org.schabi.newpipe.player.sponsorblock.SponsorSegment;

import java.util.Collections;
import java.util.List;

/**
 * A {@link FocusAwareSeekBar} that renders narrow transparent gaps at chapter boundaries,
 * giving the seekbar a segmented "chopped" appearance.
 * Call {@link #setChapters(List, long)} whenever a new stream loads.
 */
public final class ChaptersSeekBar extends FocusAwareSeekBar {

    private static final float GAP_WIDTH_DP = 2f;
    /** Same as in {@link R.drawable#player_seekbar_track}. */
    private static final float TRACK_HEIGHT_DP = 4f;
    private static final float MIN_SEGMENT_WIDTH_DP = 3f;

    private final Paint gapPaint = new Paint();
    private final Paint skippedSegmentPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    @NonNull private List<StreamSegment> chapters = Collections.emptyList();
    private long durationSeconds = 0;
    @NonNull private List<SponsorSegment> skippedSegments = Collections.emptyList();

    public ChaptersSeekBar(@NonNull final Context context) {
        super(context);
        init();
    }

    public ChaptersSeekBar(@NonNull final Context context,
                           @Nullable final AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public ChaptersSeekBar(@NonNull final Context context,
                           @Nullable final AttributeSet attrs,
                           final int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        gapPaint.setStyle(Paint.Style.FILL);
        gapPaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR));
        skippedSegmentPaint.setColor(
                ContextCompat.getColor(getContext(), R.color.sponsor_segment));
    }

    /**
     * Stores chapter data for rendering segment gaps.
     *
     * @param newChapters     list of {@link StreamSegment}s; may be empty but never null
     * @param newDurationSecs total duration in seconds; used to compute fractional positions
     */
    public void setChapters(@NonNull final List<StreamSegment> newChapters,
                            final long newDurationSecs) {
        chapters = newChapters;
        durationSeconds = newDurationSecs;
        invalidate();
    }

    /**
     * Highlights parts of the video that are going to be skipped.
     *
     * @param newSkippedSegments the segments, whose times are relative to {@link #getMax()}
     */
    public void setSkippedSegments(@NonNull final List<SponsorSegment> newSkippedSegments) {
        skippedSegments = newSkippedSegments;
        invalidate();
    }

    @Override
    protected void onDraw(@NonNull final Canvas canvas) {
        final boolean hasChapters = !chapters.isEmpty() && durationSeconds > 0;
        final boolean hasSkippedSegments = !skippedSegments.isEmpty() && getMax() > 0;
        final float trackWidth = getWidth() - getPaddingLeft() - getPaddingRight();
        if (trackWidth <= 0 || !hasChapters && !hasSkippedSegments) {
            super.onDraw(canvas);
            return;
        }

        // Draw the seekbar into an offscreen layer so CLEAR mode can punch transparent gaps
        final int sc = canvas.saveLayer(null, null);
        super.onDraw(canvas);

        final float density = getResources().getDisplayMetrics().density;
        if (hasSkippedSegments) {
            final float centerY =
                    (getPaddingTop() + getHeight() - getPaddingBottom()) / 2f;
            final float halfHeight = TRACK_HEIGHT_DP * density / 2;
            for (final SponsorSegment segment : skippedSegments) {
                final float start = xOf(segment.getStartMs() / (float) getMax(), trackWidth);
                final float end = xOf(segment.getEndMs() / (float) getMax(), trackWidth);
                // short segments in long videos should be visible, too
                final float minEnd = Math.max(Math.max(start, end),
                        Math.min(start, end) + MIN_SEGMENT_WIDTH_DP * density);
                canvas.drawRoundRect(Math.min(start, end), centerY - halfHeight, minEnd,
                        centerY + halfHeight, halfHeight, halfHeight, skippedSegmentPaint);
            }
        }

        if (hasChapters) {
            final float gapHalfWidth = (GAP_WIDTH_DP * density) / 2f;
            for (final StreamSegment seg : chapters) {
                final int startSec = seg.getStartTimeSeconds();
                // Skip the very first position and anything at or past the end
                if (startSec <= 0 || startSec >= durationSeconds) {
                    continue;
                }
                final float x = xOf(startSec / (float) durationSeconds, trackWidth);
                canvas.drawRect(x - gapHalfWidth, 0, x + gapHalfWidth, getHeight(), gapPaint);
            }
        }

        canvas.restoreToCount(sc);

        // Redraw the thumb on top so it visually overlaps the gaps
        final Drawable thumb = getThumb();
        if (thumb != null) {
            final int thumbSave = canvas.save();
            canvas.translate(getPaddingLeft() - getThumbOffset(), getPaddingTop());
            thumb.draw(canvas);
            canvas.restoreToCount(thumbSave);
        }
    }

    private float xOf(final float fraction, final float trackWidth) {
        final float clamped = MathUtils.clamp(fraction, 0f, 1f);
        final boolean isRtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        return getPaddingLeft() + (isRtl ? 1 - clamped : clamped) * trackWidth;
    }
}
