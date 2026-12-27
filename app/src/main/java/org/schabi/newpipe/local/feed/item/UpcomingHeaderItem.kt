package org.schabi.newpipe.local.feed.item

import android.view.View
import com.xwray.groupie.viewbinding.BindableItem
import org.schabi.newpipe.R
import org.schabi.newpipe.databinding.FeedUpcomingHeaderBinding

/**
 * Stands for the videos that have yet to start, which are only shown once this is tapped.
 */
data class UpcomingHeaderItem(
    private val count: Int,
    private val isExpanded: Boolean
) : BindableItem<FeedUpcomingHeaderBinding>() {

    // there is only one, and streams have positive ids
    override fun getId() = -1L

    override fun getLayout() = R.layout.feed_upcoming_header

    override fun initializeViewBinding(view: View) = FeedUpcomingHeaderBinding.bind(view)

    override fun bind(viewBinding: FeedUpcomingHeaderBinding, position: Int) {
        viewBinding.upcomingTitle.text = viewBinding.root.resources
            .getQuantityString(R.plurals.feed_upcoming_count, count, count)
        viewBinding.upcomingArrow.rotation = if (isExpanded) 180f else 0f
    }

    override fun getSpanSize(spanCount: Int, position: Int) = spanCount
}
