# Fixed-size folders (One UI style) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Optional "fixed-size folders": open folders always use the max grid, span the screen width and open centered.

**Architecture:** `FolderGridOrganizer` gains a fixed-size mode used *only* by the open-folder layout (`FolderPagedView`). Every other organizer (folder icon preview, animation verifier, DB rank/pos) stays dynamic, so the closed-folder thumbnail is unchanged. `Folder` widens its content and centers itself on screen when the pref is on.

**Tech Stack:** Java/Kotlin Launcher3 fork, Jetpack DataStore prefs (`PreferenceManager2`), Compose settings UI.

**Spec:** `docs/superpowers/specs/2026-12-02-fixed-folder-size-design.md`

## Global Constraints
- Pref key: `fixed_size_folders`, boolean, default `false`, `onSet = { reloadHelper.reloadGrid() }`.
- Pref off ⇒ behavior byte-for-byte unchanged (no code path difference besides a boolean check).
- Only `FolderPagedView`'s organizer may use fixed mode. `FolderIcon`, `FolderAnimationManager`, `FolderAnimationSpringBuilderManager`, `Folder` DB verifiers, `WorkspaceItemProcessor` keep `createFolderGridOrganizer(dp)` unchanged.
- Strings in `lawnchair/res/values/strings.xml` only (English); other locales come from Crowdin.
- Side margin of the folder panel in fixed mode: reuse `dp.edgeMarginPx`.

## Review Focus
- Folder with 1 item in fixed mode → full max grid, item at (0,0), no crash on `countX == 0`.
- Folder with > max items (multi-page) in fixed mode → paging still works, page indicator correct.
- Closed folder thumbnail with 5+ items → same 4 apps shown before/after enabling the pref (organizer used by `FolderIcon` untouched).
- Toggling the pref while a folder is open / after rotation (landscape, foldable unfolded) → folder re-measured, never wider than `getFolderBoundingBox()`.
- App drawer folders (`isInAppDrawer()`) → same fixed behavior, no overlap with drawer search bar.

---

### Task 1: Fixed-size mode in `FolderGridOrganizer`

**Files:**
- Modify: `src/com/android/launcher3/folder/FolderGridOrganizer.java`
- Test: `tests/multivalentTests/src/com/android/launcher3/folder/FolderPagedViewTest.kt`

**Interfaces:**
- Produces: `public FolderGridOrganizer setFixedSize(boolean fixedSize)` (returns `this`, forces a recompute on the next `setContentSize` even if count is unchanged). When fixed: `getCountX() == maxCountX`, `getCountY() == maxCountY` for any content size ≥ 0.

- [ ] **Step 1: Write failing tests** in `FolderPagedViewTest`:
  - `fixedSize_alwaysMaxGrid`: for `(4,3)` and totalItems in `{1, 3, 8, 12, 22}`, `FolderGridOrganizer(4,3).setFixedSize(true).setContentSize(n)` → `countX == 4 && countY == 3`.
  - `fixedSize_toggleRecomputes`: organizer `(4,3)`, `setContentSize(3)` → 2×2; then `setFixedSize(true).setContentSize(3)` → 4×3; then `setFixedSize(false).setContentSize(3)` → 2×2.
  - `defaultOrganizer_unchanged`: existing `setContentSize` expectations still hold (no change to the existing test).
- [ ] **Step 2: Run** `./gradlew :testLawnWithQuickstepGithubDebugUnitTest --tests "*FolderPagedViewTest*"` (if multivalent tests aren't wired to JVM, run `connectedLawnWithQuickstepGithubDebugAndroidTest` with the same filter). Expected: FAIL, `setFixedSize` unresolved.
- [ ] **Step 3: Implement** `setFixedSize` + in `calculateGridSize`, when fixed, set `mCountX = mMaxCountX; mCountY = mMaxCountY` and return. `setFixedSize` resets `mNumItemsInFolder = -1` when the flag changes so the next `setContentSize` recomputes.
- [ ] **Step 4: Run** same command. Expected: PASS.
- [ ] **Step 5: Commit** `feat(folder): add fixed-size mode to FolderGridOrganizer`.

### Task 2: Preference + settings toggle

**Files:**
- Modify: `lawnchair/src/app/lawnchair/preferences2/PreferenceManager2.kt` (next to `folderColumns`, ~line 728)
- Modify: `lawnchair/src/app/lawnchair/ui/preferences/destinations/FolderPreferences.kt` (in the `R.string.grid` group, above the column slider)
- Modify: `lawnchair/res/values/strings.xml` (next to `max_folder_rows`)

**Interfaces:**
- Produces: `PreferenceManager2.fixedSizeFolders: Preference<Boolean>`.
- Strings: `fixed_size_folders_label` = "Fixed-size folders", `fixed_size_folders_description` = "Open folders full width with the same size, whatever the number of apps".

- [ ] **Step 1: Add** `val fixedSizeFolders = preference(key = booleanPreferencesKey("fixed_size_folders"), defaultValue = false, onSet = { reloadHelper.reloadGrid() })`.
- [ ] **Step 2: Add** `SwitchPreference(adapter = prefs2.fixedSizeFolders.getAdapter(), label = ..., description = ...)` in the grid group. When on, relabel sliders? No — keep labels as is (YAGNI).
- [ ] **Step 3: Verify** `./gradlew assembleLawnWithQuickstepGithubDebug` succeeds; install, open Settings > Folders, toggle persists across app restart.
- [ ] **Step 4: Commit** `feat(folder): add fixed-size folders preference`.

### Task 3: Wire fixed mode into open folders (grid, width, centering)

**Files:**
- Modify: `src/com/android/launcher3/folder/FolderPagedView.java` (`setupContentDimensions`, ~line 144)
- Modify: `src/com/android/launcher3/folder/Folder.java` (`getContentAreaWidth`, `getFolderWidth`, `onMeasure`, `centerAboutIcon`, ~lines 1389-1475)

**Interfaces:**
- Consumes: `FolderGridOrganizer.setFixedSize(boolean)` (Task 1), `PreferenceManager2.fixedSizeFolders` (Task 2).
- Produces (in `Folder`): `boolean isFixedSize()` — reads `PreferenceExtensionsKt.firstBlocking(PreferenceManager2.getInstance(ctx).getFixedSizeFolders())`, already the pattern used in `Folder.java`.

- [ ] **Step 1: Grid.** In `FolderPagedView.setupContentDimensions`, call `mOrganizer.setFixedSize(mFolder != null && mFolder.isFixedSize())` before `setContentSize(count)`.
- [ ] **Step 2: Width.** In `Folder`, when `isFixedSize()`: content width = `getFolderBoundingBox().width() - 2 * dp.edgeMarginPx - getPaddingLeft() - getPaddingRight()`; use it in `getContentAreaWidth()`, `getFolderWidth()` and `onMeasure`. Cell width of each page: `contentWidth / countX` via `CellLayout.setCellDimensions(cellW, currentCellHeight)` in `FolderPagedView.setupContentDimensions` (apply to each page and to pages created later in `createAndAddNewPage`), so icons spread across the width instead of clustering left.
- [ ] **Step 3: Height.** Content height is driven by the max grid: use page `getDesiredHeight()` (all rows) instead of `getDesiredHeightForOccupiedRows()` in `FolderPagedView.getDesiredHeight()` when fixed.
- [ ] **Step 4: Centering.** In `centerAboutIcon()`, when fixed: `centeredLeft = box.centerX() - width/2`, `centeredTop = box.centerY() - height/2` where `box = getFolderBoundingBox()`; pivot stays computed from the icon center so the open animation still grows from the icon.
- [ ] **Step 5: Verify build** `./gradlew assembleLawnWithQuickstepGithubDebug` succeeds; Task 1 tests still pass.
- [ ] **Step 6: Manual check on device** (pref on): folders with 1, 3, 9, 20+ items all open with identical size, centered, full width; pref off: identical to before. Run through the Review Focus list (thumbnail with 5+ items, drawer folder, landscape).
- [ ] **Step 7: Commit** `feat(folder): open fixed-size folders full width and centered`.
