/*
 * SPDX-FileCopyrightText: 2026 VideoPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.views

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import android.os.Build
import android.os.SystemClock
import android.util.AttributeSet
import android.widget.ProgressBar
import kotlin.math.roundToInt
import org.schabi.newpipe.R
import org.schabi.newpipe.info_list.ItemViewMode
import org.schabi.newpipe.util.ThemeHelper

/**
 * Shows the outlines of the videos that are being loaded instead of a spinner. This is a
 * [ProgressBar] so that it can take its place in layouts without changing the code using them.
 */
class SkeletonLoadingView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : ProgressBar(context, attrs) {

    private val density = resources.displayMetrics.density
    private val baseColor =
        ThemeHelper.resolveColorFromAttr(context, R.attr.card_item_background_color)
    private val shineColor =
        ThemeHelper.resolveColorFromAttr(context, R.attr.card_item_contrast_color)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shaderMatrix = Matrix()
    private val viewMode =
        if (tag == TAG_LIST) ItemViewMode.LIST else ThemeHelper.getItemViewMode(context)
    private val animated =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || ValueAnimator.areAnimatorsEnabled()

    init {
        // stops the animation of the spinner, which is never drawn
        isIndeterminate = false
        contentDescription = context.getString(R.string.videopipe_loading)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val height = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED) {
            dp(360f).roundToInt()
        } else {
            MeasureSpec.getSize(heightMeasureSpec)
        }
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), height)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0) {
            paint.shader = LinearGradient(
                0f,
                0f,
                w * 0.6f,
                w * 0.15f,
                intArrayOf(baseColor, shineColor, baseColor),
                null,
                Shader.TileMode.CLAMP
            )
        }
    }

    override fun onDraw(canvas: Canvas) {
        if (width == 0) {
            return
        }
        val phase = if (animated) {
            (SystemClock.uptimeMillis() % SHIMMER_MS) / SHIMMER_MS.toFloat()
        } else {
            0f
        }
        shaderMatrix.setTranslate((phase * 2.4f - 0.9f) * width, 0f)
        paint.shader?.setLocalMatrix(shaderMatrix)

        when (viewMode) {
            ItemViewMode.GRID -> drawGrid(canvas)
            ItemViewMode.CARD -> drawCards(canvas)
            else -> drawRows(canvas)
        }
        if (animated && isShown) {
            postInvalidateOnAnimation()
        }
    }

    private fun drawCards(canvas: Canvas) {
        val left = dp(16f)
        val width = width - 2 * left
        var top = dp(12f)
        while (top < height) {
            val thumbnailHeight = width * 9 / 16
            block(canvas, left, top, width, thumbnailHeight, 18f)
            texts(canvas, left + dp(8f), top + thumbnailHeight + dp(14f), width - dp(16f))
            top += thumbnailHeight + dp(88f)
        }
    }

    private fun drawGrid(canvas: Canvas) {
        val columns = maxOf(1, ThemeHelper.getGridSpanCountStreams(context))
        val columnWidth = width.toFloat() / columns
        val width = columnWidth - dp(24f)
        var top = dp(12f)
        while (top < height) {
            val thumbnailHeight = width * 9 / 16
            for (column in 0 until columns) {
                val left = column * columnWidth + dp(12f)
                block(canvas, left, top, width, thumbnailHeight, 12f)
                texts(canvas, left, top + thumbnailHeight + dp(12f), width)
            }
            top += thumbnailHeight + dp(92f)
        }
    }

    private fun drawRows(canvas: Canvas) {
        val thumbnailWidth = resources.getDimension(R.dimen.video_item_search_thumbnail_image_width)
        val thumbnailHeight =
            resources.getDimension(R.dimen.video_item_search_thumbnail_image_height)
        val left = dp(12f)
        var top = dp(12f)
        while (top < height) {
            block(canvas, left, top, thumbnailWidth, thumbnailHeight, 12f)
            val textLeft = left + thumbnailWidth + dp(12f)
            texts(canvas, textLeft, top + dp(6f), width - textLeft - dp(12f))
            top += thumbnailHeight + dp(24f)
        }
    }

    private fun texts(canvas: Canvas, left: Float, top: Float, width: Float) {
        block(canvas, left, top, width * 0.92f, dp(14f), 7f)
        block(canvas, left, top + dp(22f), width * 0.6f, dp(14f), 7f)
        block(canvas, left, top + dp(46f), width * 0.4f, dp(10f), 5f)
    }

    private fun block(
        canvas: Canvas,
        left: Float,
        top: Float,
        width: Float,
        height: Float,
        radiusDp: Float
    ) {
        val radius = dp(radiusDp)
        canvas.drawRoundRect(left, top, left + width, top + height, radius, radius, paint)
    }

    private fun dp(value: Float) = value * density

    companion object {
        /** Set as `android:tag` where videos are always shown in the compact list */
        const val TAG_LIST = "list"
        private const val SHIMMER_MS = 1400L
    }
}
