/*
 * SPDX-FileCopyrightText: 2026 VideoPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.shorts

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.SeekBar
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.IntentCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.fragment.app.FragmentManager
import androidx.fragment.app.commit
import androidx.preference.PreferenceManager
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import com.google.android.exoplayer2.C
import com.google.android.exoplayer2.ExoPlayer
import com.google.android.exoplayer2.PlaybackException
import com.google.android.exoplayer2.Player
import com.google.android.exoplayer2.audio.AudioAttributes
import com.google.android.exoplayer2.upstream.DefaultBandwidthMeter
import com.google.android.exoplayer2.video.VideoSize
import com.google.android.material.bottomsheet.BottomSheetBehavior
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers
import io.reactivex.rxjava3.core.Single
import io.reactivex.rxjava3.disposables.CompositeDisposable
import io.reactivex.rxjava3.disposables.SerialDisposable
import io.reactivex.rxjava3.schedulers.Schedulers
import org.schabi.newpipe.R
import org.schabi.newpipe.database.stream.model.StreamEntity
import org.schabi.newpipe.databinding.ActivityShortsBinding
import org.schabi.newpipe.download.DownloadDialog
import org.schabi.newpipe.extractor.stream.StreamExtractor
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.VideoStream
import org.schabi.newpipe.fragments.list.comments.CommentsFragment
import org.schabi.newpipe.local.dialog.PlaylistDialog
import org.schabi.newpipe.local.history.HistoryRecordManager
import org.schabi.newpipe.player.helper.PlayerDataSource
import org.schabi.newpipe.player.playqueue.SinglePlayQueue
import org.schabi.newpipe.player.resolver.VideoPlaybackResolver
import org.schabi.newpipe.util.ExtractorHelper
import org.schabi.newpipe.util.ListHelper
import org.schabi.newpipe.util.NavigationHelper
import org.schabi.newpipe.util.ThemeHelper
import org.schabi.newpipe.util.external_communication.ShareUtils

/**
 * Plays shorts in full height, one after the other by swiping. It has its own simple player, as the
 * main one is made for a queue of videos that continue in the background.
 */
class ShortsActivity : AppCompatActivity() {
    private lateinit var binding: ActivityShortsBinding
    private lateinit var shorts: MutableList<Short>
    private lateinit var adapter: ShortsAdapter
    private lateinit var feed: ShortsFeed
    private lateinit var player: ExoPlayer
    private lateinit var resolver: VideoPlaybackResolver
    private lateinit var commentsBehavior: BottomSheetBehavior<View>

    private val disposables = CompositeDisposable()
    private val loading = SerialDisposable()
    private var loadingMore = false

    private var position = RecyclerView.NO_POSITION
    private var info: StreamInfo? = null
    private var retried = false
    private var seeking = false
    private var resumeOnStart = false

    private val updateProgress = object : Runnable {
        override fun run() {
            showProgress()
            binding.root.postDelayed(this, PROGRESS_INTERVAL_MS)
        }
    }

    private val closeCommentsOnBack = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            if (!supportFragmentManager.popBackStackImmediate()) { // replies to a comment
                hideComments()
            }
        }
    }

    // region Lifecycle

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeHelper.setDayNightMode(this)
        ThemeHelper.setTheme(this)
        super.onCreate(savedInstanceState)

        val initialShorts = shortsOf(intent)
        if (initialShorts.isEmpty()) {
            finish()
            return
        }
        shorts = initialShorts.toMutableList()
        feed = ShortsFeed(initialShorts)

        binding = ActivityShortsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.close.setOnClickListener { finish() }

        initPlayer()
        initComments()
        initSystemBars()
        initPager(savedInstanceState?.getInt(KEY_INDEX) ?: intent.getIntExtra(KEY_INDEX, 0))
        onBackPressedDispatcher.addCallback(this, closeCommentsOnBack)
    }

    override fun onStart() {
        super.onStart()
        if (resumeOnStart && ::player.isInitialized) {
            player.play()
        }
        resumeOnStart = false
    }

    override fun onStop() {
        super.onStop()
        if (::player.isInitialized) {
            resumeOnStart = player.playWhenReady
            player.pause()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(KEY_INDEX, position)
    }

    override fun onDestroy() {
        disposables.dispose()
        loading.dispose()
        if (::player.isInitialized) {
            binding.root.removeCallbacks(updateProgress)
            player.release()
        }
        super.onDestroy()
    }

    // endregion
    // region Views

    private fun initSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        @Suppress("DEPRECATION")
        window.statusBarColor = Color.TRANSPARENT
        @Suppress("DEPRECATION")
        window.navigationBarColor = Color.TRANSPARENT
        WindowCompat.getInsetsController(window, binding.root).run {
            // there is always a dark gradient or the video below them
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, windowInsets ->
            val bars = windowInsets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            adapter.insets = bars
            binding.topBar.updatePadding(left = bars.left, top = bars.top, right = bars.right)
            binding.fragmentHolder.updatePadding(bottom = bars.bottom)
            WindowInsetsCompat.CONSUMED
        }
    }

    private fun initPager(index: Int) {
        adapter = ShortsAdapter(shorts, ::initPage)
        binding.pager.adapter = adapter
        binding.pager.offscreenPageLimit = 1
        val start = index.coerceIn(shorts.indices)
        binding.pager.setCurrentItem(start, false)
        binding.pager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                binding.pager.post { showPage(position) }
            }
        })
        binding.pager.post { showPage(start) }
    }

    /** Only the page that is currently shown can be clicked, so its short is the current one. */
    private fun initPage(page: ShortsAdapter.ShortHolder) = with(page.binding) {
        root.setOnClickListener { togglePlaying() }
        retry.setOnClickListener { load(forceLoad = true) }
        channelAvatar.setOnClickListener { openChannel() }
        channelName.setOnClickListener { openChannel() }
        comments.setOnClickListener { showComments() }
        share.setOnClickListener {
            currentShort()?.let {
                ShareUtils.shareText(this@ShortsActivity, it.title, it.url, it.thumbnailUrl)
            }
        }
        save.setOnClickListener { saveToPlaylist() }
        download.setOnClickListener {
            info?.let {
                DownloadDialog(this@ShortsActivity, it).show(supportFragmentManager, "download")
            }
        }
        openAsVideo.setOnClickListener { openAsVideo() }
        seekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                if (fromUser) {
                    player.seekTo(progress.toLong())
                }
            }

            override fun onStartTrackingTouch(bar: SeekBar) {
                seeking = true
            }

            override fun onStopTrackingTouch(bar: SeekBar) {
                seeking = false
            }
        })
    }

    private fun currentShort(): Short? = shorts.getOrNull(position)

    private fun pageAt(position: Int): ShortsAdapter.ShortHolder? = (binding.pager.getChildAt(0) as RecyclerView)
        .findViewHolderForAdapterPosition(position) as? ShortsAdapter.ShortHolder

    private fun showProgress() {
        val page = pageAt(position) ?: return
        val duration = player.duration
        if (duration == C.TIME_UNSET || seeking) {
            return
        }
        page.binding.seekBar.max = duration.toInt()
        page.binding.seekBar.progress = player.currentPosition.toInt()
        page.binding.seekBar.secondaryProgress = player.bufferedPosition.toInt()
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
                // this also pauses what is playing in the main player
                true
            )
            .setHandleAudioBecomingNoisy(true)
            .build()
        player.repeatMode = Player.REPEAT_MODE_ONE
        player.addListener(PlayerListener())

        resolver = VideoPlaybackResolver(
            this,
            PlayerDataSource(this, DefaultBandwidthMeter.getSingletonInstance(this)),
            object : VideoPlaybackResolver.QualityResolver {
                override fun getDefaultResolutionIndex(sortedVideos: List<VideoStream>) = ListHelper.getDefaultResolutionIndex(this@ShortsActivity, sortedVideos)

                override fun getOverrideResolutionIndex(
                    sortedVideos: List<VideoStream>,
                    playbackQuality: String?
                ) = getDefaultResolutionIndex(sortedVideos)
            }
        )
    }

    private fun showPage(newPosition: Int) {
        if (newPosition == position || isDestroyed) {
            return
        }
        pageAt(position)?.showWaiting()
        position = newPosition
        player.playWhenReady = lifecycle.currentState.isAtLeast(
            androidx.lifecycle.Lifecycle.State.STARTED
        )
        retried = false
        load(forceLoad = false)
    }

    private fun load(forceLoad: Boolean) {
        val short = currentShort() ?: return
        player.stop()
        player.clearMediaItems()
        player.clearVideoSurface()
        info = null
        pageAt(position)?.run {
            showWaiting()
            binding.loading.isVisible = true
        }
        loading.set(
            ExtractorHelper.getStreamInfo(short.serviceId, short.url, forceLoad)
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(::play) {
                    Log.e(TAG, "Could not load ${short.url}", it)
                    showError(getString(R.string.shorts_error))
                }
        )
    }

    private fun play(newInfo: StreamInfo) {
        val page = pageAt(position) ?: return
        info = newInfo
        page.bind(newInfo)
        prepareNext(newInfo)

        val preferences = PreferenceManager.getDefaultSharedPreferences(this)
        if (newInfo.ageLimit != StreamExtractor.NO_AGE_LIMIT &&
            !preferences.getBoolean(getString(R.string.show_age_restricted_content), false)
        ) {
            showError(
                getString(
                    R.string.restricted_video,
                    getString(R.string.show_age_restricted_content_title)
                )
            )
            return
        }
        val source = resolver.resolve(newInfo)
        if (source == null) {
            showError(getString(R.string.shorts_error))
            return
        }
        player.setVideoTextureView(page.binding.video)
        player.setMediaSource(source)
        player.prepare()

        disposables.add(
            HistoryRecordManager(this).onViewed(newInfo)
                .onErrorComplete()
                .subscribe()
        )
    }

    /** Swiping should not be followed by a long wait. */
    private fun prepareNext(currentInfo: StreamInfo) {
        shorts.getOrNull(position + 1)?.let { next ->
            disposables.add(
                // the result is cached
                ExtractorHelper.getStreamInfo(next.serviceId, next.url, false)
                    .subscribeOn(Schedulers.io())
                    .subscribe({}, { Log.w(TAG, "Could not prepare ${next.url}", it) })
            )
        }

        val channelUrl = currentInfo.uploaderUrl
        if (loadingMore || feed.isComplete || channelUrl.isNullOrEmpty() ||
            position < shorts.size - LOAD_MORE_BEFORE_END
        ) {
            return
        }
        loadingMore = true
        disposables.add(
            Single.fromCallable { feed.loadMore(currentInfo.serviceId, channelUrl) }
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .doFinally { loadingMore = false }
                .subscribe({ more ->
                    val oldSize = shorts.size
                    shorts += more
                    adapter.notifyItemRangeInserted(oldSize, more.size)
                }, { Log.w(TAG, "Could not load more shorts", it) })
        )
    }

    private fun togglePlaying() {
        if (info == null || player.playbackState == Player.STATE_IDLE) {
            return
        }
        player.playWhenReady = !player.playWhenReady
        pageAt(position)?.binding?.playIcon?.isVisible = !player.playWhenReady
    }

    private fun showError(message: String) {
        pageAt(position)?.showError(message)
    }

    private inner class PlayerListener : Player.Listener {
        override fun onRenderedFirstFrame() {
            pageAt(position)?.binding?.thumbnail?.isVisible = false
        }

        override fun onVideoSizeChanged(size: VideoSize) {
            pageAt(position)?.setVideoSize(size.width, size.height, size.pixelWidthHeightRatio)
        }

        override fun onPlaybackStateChanged(state: Int) {
            if (state != Player.STATE_IDLE) {
                pageAt(position)?.binding?.loading?.isVisible = state == Player.STATE_BUFFERING
            }
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            // it may also be paused by unplugging the headphones or by another app
            pageAt(position)?.binding?.run {
                playIcon.isVisible = !playWhenReady && !errorPanel.isVisible
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            binding.root.keepScreenOn = isPlaying
            binding.root.removeCallbacks(updateProgress)
            if (isPlaying) {
                updateProgress.run()
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            Log.e(TAG, "Could not play ${currentShort()?.url}", error)
            if (retried) {
                showError(getString(R.string.shorts_error))
            } else {
                // the cached urls of the video may have expired
                retried = true
                load(forceLoad = true)
            }
        }
    }

    // endregion
    // region Actions

    private fun openChannel() {
        val current = info ?: return
        if (!current.uploaderUrl.isNullOrEmpty()) {
            NavigationHelper.openChannelFragmentUsingIntent(
                this,
                current.serviceId,
                current.uploaderUrl,
                current.uploaderName.orEmpty()
            )
            finish()
        }
    }

    private fun openAsVideo() {
        val current = info ?: return
        // the queue also prevents the page of the video from coming back here
        NavigationHelper.openVideoDetail(
            this,
            current.serviceId,
            current.url,
            current.name,
            SinglePlayQueue(current),
            false
        )
        finish()
    }

    private fun saveToPlaylist() {
        val current = info ?: return
        disposables.add(
            PlaylistDialog.createCorrespondingDialog(this, listOf(StreamEntity(current))) {
                it.show(supportFragmentManager, "playlist")
            }
        )
    }

    private fun initComments() {
        commentsBehavior = BottomSheetBehavior.from(binding.commentsPanel)
        commentsBehavior.isHideable = true
        commentsBehavior.skipCollapsed = true
        commentsBehavior.state = BottomSheetBehavior.STATE_HIDDEN
        commentsBehavior.addBottomSheetCallback(object : BottomSheetBehavior.BottomSheetCallback() {
            override fun onStateChanged(bottomSheet: View, newState: Int) {
                if (newState == BottomSheetBehavior.STATE_HIDDEN) {
                    onCommentsHidden()
                }
            }

            override fun onSlide(bottomSheet: View, slideOffset: Float) = Unit
        })
        binding.commentsScrim.setOnClickListener { hideComments() }
        binding.commentsClose.setOnClickListener { hideComments() }
        binding.root.addOnLayoutChangeListener { _, _, top, _, bottom, _, _, _, _ ->
            val height = ((bottom - top) * COMMENTS_HEIGHT).toInt()
            if (binding.commentsPanel.layoutParams.height != height) {
                binding.root.post {
                    binding.commentsPanel.updateLayoutParams { this.height = height }
                }
            }
        }
    }

    private fun showComments() {
        val short = currentShort() ?: return
        supportFragmentManager.commit {
            replace(
                R.id.fragment_holder,
                CommentsFragment.getInstance(short.serviceId, short.url, short.title)
            )
        }
        binding.commentsScrim.isVisible = true
        closeCommentsOnBack.isEnabled = true
        commentsBehavior.state = BottomSheetBehavior.STATE_EXPANDED
    }

    private fun hideComments() {
        commentsBehavior.state = BottomSheetBehavior.STATE_HIDDEN
    }

    private fun onCommentsHidden() {
        binding.commentsScrim.isVisible = false
        closeCommentsOnBack.isEnabled = false
        if (supportFragmentManager.isStateSaved) {
            return
        }
        supportFragmentManager
            .popBackStackImmediate(null, FragmentManager.POP_BACK_STACK_INCLUSIVE)
        supportFragmentManager.findFragmentById(R.id.fragment_holder)?.let {
            supportFragmentManager.commit { remove(it) }
        }
    }

    // endregion

    companion object {
        private val TAG = ShortsActivity::class.java.simpleName
        private const val KEY_SHORTS = "shorts"
        private const val KEY_INDEX = "index"
        private const val PROGRESS_INTERVAL_MS = 200L
        private const val LOAD_MORE_BEFORE_END = 3
        private const val COMMENTS_HEIGHT = 0.7f

        /** Too much data can't be passed to an activity. */
        private const val MAX_SHORTS = 200

        @JvmStatic
        fun isEnabled(context: Context): Boolean = PreferenceManager.getDefaultSharedPreferences(context)
            .getBoolean(context.getString(R.string.shorts_player_key), true)

        /**
         * @param shorts the shorts to swipe through, which are continued with others by the channel
         * @param index the position of the short to begin with
         */
        @JvmStatic
        fun open(context: Context, shorts: List<Short>, index: Int) {
            val first = (index - MAX_SHORTS / 2).coerceIn(0, maxOf(shorts.size - MAX_SHORTS, 0))
            context.startActivity(
                Intent(context, ShortsActivity::class.java)
                    .putExtra(KEY_SHORTS, ArrayList(shorts.drop(first).take(MAX_SHORTS)))
                    .putExtra(KEY_INDEX, index - first)
            )
        }

        private fun shortsOf(intent: Intent): List<Short> = IntentCompat.getSerializableExtra(intent, KEY_SHORTS, ArrayList::class.java)
            ?.filterIsInstance<Short>()
            .orEmpty()
    }
}
