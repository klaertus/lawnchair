# Paged app drawer with custom order (One UI style) — design

## Intent and why
The user comes from Samsung One UI, where the app drawer works as a **second home
screen**: horizontal pages of a grid, apps arranged by hand, holding the base apps
and everything used less often. Lawnchair's drawer today is a vertical, always
alphabetical list with no way to reorder apps. The user wants the One UI behavior.

## Goals
- New drawer layout option **"Pages (custom order)"**, alongside the current
  vertical list (which stays the default).
- In paged mode, the personal apps tab shows **horizontal pages** of a grid
  (columns = existing `drawerColumns`; rows = as many as fit the available height),
  with a page indicator, swiped left/right.
- **Ordered, no gaps** (user's choice "A"): items fill cells in rank order. Dragging
  an item inserts it at the target position and the others shift, live, as in an
  open Lawnchair folder. Dragging to the edge of a page scrolls to the
  previous/next page (same hint-then-scroll behavior as folders).
- **Order persists** across restarts, app updates and launcher reloads.
- **New apps are appended at the end** (last page). Uninstalled apps disappear and
  the following items shift back (no holes).
- **Drawer folders** (existing Room-backed feature) take part in the grid like an
  app: each folder has a rank and can be placed anywhere.
- **Long-press** keeps today's popup (shortcuts, app info…). Dragging from it:
  - within the drawer → reorder;
  - into the top area of the drawer (search bar zone) or out of the drawer →
    the drawer closes and the item is dropped on the home screen, as today.
- **"Sort A→Z" action** (in the drawer settings screen, and in the drawer's
  overflow/long-press-on-empty-space menu if one exists) rewrites the order
  alphabetically, folders first.

## Non-goals
- Free placement with gaps (option "B", rejected by the user).
- Paged/custom order for the work profile and private space tabs: they keep the
  vertical list in v1.
- Changing search: typing in the search bar shows the existing search results list.
- Moving apps into/out of drawer folders by drag (folders keep their current editing
  UI); dropping an app onto a folder in paged mode just reorders (no merge) in v1.
- Category mode (`drawerList = false`) combined with paged mode: paged mode uses
  the list-mode data (DB folders + loose apps).

## Anti-goals
- With the option off, the drawer must behave exactly as today.
- An app must never be lost from the drawer because of the stored order (unknown,
  missing or stale entries must self-heal).
- No regression of drag-to-home from the drawer.

## Constraints (from the codebase)
- Drawer view: `ActivityAllAppsContainerView` with `AllAppsRecyclerView` +
  `AllAppsGridAdapter`; content built by `LawnchairAlphabeticalAppsList`
  (`addAppsWithSections`: DB folders first, then alphabetical apps; hidden apps
  filtered). Long-press in drawer: `ItemLongClickListener.onAllAppsItemLongClick`
  → `Workspace.beginDragShared(v, appsView, …)`; folders: `LawnchairLauncher`
  `getAllAppsItemLongClickListener` override.
- Folder paging/reorder engine: `FolderPagedView` (arrange by rank, page creation,
  `realTimeReorder`, page indicator) + drag logic in `Folder`
  (`onDragEnter/Over/Exit`, scroll hint alarms, `completeDragExit`).
  `FolderPagedView` depends on its `Folder` through ~11 calls
  (`getInfo`, `isInAppDrawer`, `getIconsInReadingOrder`, `mActivityContext`,
  `onIndicatorVisibilityChanged`, `updateArrowAlphas`, `updateTextViewFocus`,
  `isFixedSize`, `getFixedContentWidth`, `getFolderName`, `isLayoutRtl`).
- Persistence: Room `AppDatabase` (version 3) holds drawer folders
  (`FolderInfoEntity` with `rank`, `FolderItemEntity`). Adding a table needs a
  Room migration 3→4.
- Grid sizes: `DeviceProfile` all-apps profile (`allAppsCellWidthPx/HeightPx`,
  icon size, border space), `numShownAllAppsColumns`; row count derived from height
  (`getMaxAllAppsRowCount`).

## Approaches
1. **Reuse the folder paging engine (chosen).** Build a drawer pages view on the
   `FolderPagedView` model, decoupled from `Folder` behind a small host interface,
   plus a drawer-side drop target that reuses the folder reorder logic. Order is
   stored in Room. Pros: exact One UI gesture (reorder vs. drag to home) through the
   launcher's single DragController; paging and live reorder already proven.
   Cons: adaptation work around code tied to `Folder`.
2. Keep the RecyclerView, add a paged horizontal layout manager and
   `ItemTouchHelper` for reorder. Pros: reuses the drawer adapter as-is. Cons: two
   competing drag systems (ItemTouchHelper vs DragController) with a fragile handoff
   for drag-to-home; cross-page dragging less natural. Rejected.
3. Rewrite the drawer in Compose. Rejected: separate from launcher drag & drop.

## Decided design
- **Setting:** `drawerLayout` pref (List | Pages), Settings > App drawer. Default List.
  Pref change reloads the drawer.
- **Order storage:** new Room entity `DrawerOrderEntity(key: String PK, rank: Int)`,
  where `key` is either `app:<ComponentKey string>` or `folder:<folderId>`.
  DB migration 3→4 creates the table. Rank = global position (page × itemsPerPage +
  cell rank).
- **Order resolution** (on every drawer content update): take the list-mode items
  (DB folders + loose non-hidden apps of the main profile); items with a stored rank
  are sorted by rank; items without one are appended in alphabetical order (first
  time = whole drawer alphabetical, folders first); stored keys that match no
  visible item are skipped in the layout and kept (see call 5); visible items are
  laid out compactly in rank order, so there are never visual gaps.
- **View:** a `DrawerPagedView` (paged grid, page indicator, cell size from the
  all-apps profile) replaces the personal `AllAppsRecyclerView` content when paged
  mode is on and the search bar is empty. Icons are created with the drawer's
  existing icon/folder views so clicks, popups and folder opening keep working.
- **Drag:**
  - Long-press → popup as today; dragging out of the popup starts a
    DragController drag with the drawer pages as DragSource; the drawer stays open.
  - The drawer pages view is a DropTarget: live insert/shift reorder, edge-of-page
    scroll hint then page change, drop persists the new order.
  - Dragging into the top zone (search bar area) or outside the drawer bounds:
    the launcher transitions to the home state and the drop goes to the workspace,
    using today's drag-to-home path.

## Calls made after the builder check (author's calls, user may correct)
1. **Dragging drawer folders:** long-press on a drawer folder still opens its
   "Edit folder" popup; moving the finger past the touch slop starts a
   DragController drag (same as apps). Drawer folders can only be **reordered**;
   dropping one in the home zone is refused (it snaps back) in v1, since they have
   no workspace model.
2. **Private space:** in paged mode it keeps its existing section (header with
   lock/unlock + its apps) shown **after the last custom-order page**, on its own
   page(s), not reorderable.
3. **Drag-to-home trigger:** while a drag is in progress, a visible **"Home" drop
   zone** strip is shown at the top of the drawer (always, whether or not the
   search bar is visible). Dragging into it closes the drawer and continues the
   drag on the home screen. "Outside the drawer bounds" also triggers it when the
   drawer isn't full screen.
4. **Work profile tabs:** in paged mode, horizontal swipes change drawer pages;
   switching Personal/Work is done by tapping the tab header only.
5. **Missing/hidden apps keep their spot:** stored ranks are never pruned for
   apps that are hidden, disabled or temporarily unavailable; they are skipped in
   the layout and reappear at their position. A key is removed only when its
   package is uninstalled (or on "Sort A→Z").
6. **Suggested apps row:** stays above the pages when enabled (fewer rows fit);
   its icons only drag to home, not into the pages.

## Left to the builder
- How to share code between `Folder`/`FolderPagedView` and the drawer pages
  (host interface vs. extracted helper), as long as folder behavior is unchanged.
- Exact top-zone height and edge-scroll thresholds (reuse folder constants).
- Page indicator style (reuse folder page indicator).
- Whether the "Sort A→Z" action also appears inside the drawer UI, if no suitable
  menu exists there (settings entry is required).
