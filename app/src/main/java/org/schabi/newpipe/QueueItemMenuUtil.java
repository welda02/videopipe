package org.schabi.newpipe;

import static org.schabi.newpipe.util.SparseItemUtil.fetchStreamInfoAndSaveToDatabase;
import static org.schabi.newpipe.util.external_communication.ShareUtils.shareText;

import android.content.Context;
import android.view.ContextThemeWrapper;
import android.view.View;
import android.widget.PopupMenu;

import androidx.annotation.Nullable;
import androidx.fragment.app.FragmentManager;

import com.google.android.material.snackbar.Snackbar;

import org.schabi.newpipe.database.stream.model.StreamEntity;
import org.schabi.newpipe.download.DownloadDialog;
import org.schabi.newpipe.local.dialog.PlaylistDialog;
import org.schabi.newpipe.player.playqueue.PlayQueue;
import org.schabi.newpipe.player.playqueue.PlayQueueItem;
import org.schabi.newpipe.util.NavigationHelper;
import org.schabi.newpipe.util.SparseItemUtil;

import java.util.List;

public final class QueueItemMenuUtil {
    private QueueItemMenuUtil() {
    }

    /**
     * Removes an item from the queue and offers to put it back, as it is easily swiped by accident.
     *
     * @param playQueue the queue
     * @param index     the index of the item to remove
     * @param view      a view of the activity to show the message in, or null not to show any
     */
    public static void removeWithUndo(final PlayQueue playQueue,
                                      final int index,
                                      @Nullable final View view) {
        final PlayQueueItem item = playQueue.getItem(index);
        if (item == null) {
            return;
        }
        playQueue.remove(index);
        if (view == null || playQueue.isEmpty()) {
            return; // the player closes when there is nothing left
        }
        Snackbar.make(view, view.getContext().getString(R.string.play_queue_removed,
                        item.getTitle()), Snackbar.LENGTH_LONG)
                .setAction(R.string.undo, v -> {
                    if (!playQueue.isDisposed()) {
                        playQueue.restore(index, item);
                    }
                })
                .show();
    }

    public static void openPopupMenu(final PlayQueue playQueue,
                                     final PlayQueueItem item,
                                     final View view,
                                     final boolean hideDetails,
                                     final FragmentManager fragmentManager,
                                     final Context context) {
        final ContextThemeWrapper themeWrapper =
                new ContextThemeWrapper(context, R.style.DarkPopupMenu);

        // the view itself is going to be removed, too
        final View snackbarParent = view.getRootView().findViewById(android.R.id.content);
        final PopupMenu popupMenu = new PopupMenu(themeWrapper, view);
        popupMenu.inflate(R.menu.menu_play_queue_item);

        final int position = playQueue.indexOf(item);
        popupMenu.getMenu().findItem(R.id.menu_item_play_next).setVisible(
                position != playQueue.getIndex() && position != playQueue.getIndex() + 1);

        if (hideDetails) {
            popupMenu.getMenu().findItem(R.id.menu_item_details).setVisible(false);
        }

        popupMenu.setOnMenuItemClickListener(menuItem -> {
            final int itemId = menuItem.getItemId();
            if (itemId == R.id.menu_item_remove) {
                removeWithUndo(playQueue, playQueue.indexOf(item), snackbarParent);
                return true;
            } else if (itemId == R.id.menu_item_play_next) {
                playQueue.moveNext(playQueue.indexOf(item));
                return true;
            } else if (itemId == R.id.menu_item_details) {
                // playQueue is null since we don't want any queue change
                NavigationHelper.openVideoDetail(context, item.getServiceId(),
                        item.getUrl(), item.getTitle(), null,
                        false);
                return true;
            } else if (itemId == R.id.menu_item_append_playlist) {
                PlaylistDialog.createCorrespondingDialog(
                        context,
                        List.of(new StreamEntity(item)),
                        dialog -> dialog.show(
                                fragmentManager,
                                "QueueItemMenuUtil@append_playlist"
                        )
                );

                return true;
            } else if (itemId == R.id.menu_item_channel_details) {
                SparseItemUtil.fetchUploaderUrlIfSparse(context, item.getServiceId(),
                        item.getUrl(), item.getUploaderUrl(),
                        // An intent must be used here.
                        // Opening with FragmentManager transactions is not working,
                        // as PlayQueueActivity doesn't use fragments.
                        uploaderUrl -> NavigationHelper.openChannelFragmentUsingIntent(
                                context, item.getServiceId(), uploaderUrl, item.getUploader()
                        ));
                return true;
            } else if (itemId == R.id.menu_item_share) {
                shareText(context, item.getTitle(), item.getUrl(),
                        item.getThumbnails());
                return true;
            } else if (itemId == R.id.menu_item_download) {
                fetchStreamInfoAndSaveToDatabase(context, item.getServiceId(), item.getUrl(),
                        info -> {
                            final DownloadDialog downloadDialog = new DownloadDialog(context,
                                    info);
                            downloadDialog.show(fragmentManager, "downloadDialog");
                        });
                return true;
            }
            return false;
        });

        popupMenu.show();
    }
}
