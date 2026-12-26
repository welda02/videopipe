package org.schabi.newpipe.local.feed.service

import android.content.Context
import android.util.Log
import androidx.core.content.edit
import androidx.preference.PreferenceManager
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicInteger
import org.schabi.newpipe.MainActivity
import org.schabi.newpipe.R
import org.schabi.newpipe.database.subscription.SubscriptionEntity
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.feed.FeedInfo
import org.schabi.newpipe.local.feed.FeedDatabaseManager

/**
 * Finds out whether a YouTube channel has something new with a single small request, so that its
 * pages, which are way heavier, only have to be loaded when they are really needed.
 */
class FeedChecker(context: Context, private val feedDatabaseManager: FeedDatabaseManager) {

    /**
     * @param isUnchanged whether there is nothing to load for this channel
     * @param signature what the channel contained, to be given to [remember] once it is loaded
     */
    data class Result(val isUnchanged: Boolean, val signature: String?)

    private val signatures =
        context.getSharedPreferences("feed_signatures", Context.MODE_PRIVATE)

    // choosing other tabs to be loaded changes what is expected from a channel
    private val tabs = PreferenceManager.getDefaultSharedPreferences(context)
        .getStringSet(context.getString(R.string.feed_fetch_channel_tabs_key), null)
        ?.sorted()?.joinToString().orEmpty()

    private val failuresInARow = AtomicInteger()

    fun check(subscription: SubscriptionEntity): Result {
        // if YouTube does not serve these small feeds, don't lose time with them
        if (subscription.serviceId != ServiceList.YouTube.serviceId ||
            failuresInARow.get() >= MAX_FAILURES_IN_A_ROW
        ) {
            return NEEDS_LOADING
        }

        return try {
            val feedExtractor = ServiceList.YouTube.getFeedExtractor(subscription.url)
                ?: return NEEDS_LOADING
            val uploads = FeedInfo.getInfo(feedExtractor).relatedItems
            failuresInARow.set(0)

            val signature = signatureOf(
                subscription.url.orEmpty() + tabs,
                uploads.map { videoId(it.url) }
            )
            val recentUploads = uploads
                .filter {
                    val date = it.uploadDate?.offsetDateTime()
                    date == null || date.isAfter(FeedDatabaseManager.FEED_OLDEST_ALLOWED_DATE)
                }
                .map { videoId(it.url) }

            Result(
                !feedDatabaseManager.needsFullUpdate(subscription.uid) && (
                    signatures.getString(subscription.uid.toString(), null) == signature ||
                        feedDatabaseManager.getStreamUrls(subscription.uid)
                            .mapTo(HashSet(), ::videoId)
                            .containsAll(recentUploads)
                    ),
                signature
            )
        } catch (e: Exception) {
            failuresInARow.incrementAndGet()
            if (MainActivity.DEBUG) {
                Log.d(TAG, "Could not check ${subscription.url}, loading it normally", e)
            }
            NEEDS_LOADING
        }
    }

    /**
     * To be called once a channel was completely loaded. Uploads that the user does not want in
     * the feed (e.g. Shorts) are never stored, but must not cause a complete loading every time.
     */
    fun remember(subscriptionId: Long, signature: String) {
        signatures.edit { putString(subscriptionId.toString(), signature) }
    }

    companion object {
        private val TAG = FeedChecker::class.java.simpleName
        private const val MAX_FAILURES_IN_A_ROW = 6
        private val NEEDS_LOADING = Result(false, null)
        private val VIDEO_ID = Regex("(?:[?&]v=|/shorts/|/live/|youtu\\.be/)([\\w-]{11})")

        /**
         * The same video may have several urls, e.g. feeds use /shorts/ but channel pages don't.
         */
        internal fun videoId(url: String): String = VIDEO_ID.find(url)?.groupValues?.get(1) ?: url

        internal fun signatureOf(channel: String, videoIds: List<String>): String = MessageDigest.getInstance("SHA-256")
            .digest((listOf(channel) + videoIds.sorted()).joinToString("\n").toByteArray())
            .joinToString("") { "%02x".format(it) }
    }
}
