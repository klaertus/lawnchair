package app.lawnchair.allapps.paged;

import android.graphics.Rect;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.RelativeLayout;

import androidx.annotation.Nullable;

import com.android.launcher3.Launcher;
import com.android.launcher3.R;
import com.android.launcher3.allapps.ActivityAllAppsContainerView;
import com.android.launcher3.allapps.AllAppsRecyclerView;
import com.android.launcher3.allapps.AlphabeticalAppsList;
import com.android.launcher3.allapps.FloatingHeaderRow;
import com.android.launcher3.allapps.FloatingHeaderView;
import com.android.launcher3.views.ActivityContext;

import app.lawnchair.allapps.LawnchairAlphabeticalAppsList;
import app.lawnchair.preferences.PreferenceManager;
import app.lawnchair.preferences2.PreferenceCacheExtensionsKt;
import app.lawnchair.preferences2.PreferenceManager2;

/**
 * Lawnchair: shows {@link DrawerPagedView} in place of the personal apps list when the paged
 * drawer is enabled and the user isn't searching. The list stays underneath (invisible) so
 * every other drawer behavior keeps working.
 */
public class PagedDrawerController {

    private final ActivityAllAppsContainerView<?> mContainer;
    private final boolean mEnabled;
    private final Runnable mItemsListener = this::rebind;

    @Nullable private View mRoot;
    @Nullable private View mHomeZone;
    private int mHeaderPadding;
    @Nullable private DrawerPagedView mPagedView;
    @Nullable private LawnchairAlphabeticalAppsList<?> mAppsList;

    public PagedDrawerController(ActivityAllAppsContainerView<?> container) {
        mContainer = container;
        PreferenceManager2 prefs2 = PreferenceManager2.getInstance(container.getContext());
        // Only the launcher's own drawer (not the taskbar all apps)
        mEnabled = ActivityContext.lookupContext(container.getContext()) instanceof Launcher
                && PreferenceCacheExtensionsKt.firstCached(prefs2.getPagedDrawer())
                && PreferenceManager.getInstance(container.getContext()).getDrawerList().get();
    }

    public boolean isEnabled() {
        return mEnabled;
    }

    @Nullable
    public DrawerPagedView getPagedView() {
        return mPagedView;
    }

    /** Called after the drawer (re)created its apps list container. */
    public void onAppsContainerReplaced() {
        if (!mEnabled) return;
        View appsContainer = mContainer.getAppsRecyclerViewContainer();
        if (appsContainer == null) return;

        if (mRoot == null) {
            mRoot = LayoutInflater.from(mContainer.getContext())
                    .inflate(R.layout.drawer_paged_view, mContainer, false);
            mPagedView = mRoot.findViewById(R.id.drawer_paged_view);
            mPagedView.initParentViews(mRoot);
            mHomeZone = LayoutInflater.from(mContainer.getContext())
                    .inflate(R.layout.drawer_home_drop_zone, mContainer, false);
            mPagedView.setHomeZone(mHomeZone);
            mRoot.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> layoutHomeZone());
        }
        if (mHomeZone.getParent() instanceof ViewGroup zoneParent) {
            zoneParent.removeView(mHomeZone);
        }
        if (mRoot.getParent() instanceof ViewGroup parent) {
            parent.removeView(mRoot);
        }
        // Same position/size rules as the apps list container
        ViewGroup.LayoutParams source = appsContainer.getLayoutParams();
        ViewGroup.LayoutParams lp = source instanceof RelativeLayout.LayoutParams rlp
                ? new RelativeLayout.LayoutParams(rlp)
                : new ViewGroup.LayoutParams(source);
        mContainer.addView(mRoot, mContainer.indexOfChild(appsContainer) + 1, lp);
        // Home zone on top of everything in the drawer, placed just above the pages
        mContainer.addView(mHomeZone, mHomeZone.getLayoutParams() instanceof RelativeLayout.LayoutParams
                ? mHomeZone.getLayoutParams()
                : new RelativeLayout.LayoutParams(mHomeZone.getLayoutParams()));

        AlphabeticalAppsList<?> list = mContainer.getPersonalAppList();
        if (mAppsList != null) mAppsList.removeAdapterItemsListener(mItemsListener);
        mAppsList = list instanceof LawnchairAlphabeticalAppsList<?> l ? l : null;
        if (mAppsList != null) mAppsList.addAdapterItemsListener(mItemsListener);

        rebind();
        updateVisibility();
    }

    /**
     * Places the Home zone right above the pages (over the search bar / header). When there
     * isn't enough room above (search bar hidden), the pages get a top padding instead.
     */
    private void layoutHomeZone() {
        if (mRoot == null || mHomeZone == null || mPagedView == null) return;
        int zoneHeight = mHomeZone.getLayoutParams().height;
        int statusBar = Launcher.getLauncher(mContainer.getContext())
                .getDeviceProfile().getInsets().top;
        // Icons start right below what the header really shows (search bar, suggestions...)
        int iconsTop = mRoot.getTop() + headerContentBottom();
        int zoneTop = Math.max(statusBar, iconsTop - zoneHeight);
        mHomeZone.setTranslationY(zoneTop);
        mHomeZone.setTranslationZ(1000f);
        int neededPadding = mHeaderPadding + Math.max(0, zoneTop + zoneHeight - iconsTop);
        if (mPagedView.getPaddingTop() != neededPadding) {
            mPagedView.setPadding(mPagedView.getPaddingLeft(), neededPadding,
                    mPagedView.getPaddingRight(), mPagedView.getPaddingBottom());
        }
    }

    /**
     * Height, from the top of the pages, of the visible header content. The list reserves room
     * for rows that may be empty (e.g. suggestions); the pages use only what is shown.
     */
    private int headerContentBottom() {
        int bottom = -1;
        Rect r = new Rect();
        View search = mContainer.getSearchView();
        if (search != null && search.isShown() && search.getHeight() > 0) {
            r.set(0, 0, search.getWidth(), search.getHeight());
            mContainer.offsetDescendantRectToMyCoords(search, r);
            // Only a search bar at the top of the drawer pushes the pages down
            if (r.top < mContainer.getHeight() / 2) bottom = Math.max(bottom, r.bottom);
        }
        FloatingHeaderView header = mContainer.getFloatingHeaderView();
        if (header != null && header.isShown()) {
            for (int i = 0; i < header.getChildCount(); i++) {
                View child = header.getChildAt(i);
                if (child.getVisibility() != View.VISIBLE || child.getHeight() == 0) continue;
                if (child instanceof FloatingHeaderRow row
                        && !(row.hasVisibleContent() && row.shouldDraw())) {
                    continue;
                }
                r.set(0, 0, child.getWidth(), child.getHeight());
                mContainer.offsetDescendantRectToMyCoords(child, r);
                bottom = Math.max(bottom, r.bottom);
            }
        }
        if (bottom < 0) return mHeaderPadding;
        int gap = mContainer.getResources().getDimensionPixelSize(
                R.dimen.all_apps_search_bar_bottom_padding);
        return Math.max(0, bottom + gap - mRoot.getTop());
    }

    /** Re-reads the personal list items into the pages. */
    public void rebind() {
        if (mPagedView == null || mAppsList == null) return;
        mPagedView.bind(mAppsList.getAdapterItems());
    }

    /** Shows the pages when not searching and the personal tab is active. */
    public void updateVisibility() {
        if (!mEnabled || mRoot == null) return;
        boolean personal = !mContainer.isUsingTabs()
                || mContainer.getCurrentPage() == ActivityAllAppsContainerView.AdapterHolder.MAIN;
        boolean show = !mContainer.isSearching() && personal;
        mRoot.setVisibility(show ? View.VISIBLE : View.GONE);

        View appsContainer = mContainer.getAppsRecyclerViewContainer();
        if (appsContainer != null && !mContainer.isSearching()) {
            // Hide the list under the pages (keep it laid out for scroll/close logic)
            appsContainer.setVisibility(show ? View.INVISIBLE : View.VISIBLE);
        }

        AllAppsRecyclerView rv = mContainer.getActiveRecyclerView();
        if (show && mPagedView != null && rv != null) {
            mHeaderPadding = rv.getPaddingTop();
            mPagedView.setPadding(rv.getPaddingLeft(), mPagedView.getPaddingTop(),
                    rv.getPaddingRight(), 0);
            mRoot.setPadding(0, 0, 0, rv.getPaddingBottom());
            layoutHomeZone();
        }
        // The A-Z fast scroller makes no sense over the pages
        View scroller = mContainer.findViewById(R.id.fast_scroller);
        if (show && scroller != null) {
            scroller.setVisibility(View.INVISIBLE);
        }
    }

    /** Called when the search transition starts, to avoid showing the A-Z list in between. */
    public void onSearchTransitionStart(boolean goingToSearch) {
        if (!mEnabled || mRoot == null) return;
        boolean personal = !mContainer.isUsingTabs()
                || mContainer.getCurrentPage() == ActivityAllAppsContainerView.AdapterHolder.MAIN;
        if (goingToSearch) {
            mRoot.setVisibility(View.GONE);
        } else if (personal) {
            mRoot.setVisibility(View.VISIBLE);
            View appsContainer = mContainer.getAppsRecyclerViewContainer();
            if (appsContainer != null) appsContainer.setVisibility(View.INVISIBLE);
        }
    }
}
