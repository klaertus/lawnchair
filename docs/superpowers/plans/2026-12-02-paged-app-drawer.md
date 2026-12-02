# Paged App Drawer (One UI style) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Optional drawer mode with horizontal grid pages, user-defined order (no gaps), drag to reorder, "Home" drop zone to send items to the home screen.

**Architecture:** A pure-Java order resolver decides item order from a Room table. A new `DrawerPagedView` (PagedView of CellLayouts, modeled on `FolderPagedView`, no changes to folder classes) sits next to the personal `AllAppsRecyclerView` and replaces it when the mode is on and the search box is empty. Items come from the personal `AlphabeticalAppsList` adapter items (so hidden apps, drawer folders and private space logic are reused). Drag uses the launcher `DragController`: `DrawerPagedView` is DragSource + DropTarget; a `DrawerHomeDropZone` view hands the drag over to the workspace.

**Tech Stack:** Java/Kotlin, Launcher3 PagedView/CellLayout/DragController, Room, Compose settings.

**Spec:** `docs/superpowers/specs/2026-12-02-paged-app-drawer-design.md`

## Global Constraints
- Pref `drawerLayout` default = List; with List the drawer is byte-for-byte unchanged (every new path behind `isPagedDrawer()`).
- Folder classes (`Folder`, `FolderPagedView`, `FolderGridOrganizer`) are not modified: copy what is needed into drawer classes.
- Order keys: `app:<ComponentKey.toString()>` and `folder:<folderId>`.
- Room DB version 3 → 4, migration creates `DrawerOrder(key TEXT PK NOT NULL, rank INTEGER NOT NULL)`.
- Only the main (personal) profile is paged; work tab and search keep the RecyclerView.
- Commits: no Claude trailers, author email `55154508+klaertus@users.noreply.github.com`.
- Verification: no local Android build. Pure logic → JVM harness (scratchpad, like the folder work). Android code → CI run on the fork (`gh workflow run ci.yml --ref feat/fixed-size-folders`) + adb install on the Pixel (uninstall `app.lawnchair.debug` first: CI debug keys differ).

## Review Focus
- App installed/uninstalled while the drawer is open in paged mode → pages update, no crash, no duplicate.
- Order containing keys for apps no longer visible (hidden, disabled) → skipped in layout, kept in DB, reappear at their rank.
- Drag across 3+ pages and drop on the last cell of the last page (new page creation / removal of empty trailing page).
- Rotation / fold change in paged mode → rows/columns recomputed, order preserved.
- Typing in search then clearing it → paged view comes back on the same page.

---

### Task 1: Order resolver (pure Java, JVM-tested)

**Files:**
- Create: `lawnchair/src/app/lawnchair/allapps/paged/DrawerOrder.java`
- Test (harness, scratchpad): `harness/DrawerOrderCheck.java`; also add `tests/multivalentTests/src/app/lawnchair/allapps/paged/DrawerOrderTest.kt` mirroring the same cases.

**Interfaces — Produces:**
- `static List<String> resolve(List<String> visibleKeys, Map<String,Integer> stored, Comparator<String> fallback)` — visible items with a stored rank sorted by rank, then items without rank sorted by `fallback`; never drops a visible key, never returns a non-visible key.
- `static Map<String,Integer> withMove(List<String> layout, Map<String,Integer> stored, String key, int toIndex)` — returns the new full rank map: visible layout reordered (key moved to `toIndex`), then non-visible stored keys re-inserted keeping their relative position (a hidden key with rank r stays between the visible neighbours it had), ranks compacted 0..n-1.
- `static Map<String,Integer> sorted(List<String> keys, Comparator<String> cmp)` — ranks from a full sort ("Sort A→Z").
- `static Map<String,Integer> withoutPackage(Map<String,Integer> stored, String packageName)` — removes `app:` keys of that package (uninstall).

- [ ] **Step 1: Write harness cases:** resolve with empty stored → fallback order; stored ranks honored; unknown visible key appended by fallback after ranked ones; stored key not visible → absent from result; `withMove` first→last, last→first, across hidden key (hidden key `b` between `a` and `c` stays between them after moving `d` to front: `[d,a,b,c]`); `withoutPackage` removes only matching `app:pkg/` keys.
- [ ] **Step 2: Run harness → FAIL** (class missing).
- [ ] **Step 3: Implement `DrawerOrder`.**
- [ ] **Step 4: Run harness → ALL PASS.**
- [ ] **Step 5: Commit** `feat(drawer): order resolver for paged drawer`.

### Task 2: Persistence (Room table + repository)

**Files:**
- Create: `lawnchair/src/app/lawnchair/data/drawer/DrawerOrderEntity.kt`, `DrawerOrderDao.kt`, `DrawerOrderRepository.kt`
- Modify: `lawnchair/src/app/lawnchair/data/AppDatabase.kt` (entity list, version 4, `MIGRATION_3_4`, `drawerOrderDao()`, checkpoint), and wherever `MIGRATION_1_3` is registered (add `MIGRATION_3_4`).

**Interfaces — Produces:**
- `DrawerOrderRepository.getInstance(context)`; `fun storedOrder(): Map<String, Int>` (cached in memory, loaded once off main thread at startup, `Flow<Map<String,Int>> orderFlow`); `fun save(map: Map<String,Int>)` (replaces table content, async on IO); `fun removePackage(pkg: String)`.
- Register `removePackage` on package removal (not on update): hook into the existing package-removed path used by Lawnchair (`LauncherAppState`/model callbacks; if none, a `BroadcastReceiver` for `ACTION_PACKAGE_FULLY_REMOVED`).
- [ ] Implement entity/DAO (`@Query("SELECT * FROM DrawerOrder")`, `@Insert(onConflict = REPLACE)` list, `@Query("DELETE FROM DrawerOrder")`, `@Transaction replaceAll`).
- [ ] Migration 3→4 SQL exactly: `CREATE TABLE IF NOT EXISTS DrawerOrder (key TEXT NOT NULL, rank INTEGER NOT NULL, PRIMARY KEY(key))`.
- [ ] Commit `feat(drawer): persist paged drawer order`.

### Task 3: Setting + Sort A→Z

**Files:** `PreferenceManager2.kt` (new `drawerLayout` pref, string-backed enum `DrawerLayout { LIST, PAGES }`, default LIST, `onSet = { reloadHelper.recreate() }`), `AppDrawerPreferences.kt` (ListPreference "Layout": List / Pages (custom order); when PAGES, a `ClickablePreference` "Sort A→Z" calling `DrawerOrderRepository.save(DrawerOrder.sorted(...))` with folders first then app labels), `strings.xml` (`drawer_layout_label` "Layout", `drawer_layout_list` "Vertical list", `drawer_layout_pages` "Pages (custom order)", `drawer_sort_alphabetically` "Sort A→Z").
- [ ] Implement; Sort A→Z builds keys from the current apps (`AllAppsStore` of the launcher via `LauncherAppState`) — if not reachable from settings, store a flag `drawer_sort_requested` that `DrawerPagedView` applies on next bind. Ledger whichever is used.
- [ ] Commit `feat(drawer): paged drawer setting and sort action`.

### Task 4: `DrawerPagedView` display (no drag yet)

**Files:**
- Create: `lawnchair/src/app/lawnchair/allapps/paged/DrawerPagedView.java` (extends `PagedView<PageIndicatorDots>`), `lawnchair/res/layout/drawer_paged_view.xml` (paged view + `PageIndicatorDots`), reuse `R.layout.folder_page` for pages.
- Modify: `ActivityAllAppsContainerView.java` — after the main RV is set up (around :745 and in the tabs path :712), if paged mode: inflate `drawer_paged_view` into the same parent above the personal RV; `isSearching()` toggles visibility (paged view visible ⇔ not searching); add `isPagedDrawer()` helper.
- Modify: `res/layout/all_apps_personal_work_tabs.xml` handling / `AllAppsPagedView` — in paged mode disable horizontal swipe between tabs (tab header tap only): override intercept when `isPagedDrawer()`.

**Behavior:**
- Grid: columns = `dp.numShownAllAppsColumns`; rows = `max(1, availableHeight / allAppsCellHeightPx)` where availableHeight = view height − page indicator height; cell size = all-apps profile cell size.
- Items: personal `AlphabeticalAppsList.getAdapterItems()` → apps (`VIEW_TYPE_ICON`) and folders (`VIEW_TYPE_FOLDER`); private space items (after the private space header) go to trailing page(s) in their original order, header first, not reorderable. Keys: app → `app:`+`ComponentKey`, folder → `folder:`+`folderInfo.id`.
- Views: icons inflated like `BaseAllAppsAdapter.onCreateViewHolder` VIEW_TYPE_ICON (same layout, click/long-click/focus listeners from the adapter of the main `AdapterHolder`); folders via `FolderIcon.inflateFolderAndIcon(R.layout.all_apps_folder_icon, …)` + the adapter's long-click listener.
- Rebind on `AllAppsStore` update and on `DrawerOrderRepository.orderFlow` emission; keep current page index across rebinds (clamped).
- Suggested apps row stays in the header (unchanged).
- [ ] Implement; CI build; install; check pages, indicator, order after reboot of launcher, hidden app, private space page, search toggle.
- [ ] Commit `feat(drawer): paged drawer view`.

### Task 5: Drag to reorder + Home drop zone

**Files:**
- Modify: `DrawerPagedView.java` (implements `DragSource`, `DropTarget`), create `lawnchair/src/app/lawnchair/allapps/paged/DrawerHomeDropZone.kt` (strip at top of the drawer with home icon + "Home" label, shown only during a drag that started from `DrawerPagedView`), modify `LawnchairLauncher.getAllAppsItemLongClickListener` and `ItemLongClickListener.onAllAppsItemLongClick` (paged mode: start drag with `DrawerPagedView` as source and do NOT switch to home state on drag start).
- Copy from `FolderPagedView`: `realTimeReorder(empty, target)`, `findNearestArea`/rank-from-point, page creation; from `Folder`: `onDragEnter/Over` reorder alarm (`REORDER_DELAY`), edge scroll hint (`SCROLL_HINT_DURATION`, `OnScrollHintListener`/`OnScrollFinishedListener` behavior).
- Drop in pages → `DrawerOrderRepository.save(DrawerOrder.withMove(layoutKeys, stored, key, targetRank))`.
- Drag enters `DrawerHomeDropZone` (or leaves drawer bounds when not full screen) → `launcher.getStateManager().goToState(NORMAL)`, workspace takes over (same as today's drag). Folder items (`folder:` keys): home zone refuses (drop animates back).
- Private space and suggested-row items: not droppable into pages (pages reject `DragObject` whose source isn't `DrawerPagedView`); they can still go to home.
- [ ] Implement; CI build; install; test reorder within page, across pages, drop on last cell, home zone for app (lands on home), home zone for folder (snaps back), search bar hidden case.
- [ ] Commit `feat(drawer): drag to reorder and home drop zone`.

### Task 6: Final verification
- [ ] Run through Review Focus on device; List mode regression check (drawer identical to before).
