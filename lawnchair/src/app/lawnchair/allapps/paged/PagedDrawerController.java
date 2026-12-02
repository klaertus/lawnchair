package app.lawnchair.allapps.paged;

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

        AlphabeticalAppsList<?> list = mContainer.getPersonalAppList();
        if (mAppsList != null) mAppsList.removeAdapterItemsListener(mItemsListener);
        mAppsList = list instanceof LawnchairAlphabeticalAppsList<?> l ? l : null;
        if (mAppsList != null) mAppsList.addAdapterItemsListener(mItemsListener);

        rebind();
        updateVisibility();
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
            mPagedView.setPadding(rv.getPaddingLeft(), 0, rv.getPaddingRight(), 0);
            mRoot.setPadding(0, 0, 0, rv.getPaddingBottom());
        }
    }
}
