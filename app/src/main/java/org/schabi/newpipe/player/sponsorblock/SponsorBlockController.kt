/*
 * SPDX-FileCopyrightText: 2026 VideoPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.player.sponsorblock

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast
import com.google.android.exoplayer2.SeekParameters
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers
import io.reactivex.rxjava3.core.Single
import io.reactivex.rxjava3.disposables.SerialDisposable
import io.reactivex.rxjava3.schedulers.Schedulers
import org.schabi.newpipe.DownloaderImpl
import org.schabi.newpipe.R
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.player.Player
import org.schabi.newpipe.player.helper.PlayerHelper
import org.schabi.newpipe.player.ui.PlayerUi
import org.schabi.newpipe.util.StreamTypeUtil

/** Loads the segments of the video being played and skips them, in all kinds of players. */
class SponsorBlockController(private val player: Player) {
    private val context: Context = player.context
    private val handler = Handler(Looper.getMainLooper())
    private val checkPosition = Runnable { player.triggerProgressUpdate() }
    private val loading = SerialDisposable()

    private var videoUrl: String? = null
    private var tracker = SkipTracker(emptyList())

    val segments: List<SponsorSegment>
        get() = tracker.segments

    fun onMetadataChanged(info: StreamInfo) {
        if (info.url == videoUrl) {
            return // e.g. only the resolution changed
        }
        clear()
        videoUrl = info.url

        val categories = enabledCategories()
        if (info.serviceId != ServiceList.YouTube.serviceId ||
            StreamTypeUtil.isLiveStream(info.streamType) || categories.isEmpty()
        ) {
            return
        }
        val videoId = info.id
        val client = DownloaderImpl.getInstance()?.client ?: return
        loading.set(
            Single.fromCallable { SponsorBlockApi.loadSegments(client, videoId, categories) }
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(::setSegments) {
                    // the video can be watched without, so don't bother the user
                    Log.w(TAG, "Could not load SponsorBlock segments", it)
                }
        )
    }

    /** To be called regularly during playback. */
    fun onProgress(positionMs: Long, durationMs: Long) {
        handler.removeCallbacks(checkPosition)
        if (segments.isEmpty() || !player.isPlaying || durationMs <= 0 ||
            player.currentState == Player.STATE_PAUSED_SEEK ||
            // the next video may already be playing while its metadata is still being loaded
            player.currentStreamInfo.map { it.url }.orElse(null) != videoUrl
        ) {
            return
        }

        val toSkip = tracker.skipAt(positionMs)
        if (toSkip.isNotEmpty()) {
            seekExactlyTo(toSkip.last().endMs.coerceAtMost(durationMs))
            val names = toSkip.map { categoryName(it.category) }.distinct().joinToString()
            Toast.makeText(
                context,
                context.getString(R.string.sponsor_block_skipped, names),
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        // don't play the beginning of the segment until the next regular update
        val delay = tracker.timeToNextSegment(positionMs)?.let { it / player.playbackSpeed }
        if (delay != null && delay < Player.PROGRESS_LOOP_INTERVAL_MILLIS) {
            handler.postDelayed(checkPosition, delay.toLong() + 1)
        }
    }

    /** The same video is played once more. */
    fun onRestarted() = tracker.reset()

    fun clear() {
        handler.removeCallbacks(checkPosition)
        loading.set(null)
        videoUrl = null
        if (segments.isNotEmpty()) {
            setSegments(emptyList())
        }
    }

    private fun setSegments(newSegments: List<SponsorSegment>) {
        tracker = SkipTracker(newSegments)
        player.UIs().call(PlayerUi::onSponsorSegmentsChanged)
    }

    private fun seekExactlyTo(positionMs: Long) {
        val exoPlayer = player.exoPlayer
        // with the option for fast inexact seeking, it could end up within the segment again
        exoPlayer.setSeekParameters(SeekParameters.EXACT)
        player.seekTo(positionMs)
        exoPlayer.setSeekParameters(PlayerHelper.getSeekParameters(context))
    }

    private fun enabledCategories(): Set<String> {
        val prefs = player.prefs
        if (!prefs.getBoolean(context.getString(R.string.sponsor_block_key), true)) {
            return emptySet()
        }
        return prefs.getStringSet(context.getString(R.string.sponsor_block_categories_key), null)
            ?: context.resources.getStringArray(R.array.sponsor_block_default_categories).toSet()
    }

    private fun categoryName(category: String): String {
        val index = context.resources.getStringArray(R.array.sponsor_block_category_values)
            .indexOf(category)
        return context.resources.getStringArray(R.array.sponsor_block_category_names)
            .getOrElse(index) { category }
    }

    companion object {
        private val TAG = SponsorBlockController::class.java.simpleName
    }
}
