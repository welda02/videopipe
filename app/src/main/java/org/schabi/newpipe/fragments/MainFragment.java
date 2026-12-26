package org.schabi.newpipe.fragments;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.ActionBar;
import androidx.core.graphics.ColorUtils;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentStatePagerAdapterMenuWorkaround;
import androidx.interpolator.view.animation.FastOutSlowInInterpolator;
import androidx.preference.PreferenceManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewpager.widget.ViewPager;

import com.google.android.material.tabs.TabLayout;

import org.schabi.newpipe.BaseFragment;
import org.schabi.newpipe.R;
import org.schabi.newpipe.databinding.FragmentMainBinding;
import org.schabi.newpipe.error.ErrorInfo;
import org.schabi.newpipe.error.ErrorUtil;
import org.schabi.newpipe.error.UserAction;
import org.schabi.newpipe.local.playlist.LocalPlaylistFragment;
import org.schabi.newpipe.settings.tabs.Tab;
import org.schabi.newpipe.settings.tabs.TabsManager;
import org.schabi.newpipe.util.NavigationHelper;
import org.schabi.newpipe.util.ServiceHelper;
import org.schabi.newpipe.util.ThemeHelper;
import org.schabi.newpipe.views.FloatingNavBar;
import org.schabi.newpipe.views.ScrollableTabLayout;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

public class MainFragment extends BaseFragment implements TabLayout.OnTabSelectedListener {
    private static final int MAX_ITEMS_TO_SCROLL = 12;
    private static final int MAX_KEPT_PAGES = 4;
    private static final long PREPARE_FIRST_PAGE_DELAY_MS = 1000;
    private static final long PREPARE_NEXT_PAGE_DELAY_MS = 500;

    private FragmentMainBinding binding;
    private SelectedTabsPagerAdapter pagerAdapter;

    private final List<Tab> tabsList = new ArrayList<>();
    private TabsManager tabsManager;

    private boolean hasTabsChanged = false;

    private SharedPreferences prefs;
    private boolean youtubeRestrictedModeEnabled;
    private String youtubeRestrictedModeEnabledKey;
    private boolean mainTabsPositionBottom;
    private String mainTabsPositionKey;
    private boolean ignorePageScroll = false;
    private int pagerScrollState = ViewPager.SCROLL_STATE_IDLE;

    private final Runnable preparePages = this::prepareNextPage;

    /*//////////////////////////////////////////////////////////////////////////
    // Fragment's LifeCycle
    //////////////////////////////////////////////////////////////////////////*/

    @Override
    public void onCreate(final Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setHasOptionsMenu(true);
        tabsManager = TabsManager.getManager(activity);
        tabsManager.setSavedTabsListener(() -> {
            if (DEBUG) {
                Log.d(TAG, "TabsManager.SavedTabsChangeListener: "
                        + "onTabsChanged called, isResumed = " + isResumed());
            }
            if (isResumed()) {
                setupTabs();
            } else {
                hasTabsChanged = true;
            }
        });

        prefs = PreferenceManager.getDefaultSharedPreferences(requireContext());
        youtubeRestrictedModeEnabledKey = getString(R.string.youtube_restricted_mode_enabled);
        youtubeRestrictedModeEnabled = prefs.getBoolean(youtubeRestrictedModeEnabledKey, false);
        mainTabsPositionKey = getString(R.string.main_tabs_position_key);
        mainTabsPositionBottom = prefs.getBoolean(mainTabsPositionKey, true);

        getChildFragmentManager().registerFragmentLifecycleCallbacks(
                new FragmentManager.FragmentLifecycleCallbacks() {
                    @Override
                    public void onFragmentViewCreated(@NonNull final FragmentManager fm,
                                                      @NonNull final Fragment fragment,
                                                      @NonNull final View view,
                                                      @Nullable final Bundle savedState) {
                        makeSpaceForFloatingBar(fragment, view);
                    }
                }, true);
    }

    @Override
    public View onCreateView(@NonNull final LayoutInflater inflater,
                             @Nullable final ViewGroup container,
                             @Nullable final Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_main, container, false);
    }

    @Override
    protected void initViews(final View rootView, final Bundle savedInstanceState) {
        super.initViews(rootView, savedInstanceState);

        binding = FragmentMainBinding.bind(rootView);

        binding.mainTabLayout.addOnTabSelectedListener(this);
        binding.pager.addOnPageChangeListener(new ViewPager.SimpleOnPageChangeListener() {
            @Override
            public void onPageScrolled(final int position, final float offset, final int pixels) {
                if (binding != null && !ignorePageScroll) {
                    binding.floatingNavBar.onPageScrolled(position, offset);
                }
            }

            @Override
            public void onPageSelected(final int position) {
                if (binding != null && mainTabsPositionBottom) {
                    binding.floatingNavBar.onPageSelected(position);
                    updateTitleForTab(position);
                }
            }

            @Override
            public void onPageScrollStateChanged(final int state) {
                pagerScrollState = state;
                // the indicator moves on its own after a tap until the user swipes the pages
                if (state != ViewPager.SCROLL_STATE_SETTLING) {
                    ignorePageScroll = false;
                }
            }
        });
        binding.floatingNavBar.setListener(new FloatingNavBar.Listener() {
            @Override
            public void onItemSelected(final int position) {
                goToPage(position);
            }

            @Override
            public void onItemReselected(final int position) {
                scrollCurrentPageToTop();
            }
        });

        // While they move, the pages are drawn as images rather than item by item
        binding.pager.setPageTransformer(false, (page, position) -> { },
                View.LAYER_TYPE_HARDWARE);

        updateTabLayoutPosition();
        setupTabs();
    }

    @Override
    public void onResume() {
        super.onResume();

        final boolean newYoutubeRestrictedModeEnabled =
                prefs.getBoolean(youtubeRestrictedModeEnabledKey, false);
        if (youtubeRestrictedModeEnabled != newYoutubeRestrictedModeEnabled || hasTabsChanged) {
            youtubeRestrictedModeEnabled = newYoutubeRestrictedModeEnabled;
            setupTabs();
        }

        final boolean newMainTabsPosition = prefs.getBoolean(mainTabsPositionKey, true);
        if (mainTabsPositionBottom != newMainTabsPosition) {
            mainTabsPositionBottom = newMainTabsPosition;
            updateTabLayoutPosition();
            // also recreates the pages, whose bottom space depends on the position
            setupTabs();
        }
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        tabsManager.unsetSavedTabsListener();
        if (binding != null) {
            binding.pager.setAdapter(null);
            binding = null;
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        if (binding != null) {
            binding.pager.removeCallbacks(preparePages);
        }
        binding = null;
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Menu
    //////////////////////////////////////////////////////////////////////////*/

    @Override
    public void onCreateOptionsMenu(@NonNull final Menu menu,
                                    @NonNull final MenuInflater inflater) {
        super.onCreateOptionsMenu(menu, inflater);
        if (DEBUG) {
            Log.d(TAG, "onCreateOptionsMenu() called with: "
                    + "menu = [" + menu + "], inflater = [" + inflater + "]");
        }
        inflater.inflate(R.menu.menu_main_fragment, menu);

        final ActionBar supportActionBar = activity.getSupportActionBar();
        if (supportActionBar != null) {
            supportActionBar.setDisplayHomeAsUpEnabled(false);
        }
    }

    @Override
    public boolean onOptionsItemSelected(final MenuItem item) {
        if (item.getItemId() == R.id.action_search) {
            try {
                NavigationHelper.openSearchFragment(getFM(),
                        ServiceHelper.getSelectedServiceId(activity), "");
            } catch (final Exception e) {
                ErrorUtil.showUiErrorSnackbar(this, "Opening search fragment", e);
            }
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    /*//////////////////////////////////////////////////////////////////////////
    // Tabs
    //////////////////////////////////////////////////////////////////////////*/

    private void setupTabs() {
        tabsList.clear();
        tabsList.addAll(tabsManager.getTabs());

        if (pagerAdapter == null || !pagerAdapter.sameTabs(tabsList)) {
            pagerAdapter = new SelectedTabsPagerAdapter(requireContext(),
                    getChildFragmentManager(), tabsList);
        }

        binding.pager.setAdapter(null);
        binding.pager.setAdapter(pagerAdapter);

        updateTabsIconAndDescription();
        updateTitleForTab(binding.pager.getCurrentItem());

        hasTabsChanged = false;

        binding.pager.removeCallbacks(preparePages);
        binding.pager.postDelayed(preparePages, PREPARE_FIRST_PAGE_DELAY_MS);
    }

    /**
     * Creates the pages that are further away one after the other, and keeps them. Otherwise pages
     * would be created and destroyed while switching between tabs, which makes the animation lag.
     */
    private void prepareNextPage() {
        if (binding == null) {
            return;
        }
        final ViewPager pager = binding.pager;
        final int limit = pager.getOffscreenPageLimit();
        if (limit >= Math.min(tabsList.size() - 1, MAX_KEPT_PAGES)) {
            return;
        }
        if (pagerScrollState == ViewPager.SCROLL_STATE_IDLE) {
            pager.setOffscreenPageLimit(limit + 1);
        }
        pager.postDelayed(preparePages, PREPARE_NEXT_PAGE_DELAY_MS);
    }

    private void updateTabsIconAndDescription() {
        if (mainTabsPositionBottom) {
            binding.floatingNavBar.setItems(tabsList.stream()
                    .map(tab -> new FloatingNavBar.Item(tab.getTabIconRes(requireContext()),
                            tab.getTabName(requireContext())))
                    .collect(Collectors.toList()), binding.pager.getCurrentItem());
            return;
        }

        for (int i = 0; i < tabsList.size(); i++) {
            final TabLayout.Tab tabToSet = binding.mainTabLayout.getTabAt(i);
            if (tabToSet != null) {
                final Tab tab = tabsList.get(i);
                tabToSet.setIcon(tab.getTabIconRes(requireContext()));
                tabToSet.setText(tab.getTabName(requireContext()));
                tabToSet.setContentDescription(tab.getTabName(requireContext()));
            }
        }
    }

    private void updateTitleForTab(final int tabPosition) {
        setTitle(tabsList.get(tabPosition).getTabName(requireContext()));
    }

    public void commitPlaylistTabs() {
        pagerAdapter.getLocalPlaylistFragments()
                .stream()
                .forEach(LocalPlaylistFragment::saveImmediate);
    }

    private void updateTabLayoutPosition() {
        final ScrollableTabLayout tabLayout = binding.mainTabLayout;
        if (mainTabsPositionBottom) {
            // the floating bar is used instead
            tabLayout.setupWithViewPager(null);
            tabLayout.setVisibility(View.GONE);
            return;
        }
        binding.floatingNavBar.setVisibility(View.GONE);
        tabLayout.setupWithViewPager(binding.pager);

        @ColorInt final int selectedColor =
                ThemeHelper.resolveColorFromAttr(requireContext(), android.R.attr.colorAccent);
        @ColorInt final int normalColor = ThemeHelper.resolveColorFromAttr(
                requireContext(), android.R.attr.textColorSecondary);
        tabLayout.setTabTextColors(normalColor, selectedColor);
        tabLayout.setTabIconTint(tabLayout.getTabTextColors());
        tabLayout.setTabRippleColor(ColorStateList.valueOf(selectedColor).withAlpha(32));
        tabLayout.setSelectedTabIndicatorColor(ColorUtils.setAlphaComponent(selectedColor, 36));
    }

    private void goToPage(final int position) {
        final ViewPager pager = binding.pager;
        if (Math.abs(position - pager.getCurrentItem()) == 1) {
            ignorePageScroll = true;
            pager.setCurrentItem(position, true);
            return;
        }
        // don't rush through all pages in between, let the new one fade in instead
        pager.setCurrentItem(position, false);
        pager.setAlpha(0);
        pager.setScaleX(0.98f);
        pager.setScaleY(0.98f);
        pager.animate().alpha(1).scaleX(1).scaleY(1).setDuration(240).withLayer()
                .setInterpolator(new FastOutSlowInInterpolator()).start();
    }

    private void scrollCurrentPageToTop() {
        getChildFragmentManager().getFragments().stream()
                .filter(fragment -> fragment.isResumed() && fragment.getView() != null)
                .map(fragment -> fragment.requireView().<RecyclerView>findViewById(R.id.items_list))
                .filter(Objects::nonNull)
                .findFirst()
                .ifPresent(list -> {
                    if (list.computeVerticalScrollOffset() > 3 * list.getHeight()) {
                        // a long animation through hundreds of items would be tiring
                        list.scrollToPosition(MAX_ITEMS_TO_SCROLL);
                    }
                    list.smoothScrollToPosition(0);
                });
    }

    private void makeSpaceForFloatingBar(final Fragment fragment, final View view) {
        if (binding == null || !mainTabsPositionBottom || tabsManager.getTabs().size() < 2) {
            return;
        }
        for (Fragment f = fragment; f != null && f != this; f = f.getParentFragment()) {
            if (f instanceof DialogFragment) {
                return;
            }
        }

        final int inset = getResources().getDimensionPixelSize(R.dimen.floating_nav_inset);
        final RecyclerView list = view.findViewById(R.id.items_list);
        if (list != null) {
            binding.floatingNavBar.followContent(list);
        }
        final View newItemsButton = view.findViewById(R.id.new_items_loaded_button);
        if (newItemsButton != null) {
            final var params = (ViewGroup.MarginLayoutParams) newItemsButton.getLayoutParams();
            params.bottomMargin += inset;
            newItemsButton.setLayoutParams(params);
        }
    }

    @Override
    public void onTabSelected(final TabLayout.Tab selectedTab) {
        if (DEBUG) {
            Log.d(TAG, "onTabSelected() called with: selectedTab = [" + selectedTab + "]");
        }
        updateTitleForTab(selectedTab.getPosition());
    }

    @Override
    public void onTabUnselected(final TabLayout.Tab tab) { }

    @Override
    public void onTabReselected(final TabLayout.Tab tab) {
        if (DEBUG) {
            Log.d(TAG, "onTabReselected() called with: tab = [" + tab + "]");
        }
        updateTitleForTab(tab.getPosition());
    }

    public static final class SelectedTabsPagerAdapter
            extends FragmentStatePagerAdapterMenuWorkaround {
        private final Context context;
        private final List<Tab> internalTabsList;
        /**
         * Keep reference to LocalPlaylistFragments, because their data can be modified by the user
         * during runtime and changes are not committed immediately. However, in some cases,
         * the changes need to be committed immediately by calling
         * {@link LocalPlaylistFragment#saveImmediate()}.
         * The fragments are removed when {@link LocalPlaylistFragment#onDestroy()} is called.
         */
        private final List<LocalPlaylistFragment> localPlaylistFragments = new ArrayList<>();

        private SelectedTabsPagerAdapter(final Context context,
                                         final FragmentManager fragmentManager,
                                         final List<Tab> tabsList) {
            super(fragmentManager, BEHAVIOR_RESUME_ONLY_CURRENT_FRAGMENT);
            this.context = context;
            this.internalTabsList = new ArrayList<>(tabsList);
        }

        @NonNull
        @Override
        public Fragment getItem(final int position) {
            final Tab tab = internalTabsList.get(position);

            final Fragment fragment;
            try {
                fragment = tab.getFragment(context);
            } catch (final Throwable t) {
                return new BlankFragment(new ErrorInfo(t, UserAction.GETTING_MAIN_SCREEN_TAB,
                        "Tab " + tab.getClass().getSimpleName() + ":" + tab.getTabName(context)));
            }

            if (fragment instanceof BaseFragment) {
                ((BaseFragment) fragment).useAsFrontPage(true);
            }

            if (fragment instanceof LocalPlaylistFragment) {
                localPlaylistFragments.add((LocalPlaylistFragment) fragment);
            }

            return fragment;
        }

        public List<LocalPlaylistFragment> getLocalPlaylistFragments() {
            return localPlaylistFragments;
        }

        @Override
        public int getItemPosition(@NonNull final Object object) {
            // Causes adapter to reload all Fragments when
            // notifyDataSetChanged is called
            return POSITION_NONE;
        }

        @Override
        public int getCount() {
            return internalTabsList.size();
        }

        public boolean sameTabs(final List<Tab> tabsToCompare) {
            return internalTabsList.equals(tabsToCompare);
        }
    }
}
