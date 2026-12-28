package org.schabi.newpipe

import android.content.Context
import android.content.Intent
import android.util.Log
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.PendingIntentCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.preference.PreferenceManager
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequest
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.grack.nanojson.JsonParser
import com.grack.nanojson.JsonParserException
import java.io.IOException
import java.util.concurrent.TimeUnit
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.util.ReleaseVersionUtil

class NewVersionWorker(
    context: Context,
    workerParams: WorkerParameters
) : Worker(context, workerParams) {

    private val isManual = inputData.getBoolean(IS_MANUAL, false)
    private val prefs = PreferenceManager.getDefaultSharedPreferences(applicationContext)

    /**
     * Shows a notification that opens the download of the release if it is newer than this app.
     * Unless the check is manual, that is only done once for each release.
     */
    private fun compareAppVersionAndShowNotification(release: VideoPipeRelease) {
        val installedNumber = VideoPipeRelease.numberOf(BuildConfig.VERSION_NAME) ?: return
        if (installedNumber >= release.number) {
            showToastIfManual(R.string.app_update_unavailable_toast)
            return
        }

        val notifiedKey = applicationContext.getString(R.string.update_notified_number_key)
        if (!isManual && prefs.getInt(notifiedKey, 0) >= release.number) {
            return
        }
        // the notification might be disabled or go unnoticed
        showToastIfManual(R.string.app_update_available_notification_title)

        // A pending intent to open the apk location url in the browser.
        val intent = Intent(Intent.ACTION_VIEW, release.downloadUrl.toUri())
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val pendingIntent = PendingIntentCompat.getActivity(
            applicationContext,
            0,
            intent,
            0,
            false
        )
        val channelId = applicationContext.getString(R.string.app_update_notification_channel_id)
        val notificationBuilder = NotificationCompat.Builder(applicationContext, channelId)
            .setSmallIcon(R.drawable.ic_newpipe_update)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .setContentTitle(
                applicationContext.getString(R.string.app_update_available_notification_title)
            )
            .setContentText(
                applicationContext.getString(
                    R.string.app_update_available_notification_text,
                    release.versionName
                )
            )

        val notificationManager = NotificationManagerCompat.from(applicationContext)
        if (notificationManager.areNotificationsEnabled()) {
            notificationManager.notify(2000, notificationBuilder.build())
            prefs.edit { putInt(notifiedKey, release.number) }
        }
    }

    private fun showToastIfManual(@StringRes text: Int) {
        if (isManual) {
            ContextCompat.getMainExecutor(applicationContext).execute {
                Toast.makeText(applicationContext, text, Toast.LENGTH_LONG).show()
            }
        }
    }

    @Throws(IOException::class, ReCaptchaException::class)
    private fun checkNewVersion() {
        // Check if the current apk is one that was published, otherwise it can't be updated.
        if (!ReleaseVersionUtil.isReleaseApk) {
            return
        }

        if (!isManual) {
            // Check if the last request has happened a certain time ago
            // to reduce the number of API requests.
            val expiry = prefs.getLong(applicationContext.getString(R.string.update_expiry_key), 0)
            if (!ReleaseVersionUtil.isLastUpdateCheckExpired(expiry)) {
                return
            }
        }

        val response = DownloaderImpl.getInstance().get(VideoPipeRelease.LATEST_URL)
        if (response.responseCode() != 200) {
            throw IOException("GitHub answered with ${response.responseCode()}")
        }
        prefs.edit {
            putLong(
                applicationContext.getString(R.string.update_expiry_key),
                ReleaseVersionUtil.coerceUpdateCheckExpiry(null)
            )
        }
        val release = try {
            VideoPipeRelease.from(JsonParser.`object`().from(response.responseBody()))
        } catch (e: JsonParserException) {
            throw IOException("Invalid answer from GitHub", e)
        }
        release?.let(::compareAppVersionAndShowNotification)
    }

    override fun doWork(): Result {
        return try {
            checkNewVersion()
            Result.success()
        } catch (e: IOException) {
            Log.w(TAG, "Could not check for a new release", e)
            showToastIfManual(R.string.update_check_failed)
            Result.failure()
        } catch (e: ReCaptchaException) {
            Log.w(TAG, "Too many requests to GitHub", e)
            showToastIfManual(R.string.update_check_failed)
            Result.failure()
        }
    }

    companion object {
        private val TAG = NewVersionWorker::class.java.simpleName
        private const val IS_MANUAL = "isManual"
        private const val PERIODIC_WORK_NAME = App.PACKAGE_NAME + "_update_check"
        private const val INTERVAL_HOURS = 12L

        /**
         * Checks for a new release on GitHub now, and shows a notification if there is one.
         *
         * @param isManual whether the user asked for it, in which case the result is always shown;
         *                 otherwise nothing is done if the last check was not long ago
         */
        @JvmStatic
        fun enqueueNewVersionCheckingWork(context: Context, isManual: Boolean) {
            val workRequest = OneTimeWorkRequestBuilder<NewVersionWorker>()
                .setInputData(workDataOf(IS_MANUAL to isManual))
                .build()
            WorkManager.getInstance(context).enqueue(workRequest)
        }

        /**
         * Schedules or cancels the checks while the app is closed depending on the settings.
         */
        @JvmStatic
        fun initialize(context: Context) {
            val prefs = PreferenceManager.getDefaultSharedPreferences(context)
            val isEnabled = ReleaseVersionUtil.isReleaseApk &&
                prefs.getBoolean(context.getString(R.string.update_app_key), false) &&
                prefs.getBoolean(context.getString(R.string.update_check_consent_key), false)
            val workManager = WorkManager.getInstance(context)
            if (!isEnabled) {
                workManager.cancelUniqueWork(PERIODIC_WORK_NAME)
                return
            }

            workManager.enqueueUniquePeriodicWork(
                PERIODIC_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequest.Builder(
                    NewVersionWorker::class.java,
                    INTERVAL_HOURS,
                    TimeUnit.HOURS
                ).setConstraints(
                    Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
                ).build()
            )
        }
    }
}
