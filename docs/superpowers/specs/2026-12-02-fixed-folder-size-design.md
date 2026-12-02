# Fixed-size folders (One UI style) — design

## Intent
User comes from Samsung One UI and wants folders that open with the same
format every time, regardless of how many apps they contain, spanning the
full screen width.

## Goals
- New toggle "Fixed-size folders" in Settings > Folders (default: off).
- When on:
  - open folder grid is always `folderColumns × folderRows` (existing prefs),
    whatever the item count;
  - folder panel spans the screen width minus a small margin;
  - folder opens centered on screen instead of next to its icon.
- When off: behavior strictly unchanged.

## Non-goals
- Pixel-level width/margin settings.
- Changing folder colors, title style, or animations.

## Anti-goals
- The folder icon preview (closed folder thumbnail) must not change which
  apps it shows or how it lays them out.

## Approaches
1. **Force max grid + full width + center** (chosen): set grid count to
   max in `FolderGridOrganizer` for the open folder only, widen the panel
   in `Folder.getFolderWidth()`/content width, center in `centerAboutIcon()`.
2. Widen only, keep dynamic row count: rejected, the height still varies
   ("same format everywhere" not met).
3. Fine-grained width/margin prefs: rejected for now, heavier, can come later.

## Constraints
- `FolderGridOrganizer` is also used for preview item selection; the
  fixed-size path must only apply to the open-folder layout.
- Pref lives in `PreferenceManager2` following existing patterns; UI in
  `FolderPreferences.kt`; strings in `lawnchair/res/values/strings.xml`.

## Left to the builder
- Exact margin value (reuse an existing dimen if one fits).
- How the pref reaches `Folder`/`FolderPagedView` (cached flow vs. read on open).
