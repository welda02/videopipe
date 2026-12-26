/*
 * SPDX-FileCopyrightText: 2026 VideoPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.views

import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Build
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.accessibility.AccessibilityManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.core.content.getSystemService
import androidx.core.graphics.ColorUtils
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.core.widget.NestedScrollView
import androidx.dynamicanimation.animation.FloatValueHolder
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import androidx.viewpager.widget.ViewPager
import kotlin.math.abs
import kotlin.math.roundToInt
import org.schabi.newpipe.R
import org.schabi.newpipe.util.ThemeHelper

/**
 * Floating navigation bar. The indicator can be grabbed and slid from one destination to another,
 * follows the pages while they are swiped, and settles with a spring.
 */
class FloatingNavBar @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : LinearLayout(context, attrs) {

    data class Item(@DrawableRes val icon: Int, val label: String)

    interface Listener {
        fun onItemSelected(position: Int)
        fun onItemReselected(position: Int)
    }

    var listener: Listener? = null

    /** The destination that is currently chosen; the indicator may still be on its way to it. */
    var selected = 0
        private set

    private val density = resources.displayMetrics.density
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val accentColor = ThemeHelper.resolveColorFromAttr(context, android.R.attr.colorAccent)
    private val normalColor =
        ThemeHelper.resolveColorFromAttr(context, android.R.attr.textColorSecondary)
    private val indicatorPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    /** Where the indicator is, in items: 1.5 is halfway between the second and the third. */
    private var indicatorPosition = 0f
    private var pageStretch = 0f
    private var pressAmount = 0f
    private var hiddenAmount = 0f
    private var verticalShift = 0f

    private val positionSpring = spring(SpringForce.STIFFNESS_MEDIUM / 3, 0.72f, 0.002f) {
        indicatorPosition = it
        updateItems()
    }
    private val pressSpring = spring(SpringForce.STIFFNESS_MEDIUM, 0.6f, 0.005f) {
        pressAmount = it
        invalidate()
    }
    private val hideSpring = spring(SpringForce.STIFFNESS_LOW * 2, 0.9f, 0.002f) {
        hiddenAmount = it
        updateTranslation()
    }
    private val shiftSpring = spring(SpringForce.STIFFNESS_LOW * 2, 0.85f, 0.5f) {
        verticalShift = it
        updateTranslation()
    }

    private var downX = 0f
    private var dragging = false
    private var hoveredItem = 0
    private var scrolledDistance = 0

    init {
        orientation = HORIZONTAL
        setBackgroundResource(R.drawable.floating_nav_background)
        elevation = 10 * density
        val padding = (PADDING_DP * density).roundToInt()
        setPadding(padding, padding, padding, padding)
        setWillNotDraw(false)
        clipToOutline = false
        // glide to the new place when e.g. the mini player appears below
        addOnLayoutChangeListener { _, _, top, _, _, _, oldTop, _, oldBottom ->
            if (oldBottom != 0 && top != oldTop && isLaidOut) {
                verticalShift += (oldTop - top).toFloat()
                shiftSpring.setStartValue(verticalShift)
                shiftSpring.springTo(0f)
                updateTranslation()
            }
        }
    }

    fun setItems(items: List<Item>, selectedPosition: Int) {
        removeAllViews()
        val inflater = LayoutInflater.from(context)
        items.forEachIndexed { index, item ->
            val view = inflater.inflate(R.layout.floating_nav_item, this, false)
            view.findViewById<ImageView>(R.id.floating_nav_icon).setImageResource(item.icon)
            view.findViewById<TextView>(R.id.floating_nav_label).text = item.label
            view.contentDescription = item.label
            // touches are handled by the bar, clicks come from keyboards, remotes and TalkBack
            view.setOnClickListener { select(index) }
            addView(view)
        }
        isVisible = items.size > 1
        selected = selectedPosition.coerceIn(0, maxOf(0, items.size - 1))
        hoveredItem = selected
        positionSpring.cancel()
        indicatorPosition = selected.toFloat()
        updateItems()
        show()
    }

    /** Follow a page that is being swiped or that is settling. */
    fun onPageScrolled(position: Int, offset: Float) {
        val target = position + offset
        if (dragging || (positionSpring.isRunning && positionSpring.spring.finalPosition == target)) {
            return
        }
        positionSpring.cancel()
        indicatorPosition = target
        pageStretch = (1 - abs(2 * offset - 1)) * MAX_STRETCH
        updateItems()
    }

    /** The page changed for another reason than a tap on the bar, e.g. it was swiped. */
    fun onPageSelected(position: Int) {
        selected = position
        hoveredItem = position
        for (i in 0 until childCount) {
            getChildAt(i).isSelected = i == position
        }
        show()
    }

    /** Hide the bar when scrolling down through content and bring it back when scrolling up. */
    fun onContentScrolled(dy: Int) {
        if (dy == 0 || !isInTouchMode || isTouchExplorationEnabled()) {
            return
        }
        scrolledDistance = if ((dy > 0) == (scrolledDistance > 0)) scrolledDistance + dy else dy
        if (scrolledDistance > HIDE_AFTER_DP * density) {
            hideSpring.springTo(1f)
        } else if (scrolledDistance < -SHOW_AFTER_DP * density) {
            hideSpring.springTo(0f)
        }
    }

    fun show() {
        scrolledDistance = 0
        hideSpring.springTo(0f)
    }

    /** Let the bar and a pager follow each other, for the simple case where nothing else does. */
    fun setupWithPager(pager: ViewPager, onReselected: Runnable) {
        var ignorePageScroll = false
        pager.addOnPageChangeListener(object : ViewPager.SimpleOnPageChangeListener() {
            override fun onPageScrolled(position: Int, offset: Float, pixels: Int) {
                if (!ignorePageScroll) {
                    this@FloatingNavBar.onPageScrolled(position, offset)
                }
            }

            override fun onPageSelected(position: Int) = this@FloatingNavBar.onPageSelected(position)

            override fun onPageScrollStateChanged(state: Int) {
                // the indicator moves on its own after a tap until the user swipes the pages
                if (state != ViewPager.SCROLL_STATE_SETTLING) {
                    ignorePageScroll = false
                }
            }
        })
        listener = object : Listener {
            override fun onItemSelected(position: Int) {
                ignorePageScroll = true
                pager.setCurrentItem(position, true)
            }

            override fun onItemReselected(position: Int) = onReselected.run()
        }
    }

    /**
     * Let the end of the content be scrolled out from under the bar, and hide the bar while
     * scrolling down.
     */
    fun followContent(content: ViewGroup) {
        content.clipToPadding = false
        content.updatePadding(
            bottom = content.paddingBottom +
                resources.getDimensionPixelSize(R.dimen.floating_nav_inset)
        )
        when (content) {
            // not a RecyclerView.OnScrollListener, since lists clear them while loading
            is NestedScrollView -> content.setOnScrollChangeListener(
                NestedScrollView.OnScrollChangeListener { _, _, y, _, oldY ->
                    onContentScrolled(y - oldY)
                }
            )

            else -> content.setOnScrollChangeListener { _, _, y, _, oldY ->
                onContentScrolled(y - oldY)
            }
        }
    }

    private fun select(position: Int) {
        show()
        pageStretch = 0f
        positionSpring.setStartValue(indicatorPosition)
        positionSpring.springTo(position.toFloat())
        if (position == selected) {
            listener?.onItemReselected(position)
        } else {
            onPageSelected(position)
            listener?.onItemSelected(position)
        }
    }

    // region touch

    override fun onInterceptTouchEvent(ev: MotionEvent) = true

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (childCount == 0) {
            return false
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent.requestDisallowInterceptTouchEvent(true)
                downX = event.x
                dragging = false
                hoveredItem = selected
                pressSpring.springTo(1f)
            }

            MotionEvent.ACTION_MOVE -> {
                if (!dragging && abs(event.x - downX) > touchSlop) {
                    dragging = true
                    pageStretch = 0f
                    positionSpring.setStartValue(indicatorPosition)
                }
                if (dragging) {
                    val finger = itemUnder(event.x)
                    positionSpring.springTo(rubberBand(finger))
                    val nearest = finger.roundToInt().coerceIn(0, childCount - 1)
                    if (nearest != hoveredItem) {
                        hoveredItem = nearest
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    }
                }
            }

            MotionEvent.ACTION_UP -> {
                pressSpring.springTo(0f)
                val target = if (dragging) {
                    hoveredItem
                } else {
                    itemUnder(event.x).roundToInt().coerceIn(0, childCount - 1)
                }
                val wasDragging = dragging
                dragging = false
                if (wasDragging && target == selected) {
                    positionSpring.springTo(target.toFloat())
                } else {
                    if (!wasDragging) {
                        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    }
                    select(target)
                }
            }

            MotionEvent.ACTION_CANCEL -> {
                pressSpring.springTo(0f)
                dragging = false
                hoveredItem = selected
                positionSpring.springTo(selected.toFloat())
            }
        }
        return true
    }

    /** The item under a touch, as a fraction, such that the center of an item is a whole number. */
    private fun itemUnder(x: Float): Float {
        val visual = (x - paddingLeft) / itemWidth() - 0.5f
        return if (isRtl()) childCount - 1 - visual else visual
    }

    /** Lets the indicator be pulled only a little beyond the first and last items. */
    private fun rubberBand(position: Float): Float {
        val last = childCount - 1f
        return when {
            position < 0 -> position * 0.15f
            position > last -> last + (position - last) * 0.15f
            else -> position
        }
    }

    // endregion
    // region layout and drawing

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val maxWidth = (childCount * MAX_ITEM_WIDTH_DP * density).roundToInt() +
            paddingLeft + paddingRight
        val width = minOf(MeasureSpec.getSize(widthMeasureSpec), maxWidth)
        // there is no space for texts when the user added many tabs
        val showLabels = width >= childCount * MIN_LABEL_WIDTH_DP * density
        for (i in 0 until childCount) {
            getChildAt(i).findViewById<View>(R.id.floating_nav_label).isVisible = showLabels
        }
        super.onMeasure(
            MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
            heightMeasureSpec
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (childCount == 0) {
            return
        }
        val itemWidth = itemWidth()
        val visual = if (isRtl()) childCount - 1 - indicatorPosition else indicatorPosition
        val center = paddingLeft + (visual + 0.5f) * itemWidth

        // the further the indicator is from its goal, the more it stretches, like a drop
        val distance = if (positionSpring.isRunning) {
            abs(positionSpring.spring.finalPosition - indicatorPosition).coerceAtMost(1f)
        } else {
            0f
        }
        val stretch = maxOf(pageStretch, distance * MAX_STRETCH)
        val grow = pressAmount * 2 * density
        val halfWidth = itemWidth / 2 * (1 + stretch) + grow
        val halfHeight = (height - paddingTop - paddingBottom) / 2f * (1 - stretch * 0.25f) + grow
        val centerY = height / 2f

        indicatorPaint.color = ColorUtils.setAlphaComponent(
            accentColor,
            (INDICATOR_ALPHA + pressAmount.coerceIn(0f, 1f) * 20).roundToInt()
        )
        val edge = density
        canvas.drawRoundRect(
            (center - halfWidth).coerceAtLeast(edge),
            centerY - halfHeight,
            (center + halfWidth).coerceAtMost(width - edge),
            centerY + halfHeight,
            halfHeight,
            halfHeight,
            indicatorPaint
        )
    }

    private fun updateItems() {
        for (i in 0 until childCount) {
            val proximity = (1 - abs(indicatorPosition - i)).coerceIn(0f, 1f)
            val color = ColorUtils.blendARGB(normalColor, accentColor, proximity)
            val child = getChildAt(i)
            child.isSelected = i == selected
            child.findViewById<ImageView>(R.id.floating_nav_icon).apply {
                imageTintList = ColorStateList.valueOf(color)
                scaleX = 1 + 0.12f * proximity
                scaleY = scaleX
            }
            child.findViewById<TextView>(R.id.floating_nav_label).setTextColor(color)
        }
        invalidate()
    }

    private fun updateTranslation() {
        val margin = (layoutParams as? MarginLayoutParams)?.bottomMargin ?: 0
        translationY = verticalShift + hiddenAmount * (height + margin + elevation)
    }

    private fun itemWidth() = (width - paddingLeft - paddingRight).toFloat() / childCount

    private fun isRtl() = layoutDirection == LAYOUT_DIRECTION_RTL

    // endregion

    override fun onDetachedFromWindow() {
        listOf(positionSpring, pressSpring, hideSpring, shiftSpring).forEach { it.cancel() }
        super.onDetachedFromWindow()
    }

    private fun isTouchExplorationEnabled() = context
        .getSystemService<AccessibilityManager>()?.isTouchExplorationEnabled == true

    private fun spring(
        stiffness: Float,
        damping: Float,
        minChange: Float,
        onUpdate: (Float) -> Unit
    ) = SpringAnimation(FloatValueHolder()).apply {
        spring = SpringForce().setStiffness(stiffness).setDampingRatio(damping)
        minimumVisibleChange = minChange
        addUpdateListener { _, value, _ -> onUpdate(value) }
    }

    /** Animates to the value, or goes there at once if the user turned off animations. */
    private fun SpringAnimation.springTo(value: Float) {
        animateToFinalPosition(value)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !ValueAnimator.areAnimatorsEnabled() && canSkipToEnd()
        ) {
            skipToEnd()
        }
    }

    companion object {
        private const val PADDING_DP = 5
        private const val MAX_ITEM_WIDTH_DP = 104
        private const val MIN_LABEL_WIDTH_DP = 64
        private const val HIDE_AFTER_DP = 48
        private const val SHOW_AFTER_DP = 24
        private const val INDICATOR_ALPHA = 38
        private const val MAX_STRETCH = 0.3f
    }
}
