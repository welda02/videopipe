/*
 * SPDX-FileCopyrightText: 2026 VideoPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.player.sponsorblock

import com.grack.nanojson.JsonArray
import com.grack.nanojson.JsonObject
import com.grack.nanojson.JsonParser
import com.grack.nanojson.JsonParserException
import com.grack.nanojson.JsonWriter
import java.io.IOException
import java.security.MessageDigest
import kotlin.math.roundToLong
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/** A part of a video that viewers reported, e.g. as being an advertisement by the creator. */
data class SponsorSegment(val category: String, val startMs: Long, val endMs: Long)

/**
 * Client for the [SponsorBlock API](https://wiki.sponsor.ajay.app/w/API_Docs).
 *
 * Only the first characters of the hash of the video id are sent. The answer contains the segments
 * of all videos whose hash starts the same way, so the server does not know which one is watched.
 */
object SponsorBlockApi {
    private const val ENDPOINT = "https://sponsor.ajay.app/api/skipSegments"
    private const val HASH_PREFIX_LENGTH = 4
    private const val HTTP_NOT_FOUND = 404

    /** @throws IOException if the segments could not be loaded or understood */
    fun loadSegments(
        client: OkHttpClient,
        videoId: String,
        categories: Set<String>
    ): List<SponsorSegment> {
        val request = Request.Builder().url(buildUrl(videoId, categories)).build()
        client.newCall(request).execute().use { response ->
            if (response.code == HTTP_NOT_FOUND) {
                return emptyList() // nobody reported anything
            }
            if (!response.isSuccessful) {
                throw IOException("SponsorBlock answered with HTTP ${response.code}")
            }
            return parse(response.body.string(), videoId, categories)
        }
    }

    fun buildUrl(videoId: String, categories: Set<String>): HttpUrl = ENDPOINT.toHttpUrl()
        .newBuilder()
        .addPathSegment(sha256(videoId).take(HASH_PREFIX_LENGTH))
        .addQueryParameter("categories", JsonWriter.string(JsonArray(categories.sorted())))
        .addQueryParameter("actionTypes", JsonWriter.string(JsonArray(listOf("skip"))))
        .build()

    /** @throws IOException if the answer is not the expected JSON */
    fun parse(json: String, videoId: String, categories: Set<String>): List<SponsorSegment> {
        val videos = try {
            JsonParser.array().from(json)
        } catch (e: JsonParserException) {
            throw IOException("Unexpected answer from SponsorBlock", e)
        }
        return videos.filterIsInstance<JsonObject>()
            .filter { it.getString("videoID") == videoId }
            .flatMap { it.getArray("segments").filterIsInstance<JsonObject>() }
            .filter { it.getString("actionType", "skip") == "skip" }
            .mapNotNull(::parseSegment)
            .filter { it.category in categories }
            .sortedBy { it.startMs }
    }

    private fun parseSegment(segment: JsonObject): SponsorSegment? {
        val category = segment.getString("category") ?: return null
        val times = segment.getArray("segment")
        if (times.size != 2) {
            return null
        }
        val startMs = (times.getDouble(0) * 1000).roundToLong()
        val endMs = (times.getDouble(1) * 1000).roundToLong()
        return SponsorSegment(category, startMs, endMs).takeIf { startMs in 0 until endMs }
    }

    private fun sha256(text: String): String = MessageDigest.getInstance("SHA-256")
        .digest(text.toByteArray())
        .joinToString("") { "%02x".format(it) }
}
