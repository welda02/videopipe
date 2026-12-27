package org.schabi.newpipe.views.player

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Bundle
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityNodeInfo
import androidx.annotation.DrawableRes
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.graphics.drawable.DrawableCompat
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt
import org.schabi.newpipe.R

/**
 * A vertical slider drawn over the video, for the volume and the brightness. Dragging moves the
 * level from where it was, so that merely touching the slider does not make it jump; tapping sets
 * the level at that height.
 */
class LevelSlider @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    interface Listener {
        fun onDragStart()
        fun onLevelChosen(level: Float)
        fun onDragEnd()
    }

    var listener: Listener? = null

    /** Between 0 and 1. */
    var level = 0f
        set(value) {
            field = value.coerceIn(0f, 1f)
            invalidate()
        }

    /** Whether the level is being changed, in which case its value is written, too. */
    var isAdjusting = false
        set(value) {
            field = value
            invalidate()
        }

    private val density = resources.displayMetrics.density
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = resources.getDimension(R.dimen.player_level_text_size)
        isFakeBoldText = true
    }
    private val backgroundColor = context.getColor(R.color.player_level_background)
    private val trackColor = context.getColor(R.color.player_track_background)

    @DrawableRes
    private var iconRes = 0
    private var icon = AppCompatResources.getDrawable(context, R.drawable.ic_volume_up)

    private var downY = 0f
    private var downLevel = 0f
    private var isDragging = false

    fun setIcon(@DrawableRes res: Int) {
        if (res != iconRes) {
            iconRes = res
            icon = AppCompatResources.getDrawable(context, res)?.mutate()
                ?.also { DrawableCompat.setTint(it, Color.WHITE) }
            invalidate()
        }
    }

    // region Drawing

    private val trackTop get() = 34 * density
    private val trackBottom get() = height - 42 * density

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val wanted = (MAX_HEIGHT * density).toInt()
        val available = MeasureSpec.getSize(heightMeasureSpec)
        val height = when (MeasureSpec.getMode(heightMeasureSpec)) {
            MeasureSpec.EXACTLY -> available

            // leave the room above and below to the other controls
            MeasureSpec.AT_MOST -> min(wanted, (available * MAX_HEIGHT_FRACTION).toInt())

            else -> wanted
        }
        setMeasuredDimension(
            resolveSize((WIDTH * density).toInt(), widthMeasureSpec),
            height
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val centerX = width / 2f

        paint.color = backgroundColor
        canvas.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), centerX, centerX, paint)

        val halfTrack = (if (isAdjusting) 4f else 2.5f) * density
        paint.color = trackColor
        canvas.drawRoundRect(
            centerX - halfTrack,
            trackTop,
            centerX + halfTrack,
            trackBottom,
            halfTrack,
            halfTrack,
            paint
        )
        paint.color = Color.WHITE
        if (level > 0) {
            canvas.drawRoundRect(
                centerX - halfTrack,
                min(trackBottom - level * (trackBottom - trackTop), trackBottom - 2 * halfTrack),
                centerX + halfTrack,
                trackBottom,
                halfTrack,
                halfTrack,
                paint
            )
        }

        if (isAdjusting) {
            canvas.drawText("${(level * 100).roundToInt()}", centerX, 24 * density, paint)
        }

        icon?.run {
            val size = (22 * density).toInt()
            val left = (width - size) / 2
            val top = (height - 34 * density).toInt()
            setBounds(left, top, left + size, top + size)
            draw(canvas)
        }
    }

    // endregion
    // region Touch

    @SuppressLint("ClickableViewAccessibility") // see the accessibility actions below
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                downY = event.y
                downLevel = level
                isDragging = false
                isAdjusting = true
                listener?.onDragStart()
            }

            MotionEvent.ACTION_MOVE -> {
                if (!isDragging && abs(event.y - downY) > touchSlop) {
                    isDragging = true
                    downY = event.y
                }
                if (isDragging) {
                    listener?.onLevelChosen(
                        (downLevel + (downY - event.y) / (trackBottom - trackTop)).coerceIn(0f, 1f)
                    )
                }
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (!isDragging && event.actionMasked == MotionEvent.ACTION_UP) {
                    listener?.onLevelChosen(
                        ((trackBottom - event.y) / (trackBottom - trackTop)).coerceIn(0f, 1f)
                    )
                }
                isAdjusting = false
                listener?.onDragEnd()
            }
        }
        return true
    }

    // endregion
    // region Accessibility

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = "android.widget.SeekBar"
        info.rangeInfo = AccessibilityNodeInfo.RangeInfo.obtain(
            AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_PERCENT,
            0f,
            100f,
            level * 100
        )
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD)
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD)
    }

    override fun performAccessibilityAction(action: Int, arguments: Bundle?): Boolean {
        val change = when (action) {
            AccessibilityNodeInfo.ACTION_SCROLL_FORWARD -> ACCESSIBILITY_STEP
            AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD -> -ACCESSIBILITY_STEP
            else -> return super.performAccessibilityAction(action, arguments)
        }
        listener?.onLevelChosen((level + change).coerceIn(0f, 1f))
        return true
    }

    // endregion

    companion object {
        private const val WIDTH = 44
        private const val MAX_HEIGHT = 200
        private const val MAX_HEIGHT_FRACTION = 0.46f
        private const val ACCESSIBILITY_STEP = 0.1f
    }
}
