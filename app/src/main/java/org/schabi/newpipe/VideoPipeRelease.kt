package org.schabi.newpipe

import com.grack.nanojson.JsonObject

/**
 * A release of VideoPipe on GitHub. They are told apart by the number at the end of their tag, as
 * the rest of it is the version of NewPipe they are based on.
 */
data class VideoPipeRelease(val versionName: String, val number: Int, val downloadUrl: String) {
    companion object {
        const val LATEST_URL = "https://api.github.com/repos/welda02/videopipe/releases/latest"

        private val TAG_REGEX = Regex("""v(.+)-videopipe\.(\d+)""")

        /**
         * @param release what the GitHub API returns for a release
         * @return null if it is not a release that can be installed
         */
        fun from(release: JsonObject): VideoPipeRelease? {
            val (base, number) = TAG_REGEX.matchEntire(release.getString("tag_name", ""))
                ?.destructured ?: return null
            val apkUrl = release.getArray("assets")
                ?.filterIsInstance<JsonObject>()
                ?.mapNotNull { it.getString("browser_download_url") }
                ?.firstOrNull { it.endsWith(".apk") } ?: return null
            return VideoPipeRelease("$base-$number", number.toIntOrNull() ?: return null, apkUrl)
        }

        /**
         * @param versionName the version name of an APK, e.g. 0.29.3-8
         * @return the number of its release, or null if it was not published
         */
        fun numberOf(versionName: String): Int? = versionName.substringAfterLast('-', "").toIntOrNull()
    }
}
