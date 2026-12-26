/*
 * SPDX-FileCopyrightText: 2026 VideoPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.shorts

import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.graphics.Insets
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.recyclerview.widget.RecyclerView
import com.google.android.exoplayer2.ui.AspectRatioFrameLayout
import kotlin.math.max
import kotlin.math.min
import org.schabi.newpipe.databinding.ItemShortBinding
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.util.Localization
import org.schabi.newpipe.util.image.CoilHelper

/** The pages between which the user swipes. Only the visible one is given a player. */
class ShortsAdapter(
    private val shorts: List<Short>,
    private val onCreated: (ShortHolder) -> Unit
) : RecyclerView.Adapter<ShortsAdapter.ShortHolder>() {
    private val attached = mutableSetOf<ShortHolder>()

    /** The space covered by system bars. */
    var insets: Insets = Insets.NONE
        set(value) {
            field = value
            attached.forEach { it.applyInsets(value) }
        }

    override fun getItemCount() = shorts.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ShortHolder {
        val binding =
            ItemShortBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ShortHolder(binding).also(onCreated)
    }

    override fun onBindViewHolder(holder: ShortHolder, position: Int) {
        holder.bind(shorts[position])
        holder.applyInsets(insets)
    }

    override fun onViewAttachedToWindow(holder: ShortHolder) {
        attached += holder
        holder.applyInsets(insets)
    }

    override fun onViewDetachedFromWindow(holder: ShortHolder) {
        attached -= holder
    }

    class ShortHolder(val binding: ItemShortBinding) : RecyclerView.ViewHolder(binding.root) {
        init {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                binding.backdrop.setRenderEffect(
                    RenderEffect.createBlurEffect(
                        BLUR_RADIUS,
                        BLUR_RADIUS,
                        Shader.TileMode.CLAMP
                    )
                )
            }
            binding.root.addOnLayoutChangeListener { _, left, top, right, bottom, _, _, _, _ ->
                limitOverlayWidth(right - left, bottom - top)
            }
            binding.title.setOnClickListener {
                val expanded = binding.title.maxLines > COLLAPSED_TITLE_LINES
                binding.title.maxLines =
                    if (expanded) COLLAPSED_TITLE_LINES else EXPANDED_TITLE_LINES
            }
        }

        fun bind(short: Short) {
            binding.title.text = short.title
            binding.title.maxLines = COLLAPSED_TITLE_LINES
            binding.channelName.text = short.uploader
            binding.channelAvatar.setImageDrawable(null)
            binding.likes.isVisible = false
            CoilHelper.loadThumbnail(binding.thumbnail, short.thumbnailUrl)
            CoilHelper.loadThumbnail(binding.backdrop, short.thumbnailUrl)
            showWaiting()
        }

        fun bind(info: StreamInfo) {
            binding.title.text = info.name
            binding.channelName.text = info.uploaderName
            CoilHelper.loadAvatar(binding.channelAvatar, info.uploaderAvatars)
            binding.likes.isVisible = info.likeCount >= 0
            if (info.likeCount >= 0) {
                binding.likes.text = Localization.shortCount(binding.root.context, info.likeCount)
            }
        }

        /** The thumbnail is shown until the video can be played. */
        fun showWaiting() {
            binding.thumbnail.isVisible = true
            binding.loading.isVisible = false
            binding.playIcon.isVisible = false
            binding.errorPanel.isVisible = false
            binding.seekBar.progress = 0
            binding.seekBar.secondaryProgress = 0
        }

        fun showError(message: CharSequence) {
            binding.loading.isVisible = false
            binding.playIcon.isVisible = false
            binding.errorText.text = message
            binding.errorPanel.isVisible = true
        }

        fun setVideoSize(width: Int, height: Int, pixelRatio: Float) {
            if (width <= 0 || height <= 0) {
                return
            }
            val videoRatio = width * pixelRatio / height
            binding.videoFrame.setAspectRatio(videoRatio)
            val pageRatio = binding.root.width / max(binding.root.height, 1).toFloat()
            binding.videoFrame.resizeMode = if (shouldFill(videoRatio, pageRatio)) {
                AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            } else {
                AspectRatioFrameLayout.RESIZE_MODE_FIT
            }
        }

        fun applyInsets(insets: Insets) {
            binding.overlay.updatePadding(
                left = insets.left,
                top = insets.top,
                right = insets.right,
                bottom = insets.bottom
            )
        }

        /** Keeps the texts and buttons next to the video on wide screens. */
        private fun limitOverlayWidth(pageWidth: Int, pageHeight: Int) {
            val minWidth = MIN_OVERLAY_WIDTH_DP * binding.root.resources.displayMetrics.density
            val width = min(pageWidth, max(pageHeight * 9 / 16, minWidth.toInt()))
            val newWidth = if (width == pageWidth) ViewGroup.LayoutParams.MATCH_PARENT else width
            if (binding.overlay.layoutParams.width != newWidth) {
                // the layout can't be changed while it is being calculated
                binding.root.post {
                    binding.overlay.updateLayoutParams { this.width = newWidth }
                }
            }
        }
    }

    companion object {
        private const val COLLAPSED_TITLE_LINES = 2
        private const val EXPANDED_TITLE_LINES = 12
        private const val MIN_OVERLAY_WIDTH_DP = 360
        private const val BLUR_RADIUS = 60f
        private const val MAX_CROPPED = 0.1f

        /** Narrow bars around the video look odd, but not much of it may be cut off. */
        fun shouldFill(videoRatio: Float, pageRatio: Float): Boolean = 1 - min(videoRatio, pageRatio) / max(videoRatio, pageRatio) <= MAX_CROPPED
    }
}
