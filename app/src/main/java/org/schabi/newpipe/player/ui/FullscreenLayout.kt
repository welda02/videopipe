package org.schabi.newpipe.player.ui

import android.content.res.ColorStateList
import android.graphics.Color
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DimenRes
import androidx.annotation.DrawableRes
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.widget.TextViewCompat
import org.schabi.newpipe.R
import org.schabi.newpipe.databinding.PlayerBinding

/**
 * Arranges the controls for the whole screen: the title at the top, seeking in the middle, and
 * everything that can be chosen in a row with labels below the seekbar. There is no room for that
 * in the player at the top of the page of a video, nor in the popup, which keep the options in
 * the top corner. The views are the same in both cases, they are just moved.
 */
class FullscreenLayout(private val binding: PlayerBinding) {
    private val resources = binding.root.resources
    private val density = resources.displayMetrics.density

    fun apply(fullscreen: Boolean) {
        val actions = binding.fullscreenActionsRow
        if (fullscreen) {
            move(binding.qualityTextView, actions, 0)
            move(binding.playbackSpeed, actions, 1)
            move(binding.audioTrackTextView, actions, 2)
            move(binding.captionTextView, actions, 3)
        } else {
            move(binding.qualityTextView, binding.primaryControls, OPTIONS_INDEX)
            move(binding.playbackSpeed, binding.primaryControls, OPTIONS_INDEX + 1)
            move(binding.audioTrackTextView, binding.audioTrackContainer, 0)
            move(binding.captionTextView, binding.captionContainer, 0)
        }
        style(binding.qualityTextView, R.drawable.ic_high_quality, fullscreen)
        style(binding.playbackSpeed, R.drawable.ic_speed, fullscreen)
        style(binding.audioTrackTextView, R.drawable.ic_headset, fullscreen)
        style(binding.captionTextView, R.drawable.ic_subtitles, fullscreen)
        style(binding.fullscreenSegments, R.drawable.ic_menu_book, true)
        style(binding.fullscreenQueue, R.drawable.ic_list, true)
        style(binding.fullscreenPrevious, R.drawable.ic_previous, true)
        style(binding.fullscreenNext, R.drawable.ic_next, true)

        binding.fullscreenActions.isVisible = fullscreen
        binding.fullscreenBackButton.isVisible = fullscreen
        listOf(binding.seekBackButton, binding.seekForwardButton).forEach {
            it.isVisible = fullscreen
            it.alpha = 1f
            it.scaleX = 1f
            it.scaleY = 1f
        }
        if (fullscreen) {
            binding.playPreviousButton.isVisible = false
            binding.playNextButton.isVisible = false
        }
        binding.playerBottomShadow.updateLayoutParams {
            height = if (fullscreen) px(R.dimen.player_fullscreen_shadow_height) else (72 * density).toInt()
        }
        arrangeTop(fullscreen)
    }

    /**
     * Puts the title and the buttons at the top on the same line if there is enough room.
     */
    fun arrangeTop(fullscreen: Boolean) {
        val isOneLine = fullscreen && binding.root.width >= MIN_WIDTH_ONE_LINE * density
        val orientation = if (isOneLine) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
        if (binding.topControls.orientation == orientation &&
            binding.secondaryControls.layoutParams.width ==
            (if (isOneLine) WRAP_CONTENT else MATCH_PARENT)
        ) {
            return
        }
        binding.topControls.orientation = orientation
        binding.primaryControls.updateLayoutParams<LinearLayout.LayoutParams> {
            width = if (isOneLine) 0 else MATCH_PARENT
            weight = if (isOneLine) 1f else 0f
        }
        binding.secondaryControls.updateLayoutParams { width = if (isOneLine) WRAP_CONTENT else MATCH_PARENT }
    }

    private fun px(@DimenRes dimen: Int) = resources.getDimensionPixelSize(dimen)

    private fun move(view: View, target: ViewGroup, index: Int) {
        val parent = view.parent as? ViewGroup
        if (parent === target) {
            return
        }
        parent?.removeView(view)
        target.addView(view, index)
    }

    private fun style(view: TextView, @DrawableRes icon: Int, inActionsRow: Boolean) {
        val padding = px(
            if (inActionsRow) R.dimen.player_action_padding else R.dimen.player_main_option_text_padding
        )
        view.setPadding(padding, 0, padding, 0)
        view.updateLayoutParams<ViewGroup.MarginLayoutParams> {
            height = if (inActionsRow) px(R.dimen.player_action_height) else (35 * density).toInt()
            marginEnd = if (inActionsRow) 0 else (6 * density).toInt()
        }
        if (inActionsRow) {
            val iconSize = px(R.dimen.player_action_icon_size)
            view.setTextSize(TypedValue.COMPLEX_UNIT_PX, resources.getDimension(R.dimen.player_action_text_size))
            view.setBackgroundResource(R.drawable.player_action_background)
            view.maxWidth = px(R.dimen.player_action_max_width)
            view.compoundDrawablePadding = px(R.dimen.player_action_icon_padding)
            TextViewCompat.setCompoundDrawableTintList(view, ColorStateList.valueOf(Color.WHITE))
            view.setCompoundDrawablesRelative(
                AppCompatResources.getDrawable(view.context, icon)
                    ?.apply { setBounds(0, 0, iconSize, iconSize) },
                null,
                null,
                null
            )
        } else {
            view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            view.setBackgroundResource(R.drawable.player_option_background)
            view.maxWidth = Int.MAX_VALUE
            view.compoundDrawablePadding = 0
            view.setCompoundDrawablesRelative(null, null, null, null)
        }
    }

    companion object {
        /** After the back and close buttons and the title. */
        private const val OPTIONS_INDEX = 3
        private const val MIN_WIDTH_ONE_LINE = 560
    }
}
