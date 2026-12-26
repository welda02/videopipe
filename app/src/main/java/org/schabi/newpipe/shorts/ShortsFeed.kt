/*
 * SPDX-FileCopyrightText: 2026 VideoPipe contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package org.schabi.newpipe.shorts

import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabs
import org.schabi.newpipe.extractor.linkhandler.ListLinkHandler
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.util.ExtractorHelper

/** Continues a list of shorts with further ones by the channel of the last one. */
class ShortsFeed(known: List<Short>) {
    private val knownIds = known.mapTo(mutableSetOf()) { it.id }
    private var tab: ListLinkHandler? = null
    private var nextPage: Page? = null

    var isComplete = false
        private set

    /** Uses the network, and must not be called again before it returned. */
    fun loadMore(serviceId: Int, channelUrl: String): List<Short> {
        repeat(MAX_PAGES_AT_ONCE) {
            if (isComplete) {
                return emptyList()
            }
            val newShorts = loadPage(serviceId, channelUrl)
                .filterIsInstance<StreamInfoItem>()
                .map { Short.of(it) }
                .filter { knownIds.add(it.id) }
            if (newShorts.isNotEmpty()) {
                return newShorts
            }
        }
        return emptyList()
    }

    private fun loadPage(serviceId: Int, channelUrl: String): List<InfoItem> {
        val currentTab = tab
        if (currentTab != null) {
            val page = ExtractorHelper.getMoreChannelTabItems(serviceId, currentTab, nextPage)
                .blockingGet()
            continueWith(page.nextPage)
            return page.items
        }

        val shortsTab = ExtractorHelper.getChannelInfo(serviceId, channelUrl, false)
            .blockingGet()
            .tabs
            .firstOrNull { ChannelTabs.SHORTS in it.contentFilters }
        if (shortsTab == null) {
            isComplete = true
            return emptyList()
        }
        val info = ExtractorHelper.getChannelTab(serviceId, shortsTab, false).blockingGet()
        tab = shortsTab
        continueWith(info.nextPage)
        return info.relatedItems
    }

    private fun continueWith(page: Page?) {
        nextPage = page
        isComplete = !Page.isValid(page)
    }

    companion object {
        /** Pages may contain only shorts that are already in the list. */
        private const val MAX_PAGES_AT_ONCE = 8
    }
}
