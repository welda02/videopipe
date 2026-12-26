package org.schabi.newpipe.error

import android.content.Context
import android.net.Uri
import android.os.Build
import androidx.core.net.toUri
import org.schabi.newpipe.BuildConfig
import org.schabi.newpipe.R
import org.schabi.newpipe.util.external_communication.ShareUtils

/**
 * Opens the page to create a GitHub issue, already filled in. The user has to send it from there.
 */
object IssueReport {
    // Servers refuse urls that are too long
    private const val MAX_BODY_LENGTH = 5000

    @JvmStatic
    fun open(context: Context) {
        val body = context.getString(
            R.string.report_problem_template,
            BuildConfig.VERSION_NAME,
            Build.VERSION.RELEASE,
            "${Build.MANUFACTURER} ${Build.MODEL}"
        )
        openIssue(context, "", body)
    }

    /**
     * @param report the complete report, which has to be in the clipboard as well if it is long
     */
    fun openForError(context: Context, title: String, report: String) {
        val body = if (isTooLong(report)) {
            context.getString(R.string.report_problem_paste)
        } else {
            report
        }
        openIssue(context, title, body)
    }

    fun isTooLong(report: String) = encodedLength(report) > MAX_BODY_LENGTH

    private fun openIssue(context: Context, title: String, body: String) {
        val url = (context.getString(R.string.github_url) + "/issues/new").toUri().buildUpon()
            .appendQueryParameter("title", title)
            .appendQueryParameter("body", body)
            .build()
        // not the GitHub app, which ignores the parameters
        ShareUtils.openUrlInBrowser(context, url.toString())
    }

    private fun encodedLength(text: String) = Uri.encode(text).length
}
