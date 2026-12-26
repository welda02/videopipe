/*
 * SPDX-FileCopyrightText: 2026 VideoPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.rts

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.exoplayer2.C
import com.google.android.exoplayer2.ExoPlayer
import com.google.android.exoplayer2.MediaItem
import com.google.android.exoplayer2.PlaybackException
import com.google.android.exoplayer2.Player
import com.google.android.exoplayer2.audio.AudioAttributes
import com.google.android.exoplayer2.util.MimeTypes
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers
import io.reactivex.rxjava3.core.Single
import io.reactivex.rxjava3.disposables.SerialDisposable
import io.reactivex.rxjava3.schedulers.Schedulers
import kotlin.math.min
import org.schabi.newpipe.DownloaderImpl
import org.schabi.newpipe.R
import org.schabi.newpipe.databinding.ActivityRtsBinding
import org.schabi.newpipe.databinding.ItemRtsChannelBinding
import org.schabi.newpipe.util.DeviceUtils
import org.schabi.newpipe.util.ThemeHelper
import org.schabi.newpipe.util.image.CoilHelper

/** Shows the live channels of the RTS, the public broadcaster of French-speaking Switzerland. */
class RtsActivity : AppCompatActivity() {
    private lateinit var binding: ActivityRtsBinding
    private lateinit var player: ExoPlayer
    private val api by lazy { RtsApi(DownloaderImpl.getInstance().client) }
    private val adapter = ChannelsAdapter()
    private val loading = SerialDisposable()

    private var channels = emptyList<RtsChannel>()
    private var selected: RtsChannel? = null
    private var isFullscreen = false
    private var resumeOnStart = false

    private val leaveFullscreenOnBack = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = requestFullscreen(false)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeHelper.setDayNightMode(this)
        ThemeHelper.setTheme(this)
        super.onCreate(savedInstanceState)
        binding = ActivityRtsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.close.setOnClickListener { finish() }
        binding.retry.setOnClickListener { retry() }
        binding.channels.adapter = adapter
        binding.channels.addOnLayoutChangeListener { _, left, _, right, _, oldLeft, _, oldRight, _ ->
            if (right - left != oldRight - oldLeft) {
                binding.channels.post(::updateColumns)
            }
        }
        updateColumns()
        binding.root.addOnLayoutChangeListener { root, _, _, _, _, _, _, _, _ ->
            // the layout can't be changed while it is being calculated
            root.post(::updatePlayerHeight)
        }
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { root, windowInsets ->
            val bars = windowInsets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            if (isFullscreen) {
                root.updatePadding(0, 0, 0, 0)
            } else {
                root.updatePadding(bars.left, bars.top, bars.right, 0)
            }
            binding.channels.updatePadding(bottom = bars.bottom)
            WindowInsetsCompat.CONSUMED
        }
        WindowCompat.setDecorFitsSystemWindows(window, false)
        onBackPressedDispatcher.addCallback(this, leaveFullscreenOnBack)

        initPlayer()
        showOrientation(resources.configuration)
        loadChannels(savedInstanceState?.getString(KEY_CHANNEL))
    }

    override fun onStart() {
        super.onStart()
        if (resumeOnStart) {
            player.play()
        }
        resumeOnStart = false
    }

    override fun onStop() {
        super.onStop()
        resumeOnStart = player.playWhenReady
        player.pause()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(KEY_CHANNEL, selected?.urn)
    }

    override fun onDestroy() {
        loading.dispose()
        player.release()
        super.onDestroy()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        showOrientation(newConfig)
    }

    // region Fullscreen

    /** Phones are turned for that, while there is enough space for the video on tablets. */
    private fun requestFullscreen(fullscreen: Boolean) {
        if (DeviceUtils.isTablet(this)) {
            setFullscreen(fullscreen)
        } else {
            requestedOrientation = if (fullscreen) {
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            } else {
                ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            }
        }
    }

    private fun showOrientation(configuration: Configuration) {
        if (!DeviceUtils.isTablet(this)) {
            setFullscreen(configuration.orientation == Configuration.ORIENTATION_LANDSCAPE)
        }
    }

    private fun setFullscreen(fullscreen: Boolean) {
        isFullscreen = fullscreen
        leaveFullscreenOnBack.isEnabled = fullscreen
        binding.header.isVisible = !fullscreen
        binding.channels.isVisible = !fullscreen
        updatePlayerHeight()
        WindowCompat.getInsetsController(window, binding.root).run {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (fullscreen) {
                hide(WindowInsetsCompat.Type.systemBars())
            } else {
                show(WindowInsetsCompat.Type.systemBars())
            }
        }
        ViewCompat.requestApplyInsets(binding.root)
    }

    private fun updatePlayerHeight() {
        val root = binding.root
        val newHeight = if (isFullscreen) {
            ViewGroup.LayoutParams.MATCH_PARENT
        } else {
            // leave some space for the channels on wide screens
            val width = root.width - root.paddingLeft - root.paddingRight
            min(width * 9 / 16, (root.height * MAX_PLAYER_HEIGHT).toInt())
        }
        if (root.width > 0 && binding.playerFrame.layoutParams.height != newHeight) {
            binding.playerFrame.updateLayoutParams { height = newHeight }
        }
    }

    // endregion
    // region Playback

    private fun initPlayer() {
        player = ExoPlayer.Builder(this)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                    .build(),
                true
            )
            .setHandleAudioBecomingNoisy(true)
            .build()
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                binding.root.keepScreenOn = isPlaying
            }

            override fun onPlayerError(error: PlaybackException) {
                if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
                    // it was paused for too long
                    player.seekToDefaultPosition()
                    player.prepare()
                } else {
                    showError(error)
                }
            }
        })
        binding.player.player = player
        binding.player.setFullscreenButtonClickListener { requestFullscreen(!isFullscreen) }
    }

    private fun loadChannels(urnToPlay: String?) {
        showLoading()
        loading.set(
            Single.fromCallable { api.getChannels() }
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe({ result ->
                    show(result)
                    val channel = result.firstOrNull { it.urn == urnToPlay } ?: result.firstOrNull()
                    if (channel == null) {
                        showError(IllegalStateException("There are no channels"))
                    } else {
                        play(channel)
                    }
                }, ::showError)
        )
    }

    private fun show(newChannels: List<RtsChannel>) {
        channels = newChannels
        adapter.notifyDataSetChanged()
    }

    private fun play(channel: RtsChannel) {
        selected = channel
        adapter.notifyDataSetChanged()
        player.stop()
        player.clearMediaItems()
        showLoading()
        loading.set(
            Single.fromCallable { api.getStream(channel) }
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(::play, ::showError)
        )
    }

    private fun play(stream: RtsStream) {
        binding.loading.isVisible = false
        val item = MediaItem.Builder()
            .setUri(stream.url)
            .setMimeType(
                if (stream.isDash) MimeTypes.APPLICATION_MPD else MimeTypes.APPLICATION_M3U8
            )
        stream.licenseUrl?.let {
            item.setDrmConfiguration(
                MediaItem.DrmConfiguration.Builder(C.WIDEVINE_UUID).setLicenseUri(it).build()
            )
        }
        player.setMediaItem(item.build())
        player.prepare()
        player.playWhenReady = true
    }

    private fun retry() {
        val channel = selected
        if (channel == null) loadChannels(null) else play(channel)
    }

    private fun showLoading() {
        binding.errorPanel.isVisible = false
        binding.loading.isVisible = true
        binding.player.useController = true
    }

    private fun showError(error: Throwable) {
        Log.e(TAG, "Could not play ${selected?.title}", error)
        binding.loading.isVisible = false
        // its buttons would be in front of the message
        binding.player.useController = false
        binding.errorText.setText(
            if (error is RtsBlockedException && error.isOutsideSwitzerland) {
                R.string.rts_only_in_switzerland
            } else {
                R.string.rts_error
            }
        )
        binding.errorPanel.isVisible = true
    }

    // endregion

    private fun updateColumns() {
        val width = binding.channels.width / resources.displayMetrics.density
        val columns = (width / MIN_CHANNEL_WIDTH_DP).toInt().coerceIn(2, 4)
        val manager = binding.channels.layoutManager as? GridLayoutManager
        if (manager?.spanCount != columns) {
            binding.channels.layoutManager = GridLayoutManager(this, columns)
        }
    }

    private inner class ChannelsAdapter : RecyclerView.Adapter<ChannelHolder>() {
        override fun getItemCount() = channels.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = ChannelHolder(
            ItemRtsChannelBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        )

        override fun onBindViewHolder(holder: ChannelHolder, position: Int) {
            val channel = channels[position]
            holder.binding.run {
                imageFrame.setAspectRatio(16 / 9f)
                title.text = channel.title
                root.isSelected = channel == selected
                CoilHelper.loadThumbnail(image, channel.imageUrl)
                root.setOnClickListener { play(channel) }
            }
        }
    }

    private class ChannelHolder(val binding: ItemRtsChannelBinding) :
        RecyclerView.ViewHolder(binding.root)

    companion object {
        private val TAG = RtsActivity::class.java.simpleName
        private const val KEY_CHANNEL = "channel"
        private const val MIN_CHANNEL_WIDTH_DP = 170
        private const val MAX_PLAYER_HEIGHT = 0.6f

        @JvmStatic
        fun open(context: Context) = context.startActivity(Intent(context, RtsActivity::class.java))
    }
}
