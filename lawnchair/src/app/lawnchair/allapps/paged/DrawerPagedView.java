package app.lawnchair.allapps.paged;

import static com.android.launcher3.allapps.BaseAllAppsAdapter.VIEW_TYPE_FOLDER;
import static com.android.launcher3.allapps.BaseAllAppsAdapter.VIEW_TYPE_ICON;
import static com.android.launcher3.allapps.BaseAllAppsAdapter.VIEW_TYPE_PRIVATE_SPACE_HEADER;

import android.content.Context;
import android.graphics.Point;
import android.graphics.Rect;
import android.os.Looper;
import android.util.AttributeSet;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.Nullable;

import com.android.launcher3.Alarm;
import com.android.launcher3.BubbleTextView;
import com.android.launcher3.CellLayout;
import com.android.launcher3.DeviceProfile;
import com.android.launcher3.DragSource;
import com.android.launcher3.DropTarget;
import com.android.launcher3.Launcher;
import com.android.launcher3.LauncherState;
import com.android.launcher3.PagedView;
import com.android.launcher3.R;
import com.android.launcher3.Utilities;
import com.android.launcher3.allapps.BaseAllAppsAdapter.AdapterItem;
import com.android.launcher3.celllayout.CellLayoutLayoutParams;
import com.android.launcher3.dragndrop.DragController;
import com.android.launcher3.dragndrop.DragOptions;
import com.android.launcher3.folder.FolderIcon;
import com.android.launcher3.model.data.AppInfo;
import com.android.launcher3.model.data.FolderInfo;
import com.android.launcher3.model.data.ItemInfo;
import com.android.launcher3.model.data.PrivateSpaceInstallAppButtonInfo;
import com.android.launcher3.pageindicators.PageIndicatorDots;
import com.android.launcher3.views.ActivityContext;

import app.lawnchair.data.drawer.DrawerOrderRepository;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Lawnchair: One UI style app drawer. Horizontal pages of a grid, items in the user's custom
 * order (no gaps). Items come from the personal {@code AlphabeticalAppsList} adapter items.
 */
public class DrawerPagedView extends PagedView<PageIndicatorDots>
        implements DragSource, DropTarget, DragController.DragListener {

    private static final int REORDER_DELAY = 250;
    private static final int SCROLL_HINT_DELAY = 500;
    private static final float EDGE_FACTOR = 0.25f;

    /** One reorderable (or trailing, non-reorderable) drawer item. */
    static final class Entry {
        final String key;
        final String label;
        final boolean reorderable;
        final View view;

        Entry(String key, String label, boolean reorderable, View view) {
            this.key = key;
            this.label = label;
            this.reorderable = reorderable;
            this.view = view;
        }
    }

    private final ActivityContext mActivityContext;
    private final DrawerOrderRepository mRepository;
    private final LayoutInflater mInflater;

    /** Views reused across rebinds, by key. */
    private final Map<String, View> mViewCache = new HashMap<>();
    /** Current layout: reorderable entries in order, then trailing ones (private space). */
    final List<Entry> mEntries = new ArrayList<>();

    private List<AdapterItem> mLastItems = new ArrayList<>();
    private int mCountX = 1;
    private int mCountY = 1;

    public DrawerPagedView(Context context) {
        this(context, null);
    }

    public DrawerPagedView(Context context, AttributeSet attrs) {
        super(context, attrs);
        mActivityContext = ActivityContext.lookupContext(context);
        mRepository = DrawerOrderRepository.getInstance(context);
        mInflater = LayoutInflater.from(context);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
    }

    /** Rebinds from the personal apps list adapter items. */
    public void bind(List<AdapterItem> items) {
        mLastItems = new ArrayList<>(items);
        if (mDragKey != null) {
            // Applied when the drag ends
            mRebindPending = true;
            return;
        }
        rebuild();
    }

    private boolean mRebindPending;

    /** Rebuilds the layout from the last items and the stored order. */
    public void rebuild() {
        List<Entry> reorderable = new ArrayList<>();
        List<Entry> trailing = new ArrayList<>();
        Map<String, Entry> byKey = new HashMap<>();
        boolean inPrivateSpace = false;

        for (AdapterItem item : mLastItems) {
            if (item.viewType == VIEW_TYPE_PRIVATE_SPACE_HEADER) {
                inPrivateSpace = true;
                continue;
            }
            Entry entry = null;
            if (item.viewType == VIEW_TYPE_ICON && item.itemInfo != null
                    && item.itemInfo.componentName != null
                    && !(item.itemInfo instanceof PrivateSpaceInstallAppButtonInfo)) {
                AppInfo app = item.itemInfo;
                String key = DrawerOrder.APP_PREFIX + app.toComponentKey().toString();
                entry = new Entry(key, String.valueOf(app.title), !inPrivateSpace,
                        getOrCreateAppView(key, app));
            } else if (item.viewType == VIEW_TYPE_FOLDER && item.folderInfo != null) {
                FolderInfo folder = item.folderInfo;
                String key = DrawerOrder.FOLDER_PREFIX + folder.id;
                entry = new Entry(key, String.valueOf(folder.title), !inPrivateSpace,
                        getOrCreateFolderView(key, folder));
            }
            if (entry == null || byKey.containsKey(entry.key)) continue;
            byKey.put(entry.key, entry);
            (entry.reorderable ? reorderable : trailing).add(entry);
        }

        List<String> visibleKeys = new ArrayList<>();
        for (Entry e : reorderable) visibleKeys.add(e.key);
        // Fallback for items without a stored position: folders first, then labels A→Z
        Comparator<String> fallback = Comparator
                .comparing((String k) -> !k.startsWith(DrawerOrder.FOLDER_PREFIX))
                .thenComparing(k -> byKey.get(k).label, String.CASE_INSENSITIVE_ORDER);
        List<String> ordered = DrawerOrder.resolve(visibleKeys, mRepository.storedOrder(),
                fallback);

        mEntries.clear();
        for (String key : ordered) mEntries.add(byKey.get(key));
        mEntries.addAll(trailing);

        // Drop cached views that are gone
        mViewCache.keySet().retainAll(byKey.keySet());
        arrangeChildren();
    }

    /** Keys of the reorderable entries, in layout order. */
    List<String> getReorderableKeys() {
        List<String> keys = new ArrayList<>();
        for (Entry e : mEntries) {
            if (e.reorderable) keys.add(e.key);
        }
        return keys;
    }

    int getItemsPerPage() {
        return Math.max(1, mCountX * mCountY);
    }

    private View getOrCreateAppView(String key, AppInfo app) {
        View cached = mViewCache.get(key);
        if (cached instanceof BubbleTextView btv && btv.getTag() == app) {
            // AppInfo is updated in place (label, icon): refresh the view
            btv.applyFromApplicationInfo(app);
            return cached;
        }
        int layout = mActivityContext.getDeviceProfile().inv.enableTwoLinesInAllApps
                ? R.layout.all_apps_icon_twoline : R.layout.all_apps_icon;
        BubbleTextView icon = (BubbleTextView) mInflater.inflate(layout, this, false);
        icon.setLongPressTimeoutFactor(1f);
        icon.setOnClickListener(mActivityContext.getItemOnClickListener());
        icon.setOnLongClickListener(mActivityContext.getAllAppsItemLongClickListener());
        icon.applyFromApplicationInfo(app);
        mViewCache.put(key, icon);
        return icon;
    }

    private View getOrCreateFolderView(String key, FolderInfo folder) {
        View cached = mViewCache.get(key);
        if (cached instanceof FolderIcon fi && fi.getFolder() != null
                && fi.getFolder().getInfo() == folder) {
            return cached;
        }
        FolderIcon icon = FolderIcon.inflateFolderAndIcon(R.layout.all_apps_folder_icon,
                Launcher.getLauncher(getContext()), this, folder);
        icon.setOnLongClickListener(mActivityContext.getAllAppsItemLongClickListener());
        mViewCache.put(key, icon);
        return icon;
    }

    private final Runnable mOrderListener = this::onOrderChanged;

    private void onOrderChanged() {
        // Don't rebuild under the user's finger: the drop rebuilds anyway
        if (mDragKey == null) rebuild();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        mRepository.addListener(mOrderListener);
        Launcher launcher = Launcher.getLauncher(getContext());
        launcher.getDragController().addDropTarget(this);
        launcher.getDragController().addDragListener(this);
    }

    @Override
    protected void onDetachedFromWindow() {
        mRepository.removeListener(mOrderListener);
        Launcher launcher = Launcher.getLauncher(getContext());
        launcher.getDragController().removeDropTarget(this);
        launcher.getDragController().removeDragListener(this);
        super.onDetachedFromWindow();
    }

    // ---------------------------------------------------------------------------------------
    // Drag and drop: reorder inside the drawer, top "Home" zone continues on the home screen
    // ---------------------------------------------------------------------------------------

    @Nullable private String mDragKey;
    private List<String> mLayoutAtDragStart = new ArrayList<>();
    private int mEmptyIndex = -1;
    private int mTargetIndex = -1;
    private int mPrevTargetIndex = -1;
    private int mScrollDir = 0;
    private boolean mHandedToHome;
    @Nullable private View mHomeZone;

    private final Alarm mReorderAlarm = new Alarm(Looper.getMainLooper());
    private final Alarm mScrollAlarm = new Alarm(Looper.getMainLooper());

    /** The Home strip shown at the top of the drawer while dragging. */
    public void setHomeZone(@Nullable View homeZone) {
        mHomeZone = homeZone;
    }

    /** Whether the view is a reorderable item of these pages (used to pick the drag source). */
    public boolean containsItemView(View v) {
        for (Entry e : mEntries) {
            if (e.view == v) return e.reorderable;
        }
        return false;
    }

    private int indexOfKey(@Nullable String key) {
        for (int i = 0; i < mEntries.size(); i++) {
            if (mEntries.get(i).key.equals(key)) return i;
        }
        return -1;
    }

    private int reorderableCount() {
        int n = 0;
        for (Entry e : mEntries) {
            if (e.reorderable) n++;
        }
        return n;
    }

    @Override
    public void onDragStart(DragObject dragObject, DragOptions options) {
        if (dragObject.dragSource != this) return;
        mDragKey = null;
        for (Entry e : mEntries) {
            if (e.reorderable && e.view.getTag() == dragObject.dragInfo) {
                mDragKey = e.key;
                break;
            }
        }
        mLayoutAtDragStart = getReorderableKeys();
        mEmptyIndex = indexOfKey(mDragKey);
        mPrevTargetIndex = -1;
        mHandedToHome = false;
        if (mHomeZone != null) mHomeZone.setVisibility(VISIBLE);
    }

    @Override
    public void onDragEnd() {
        mReorderAlarm.cancelAlarm();
        mScrollAlarm.cancelAlarm();
        if (mHomeZone != null) mHomeZone.setVisibility(GONE);
        boolean wasDragging = mDragKey != null;
        mDragKey = null;
        if (wasDragging && mRebindPending) {
            mRebindPending = false;
            post(this::rebuild);
        }
    }

    @Override
    public boolean isDropEnabled() {
        return mDragKey != null && !mHandedToHome && isShown()
                && Launcher.getLauncher(getContext()).isInState(LauncherState.ALL_APPS);
    }

    @Override
    public void getHitRectRelativeToDragLayer(Rect outRect) {
        // The whole drawer: dragging above the pages (header, search) means going home
        Launcher launcher = Launcher.getLauncher(getContext());
        launcher.getDragLayer().getDescendantRectRelativeToSelf(launcher.getAppsView(), outRect);
    }

    @Override
    public boolean acceptDrop(DragObject d) {
        return d.dragSource == this && mDragKey != null && !mHandedToHome;
    }

    @Override
    public void prepareAccessibilityDrop() { }

    @Override
    public void onDragEnter(DragObject d) {
        mPrevTargetIndex = -1;
    }

    @Override
    public void onDragOver(DragObject d) {
        if (mDragKey == null) return;
        float[] center = d.getVisualCenter(null);
        float x = center[0];
        float y = center[1];

        // Home zone (placed above the pages), or anything above it
        if (y < homeZoneBottom()) {
            if (!mDragKey.startsWith(DrawerOrder.FOLDER_PREFIX)) {
                handOverToHome();
            }
            return;
        }

        int count = reorderableCount();
        mTargetIndex = Math.min(rankForPoint(x, y), count - 1);
        if (mTargetIndex != mPrevTargetIndex) {
            mPrevTargetIndex = mTargetIndex;
            mReorderAlarm.cancelAlarm();
            mReorderAlarm.setOnAlarmListener(alarm -> moveEmptyTo(mTargetIndex));
            mReorderAlarm.setAlarm(REORDER_DELAY);
        }

        // Edge of the page: turn the page after a short hover
        int edge = (int) (getWidth() * EDGE_FACTOR / Math.max(1, mCountX));
        float viewX = x - getScrollX();
        int dir = viewX < edge ? -1 : (viewX > getWidth() - edge ? 1 : 0);
        if (mIsRtl) dir = -dir;
        int next = getNextPage() + dir;
        if (dir != 0 && next >= 0 && next < getPageCount()) {
            if (mScrollDir != dir || !mScrollAlarm.alarmPending()) {
                mScrollDir = dir;
                mScrollAlarm.cancelAlarm();
                mScrollAlarm.setOnAlarmListener(alarm -> {
                    snapToPage(getNextPage() + mScrollDir);
                    mPrevTargetIndex = -1;
                });
                mScrollAlarm.setAlarm(SCROLL_HINT_DELAY);
            }
        } else {
            mScrollDir = 0;
            mScrollAlarm.cancelAlarm();
        }
    }

    /** Bottom of the Home zone, in this view's coordinates. */
    private int homeZoneBottom() {
        if (mHomeZone == null || mHomeZone.getVisibility() != VISIBLE) return 0;
        Launcher launcher = Launcher.getLauncher(getContext());
        Rect zone = new Rect();
        Rect self = new Rect();
        launcher.getDragLayer().getDescendantRectRelativeToSelf(mHomeZone, zone);
        launcher.getDragLayer().getDescendantRectRelativeToSelf(this, self);
        return zone.bottom - self.top;
    }

    private void moveEmptyTo(int target) {
        if (mEmptyIndex < 0 || target < 0 || target == mEmptyIndex
                || target >= reorderableCount()) {
            return;
        }
        Entry moved = mEntries.remove(mEmptyIndex);
        mEntries.add(target, moved);
        mEmptyIndex = target;
        arrangeChildren();
    }

    private void handOverToHome() {
        mHandedToHome = true;
        mReorderAlarm.cancelAlarm();
        mScrollAlarm.cancelAlarm();
        if (mHomeZone != null) mHomeZone.setVisibility(GONE);
        // Restore the drawer layout; the drag continues on the home screen
        rebuild();
        Launcher.getLauncher(getContext()).getStateManager()
                .goToState(LauncherState.SPRING_LOADED);
    }

    @Override
    public void onDragExit(DragObject d) {
        mReorderAlarm.cancelAlarm();
        mScrollAlarm.cancelAlarm();
    }

    @Override
    public void onDrop(DragObject d, DragOptions options) {
        if (mDragKey == null) return;
        // Apply a pending reorder immediately
        if (mReorderAlarm.alarmPending()) {
            mReorderAlarm.cancelAlarm();
            moveEmptyTo(mTargetIndex);
        }
        int finalIndex = indexOfKey(mDragKey);
        mRepository.save(DrawerOrder.withMove(mLayoutAtDragStart, mRepository.storedOrder(),
                mDragKey, finalIndex));

        View view = finalIndex >= 0 ? mEntries.get(finalIndex).view : null;
        if (view != null && view.getParent() != null && d.dragView != null) {
            d.deferDragViewCleanupPostAnimation = true;
            Launcher.getLauncher(getContext()).getDragLayer()
                    .animateViewIntoPosition(d.dragView, view, null);
        } else {
            d.deferDragViewCleanupPostAnimation = false;
        }
    }

    @Override
    public void onDropCompleted(View target, DragObject d, boolean success) {
        if (target != this || !success) {
            // Dropped elsewhere (home) or cancelled: show the drawer as stored
            post(this::rebuild);
        }
    }

    @Override
    public void setPadding(int left, int top, int right, int bottom) {
        boolean changed = left != getPaddingLeft() || top != getPaddingTop()
                || right != getPaddingRight() || bottom != getPaddingBottom();
        super.setPadding(left, top, right, bottom);
        if (changed) post(this::arrangeChildren);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w != oldw || h != oldh) {
            post(this::arrangeChildren);
        }
    }

    /** Places every entry in its cell, creating/removing pages as needed. */
    void arrangeChildren() {
        int width = getMeasuredWidth() - getPaddingLeft() - getPaddingRight();
        int height = getMeasuredHeight() - getPaddingTop() - getPaddingBottom();
        if (width <= 0 || height <= 0) return;

        DeviceProfile dp = mActivityContext.getDeviceProfile();
        if (mLastDeviceProfile != null && mLastDeviceProfile != dp) {
            // Icon sizes changed (grid change, fold/unfold): recreate the views
            mLastDeviceProfile = dp;
            mViewCache.clear();
            rebuild();
            return;
        }
        mLastDeviceProfile = dp;
        Point border = dp.folderCellLayoutBorderSpacePx;
        int cellHeight = dp.getAllAppsProfile().getCellHeightPx();
        mCountX = Math.max(1, dp.numShownAllAppsColumns);
        mCountY = Math.max(1, (height + border.y) / (cellHeight + border.y));
        int cellWidth = Math.max(1, (width - (mCountX - 1) * border.x) / mCountX);

        int perPage = getItemsPerPage();
        int pageCount = Math.max(1, (mEntries.size() + perPage - 1) / perPage);

        // Detach all item views from their old parents
        for (Entry e : mEntries) {
            if (e.view.getParent() instanceof ViewGroup parent) parent.removeView(e.view);
        }
        while (getChildCount() > pageCount) removeViewAt(getChildCount() - 1);
        while (getChildCount() < pageCount) addView(createPage(), -1,
                new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        for (int i = 0; i < getChildCount(); i++) {
            CellLayout page = getPageAt(i);
            page.removeAllViews();
            page.setCellDimensions(cellWidth, cellHeight);
            page.setGridSize(mCountX, mCountY);
        }

        for (int i = 0; i < mEntries.size(); i++) {
            View v = mEntries.get(i).view;
            int rank = i % perPage;
            CellLayoutLayoutParams lp = new CellLayoutLayoutParams(
                    rank % mCountX, rank / mCountX, 1, 1);
            ItemInfo info = (ItemInfo) v.getTag();
            int viewId = info != null ? info.getViewId() : View.NO_ID;
            getPageAt(i / perPage).addViewToCellLayout(v, -1, viewId, lp, true);
        }

        setEnableOverscroll(getPageCount() > 1);
        if (mPageIndicator != null) {
            mPageIndicator.setVisibility(getPageCount() > 1 ? VISIBLE : INVISIBLE);
        }
        if (getCurrentPage() >= getPageCount()) {
            setCurrentPage(getPageCount() - 1);
        }
    }

    private CellLayout createPage() {
        CellLayout page = (CellLayout) mInflater.inflate(R.layout.folder_page, this, false);
        page.getShortcutsAndWidgets().setMotionEventSplittingEnabled(false);
        page.setInvertIfRtl(true);
        // Notification dots / icon updates
        Launcher.getLauncher(getContext()).getAppsView().getAppsStore()
                .registerIconContainer(page.getShortcutsAndWidgets());
        return page;
    }

    @Override
    public void onViewRemoved(View child) {
        super.onViewRemoved(child);
        if (child instanceof CellLayout page) {
            Launcher.getLauncher(getContext()).getAppsView().getAppsStore()
                    .unregisterIconContainer(page.getShortcutsAndWidgets());
        }
    }

    @Nullable private DeviceProfile mLastDeviceProfile;

    public CellLayout getPageAt(int index) {
        return (CellLayout) getChildAt(index);
    }

    @Override
    protected int getChildGap(int fromIndex, int toIndex) {
        return getPaddingLeft() + getPaddingRight();
    }

    /** Rank (global index) of the cell nearest to the given point on the current page. */
    int rankForPoint(float x, float y) {
        int pageIndex = getNextPage();
        CellLayout page = getPageAt(pageIndex);
        if (page == null) return mEntries.size();
        int[] cell = new int[2];
        // x/y are in content coordinates (scrollX included), like the page positions
        page.findNearestAreaIgnoreOccupied((int) (x - page.getLeft()), (int) (y - page.getTop()),
                1, 1, cell);
        int cellRank = Utilities.boundToRange(cell[1] * mCountX + cell[0], 0,
                getItemsPerPage() - 1);
        return pageIndex * getItemsPerPage() + cellRank;
    }
}
