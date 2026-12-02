# Folder vertical position + At a Glance text size Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans. Steps use checkbox (`- [ ]`) syntax.

**Goal:** Slider for the vertical position of fixed-size folders; sliders for At a Glance title/subtitle text size.
**Architecture:** 3 new DataStore prefs in `PreferenceManager2`; applied in `Folder.centerAboutIcon()` and `BcSmartspaceCard.onFinishInflate()`.
**Tech Stack:** Java/Kotlin, DataStore prefs, Compose settings.
**Spec:** `docs/superpowers/specs/2026-12-02-folder-position-and-glance-text-size-design.md`

## Global Constraints
- Defaults keep current behavior: position 0.5, size factors 1.0.
- Commits: no Claude trailers; author email `55154508+klaertus@users.noreply.github.com`.
- Verification: no local Android build; CI run on the fork + install on device via adb.

## Review Focus
- Position 0 / 1 with a folder exactly as tall as the box → no off-by-one overflow.
- Text factor 2.0 on the date card → text not clipped inside the 104dp pager.
- Smartspace preview in settings reflects the new size after changing the slider.

---

### Task 1: Folder vertical position
**Files:** `PreferenceManager2.kt` (after `fixedSizeFolders`), `FolderPreferences.kt` (under the fixed-size switch, in `ExpandAndShrink(visible = fixed)`), `strings.xml`, `Folder.java` (fixed path of `centerAboutIcon`).
- [ ] Pref `fixedSizeFoldersVerticalPosition = preference(floatPreferencesKey("fixed_size_folders_vertical_position"), 0.5f)`.
- [ ] Slider 0..1, step 0.05, percentage; string `fixed_size_folders_vertical_position_label` = "Vertical position".
- [ ] `Folder`: read once in constructor with `firstCached`; `top = box.top + Math.round((box.height() - height) * pos)` when `height <= box.height()`.
- [ ] Commit `feat(folder): vertical position for fixed-size folders`.

### Task 2: At a Glance text size
**Files:** `PreferenceManager2.kt` (after `smartspaceCalendar`), `SmartspacePreferences.kt` (new "Style" group, Lawnchair engine only), `strings.xml`, `BcSmartspaceCard.kt`.
- [ ] Prefs `smartspaceTitleTextSizeFactor`, `smartspaceSubtitleTextSizeFactor` (float, 1.0, `onSet = reloadGrid`).
- [ ] Sliders 0.5..2.0, step 0.1, percentage; strings `smartspace_style`, `smartspace_title_text_size`, `smartspace_subtitle_text_size`.
- [ ] `BcSmartspaceCard.onFinishInflate()`: scale `dateView`, `titleTextView` by title factor; `subtitleTextView`, `baseActionIconSubtitleView`, `nextAlarmTextView` by subtitle factor (`setTextSize(COMPLEX_UNIT_PX, textSize * f)`).
- [ ] Commit `feat(smartspace): adjustable text size`.

### Task 3: Verify
- [ ] Push, run CI on the fork, install debug APK, check both features on device.
