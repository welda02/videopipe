/*
 * SPDX-FileCopyrightText: 2026 VideoPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.rts

import com.grack.nanojson.JsonObject
import com.grack.nanojson.JsonParser
import com.grack.nanojson.JsonParserException
import java.io.IOException
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/** A channel of the RTS that can be watched live. */
data class RtsChannel(val urn: String, val title: String, val imageUrl: String?)

/** A live stream, which may be protected by Widevine. */
data class RtsStream(
    val url: String,
    val isDash: Boolean,
    val licenseUrl: String?,
    val needsToken: Boolean
)

/** The RTS does not provide the stream here, usually because it is only for Switzerland. */
class RtsBlockedException(val reason: String) : IOException("Blocked: $reason") {
    val isOutsideSwitzerland get() = reason == "GEOBLOCK" || reason == "VPNORPROXYDETECTED"
}

/** Client for the service from which the website of the RTS gets its live streams. */
class RtsApi(private val client: OkHttpClient) {

    fun getChannels(): List<RtsChannel> = parseChannels(get("$BASE_URL/2.0/rts/mediaList/video/livestreams.json"))

    /** @return a stream that can be played right away */
    fun getStream(channel: RtsChannel): RtsStream {
        val stream = parseStream(
            get("$BASE_URL/2.1/mediaComposition/byUrn/${channel.urn}.json?onlyChapters=true")
        )
        return if (stream.needsToken) withToken(stream) else stream
    }

    private fun withToken(stream: RtsStream): RtsStream {
        val url = stream.url.toHttpUrl()
        val directory = url.encodedPath.substringBeforeLast('/')
        val tokenUrl = TOKEN_URL.toHttpUrl().newBuilder()
            .addQueryParameter("acl", "$directory/*")
            .build()
        val parameters = get(tokenUrl.toString()).getObject("token")?.getString("authparams")
            ?: throw IOException("No token was provided")
        val separator = if (url.query == null) "?" else "&"
        return stream.copy(url = stream.url + separator + parameters, needsToken = false)
    }

    private fun get(url: String): JsonObject {
        client.newCall(Request.Builder().url(url).build()).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("The RTS answered with ${response.code}")
            }
            return parse(response.body.string())
        }
    }

    companion object {
        private const val BASE_URL = "https://il.srgssr.ch/integrationlayer"
        private const val TOKEN_URL = "https://tp.srgssr.ch/akahd/token"

        fun parse(json: String): JsonObject = try {
            JsonParser.`object`().from(json)
        } catch (e: JsonParserException) {
            throw IOException("Unexpected answer", e)
        }

        fun parseChannels(json: JsonObject): List<RtsChannel> = json.getArray("mediaList").orEmpty().filterIsInstance<JsonObject>()
            .filter { it.getString("urn") != null && it.getString("title") != null }
            .map {
                RtsChannel(it.getString("urn"), it.getString("title"), it.getString("imageUrl"))
            }

        /** Chooses the simplest stream that can be played, in the best quality. */
        fun parseStream(json: JsonObject): RtsStream {
            val chapters = json.getArray("chapterList").orEmpty().filterIsInstance<JsonObject>()
            val chapter = chapters.firstOrNull { it.getString("urn") == json.getString("chapterUrn") }
                ?: chapters.firstOrNull()
                ?: throw IOException("There is no live stream")
            chapter.getString("blockReason")?.let { throw RtsBlockedException(it) }

            return chapter.getArray("resourceList").orEmpty().filterIsInstance<JsonObject>()
                .sortedByDescending { it.getString("quality") == "HD" }
                .mapNotNull(::toStream)
                .minByOrNull {
                    // for protected streams, DASH is what Android supports best
                    when {
                        it.licenseUrl == null -> if (it.isDash) 1 else 0
                        else -> if (it.isDash) 2 else 3
                    }
                }
                ?: throw IOException("There is no supported live stream")
        }

        private fun toStream(resource: JsonObject): RtsStream? {
            val url = resource.getString("url") ?: return null
            val isDash = when (resource.getString("streaming")) {
                "HLS" -> false
                "DASH" -> true
                else -> return null
            }
            val protections = resource.getArray("drmList").orEmpty().filterIsInstance<JsonObject>()
            val licenseUrl = protections.firstOrNull { it.getString("type") == "WIDEVINE" }
                ?.getString("licenseUrl")
            if (protections.isNotEmpty() && licenseUrl == null) {
                return null
            }
            val token = resource.getString("tokenType") ?: "NONE"
            if (token != "NONE" && token != "AKAMAI") {
                return null
            }
            return RtsStream(url, isDash, licenseUrl, token == "AKAMAI")
        }
    }
}
