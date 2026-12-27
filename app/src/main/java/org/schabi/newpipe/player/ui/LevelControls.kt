package org.schabi.newpipe.player.ui

import android.provider.Settings
import android.view.View
import kotlin.math.roundToInt
import org.schabi.newpipe.R
import org.schabi.newpipe.databinding.PlayerBinding
import org.schabi.newpipe.ktx.animate
import org.schabi.newpipe.player.Player
import org.schabi.newpipe.player.helper.PlayerHelper
import org.schabi.newpipe.util.DeviceUtils
import org.schabi.newpipe.views.player.LevelSlider

/**
 * The volume and brightness sliders on both sides of the fullscreen player. They are shown along
 * with the other controls, and can then be dragged. They are also what shows the level when it is
 * changed by sliding a finger anywhere else on that half of the screen. What each side is for is
 * chosen in the settings of the gestures.
 */
class LevelControls(
    private val playerUi: MainPlayerUi,
    binding: PlayerBinding,
    private val player: Player
) {
    private enum class Type { VOLUME, BRIGHTNESS }

    private val context = player.context
    private val left = binding.leftLevelSlider
    private val right = binding.rightLevelSlider
    private var areControlsShown = false

    init {
        listOf(left, right).forEach { slider ->
            slider.listener = object : LevelSlider.Listener {
                override fun onDragStart() {
                    // keeps the controls from hiding in the meantime
                    playerUi.showControls(0)
                }

                override fun onLevelChosen(level: Float) {
                    typeOf(slider)?.let { setLevel(it, level) }
                }

                override fun onDragEnd() {
                    if (player.isPlaying) {
                        playerUi.hideControls(
                            VideoPlayerUi.DEFAULT_CONTROLS_DURATION,
                            VideoPlayerUi.DEFAULT_CONTROLS_HIDE_TIME
                        )
                    }
                }
            }
        }
    }

    fun destroy() {
        listOf(left, right).forEach {
            it.listener = null
            it.isAdjusting = false
            it.animate(false, 0)
        }
    }

    /**
     * To be called when the other controls are shown or hidden.
     */
    fun onControlsShown(shown: Boolean, duration: Long) {
        areControlsShown = shown && playerUi.isFullscreen
        listOf(left, right).forEach { slider ->
            val type = typeOf(slider)
            if (areControlsShown && type != null && !DeviceUtils.isTv(context)) {
                if (!slider.isAdjusting) {
                    showLevel(slider, type, currentLevel(type))
                }
                slider.animate(true, duration)
            } else if (!slider.isAdjusting || !playerUi.isFullscreen) {
                slider.animate(false, duration)
            }
        }
    }

    /**
     * @param isRightHalf which half of the screen the finger started from
     * @param change      how much to add to the level, which is between 0 and 1
     */
    fun onScroll(isRightHalf: Boolean, change: Float) {
        val slider = if (isRightHalf) right else left
        val type = typeOf(slider) ?: return
        if (!slider.isAdjusting) {
            slider.level = currentLevel(type)
            slider.isAdjusting = true
            slider.animate(true, 150)
        }
        setLevel(type, (slider.level + change).coerceIn(0f, 1f))
    }

    fun onScrollEnd() {
        listOf(left, right).filter { it.isAdjusting }.forEach {
            it.isAdjusting = false
            if (!areControlsShown) {
                it.animate(false, 200, delay = 400)
            }
        }
    }

    private fun typeOf(slider: View): Type? {
        val action = if (slider === right) {
            PlayerHelper.getActionForRightGestureSide(context)
        } else {
            PlayerHelper.getActionForLeftGestureSide(context)
        }
        return when (action) {
            context.getString(R.string.volume_control_key) -> Type.VOLUME
            context.getString(R.string.brightness_control_key) -> Type.BRIGHTNESS
            else -> null
        }
    }

    private fun currentLevel(type: Type): Float = when (type) {
        Type.VOLUME -> player.audioReactor?.run { volume / maxVolume.toFloat() } ?: 0f

        Type.BRIGHTNESS -> {
            val chosen = playerUi.parentActivity.orElse(null)
                ?.window?.attributes?.screenBrightness ?: -1f
            if (chosen >= 0) {
                chosen
            } else {
                // it was never chosen in the player, so the one of the system is in use
                val system = Settings.System
                    .getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128)
                (system / 255f).coerceIn(0f, 1f)
            }
        }
    }

    private fun setLevel(type: Type, level: Float) {
        when (type) {
            Type.VOLUME -> player.audioReactor?.run {
                val newVolume = (maxVolume * level).roundToInt()
                if (newVolume != volume) {
                    volume = newVolume
                }
            }

            Type.BRIGHTNESS -> playerUi.parentActivity.orElse(null)?.let { activity ->
                val window = activity.window
                window.attributes = window.attributes.apply { screenBrightness = level }
                PlayerHelper.setScreenBrightness(activity, level)
            }
        }
        listOf(left, right).filter { typeOf(it) == type }.forEach { showLevel(it, type, level) }
    }

    private fun showLevel(slider: LevelSlider, type: Type, level: Float) {
        slider.level = level
        slider.contentDescription = context.getString(
            if (type == Type.VOLUME) R.string.volume else R.string.player_brightness
        )
        slider.setIcon(
            when (type) {
                Type.VOLUME -> when {
                    level <= 0 -> R.drawable.ic_volume_off
                    level < 0.25 -> R.drawable.ic_volume_mute
                    level < 0.75 -> R.drawable.ic_volume_down
                    else -> R.drawable.ic_volume_up
                }

                Type.BRIGHTNESS -> when {
                    level < 0.25 -> R.drawable.ic_brightness_low
                    level < 0.75 -> R.drawable.ic_brightness_medium
                    else -> R.drawable.ic_brightness_high
                }
            }
        )
    }
}
