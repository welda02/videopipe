package org.schabi.newpipe.local.feed.service

import android.content.Context
import android.util.Log
import androidx.preference.PreferenceManager
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequest
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.rxjava3.RxWorker
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers
import io.reactivex.rxjava3.core.Single
import java.util.concurrent.TimeUnit
import org.schabi.newpipe.App
import org.schabi.newpipe.R
import org.schabi.newpipe.database.subscription.NotificationMode
import org.schabi.newpipe.local.feed.notifications.NotificationHelper

/**
 * Refreshes the feed from time to time, if the user wants it, so that it is ready when opened.
 */
class FeedRefreshWorker(
    context: Context,
    workerParams: WorkerParameters
) : RxWorker(context, workerParams) {

    private val feedLoadManager = FeedLoadManager(context)

    override fun createWork(): Single<Result> = feedLoadManager.startLoading()
        .observeOn(AndroidSchedulers.mainThread())
        .map { feed ->
            // The videos found here are not new anymore for the NotificationWorker
            if (NotificationHelper.areNewStreamsNotificationsEnabled(applicationContext) &&
                NotificationHelper.areNotificationsEnabledOnDevice(applicationContext)
            ) {
                val notificationHelper = NotificationHelper(applicationContext)
                feed.mapNotNull { it.value }
                    .filter {
                        it.notificationMode == NotificationMode.ENABLED &&
                            it.newStreams.isNotEmpty()
                    }
                    .forEach(notificationHelper::displayNewStreamsNotifications)
            }
            Result.success()
        }
        .doOnError { Log.e(TAG, "Could not refresh the feed", it) }
        .onErrorReturnItem(Result.failure())

    override fun onStopped() {
        feedLoadManager.cancel()
        super.onStopped()
    }

    companion object {
        private val TAG = FeedRefreshWorker::class.java.simpleName
        private const val WORK_NAME = App.PACKAGE_NAME + "_feed_refresh"
        private const val INTERVAL_HOURS = 2L

        /**
         * Schedules or cancels the refreshes depending on the settings.
         */
        @JvmStatic
        fun initialize(context: Context) {
            val isEnabled = PreferenceManager.getDefaultSharedPreferences(context)
                .getBoolean(context.getString(R.string.feed_background_refresh_key), false)
            val workManager = WorkManager.getInstance(context)
            if (!isEnabled) {
                workManager.cancelUniqueWork(WORK_NAME)
                return
            }

            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.UNMETERED)
                .setRequiresBatteryNotLow(true)
                .build()
            workManager.enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequest.Builder(
                    FeedRefreshWorker::class.java,
                    INTERVAL_HOURS,
                    TimeUnit.HOURS
                ).setConstraints(constraints).build()
            )
        }
    }
}
