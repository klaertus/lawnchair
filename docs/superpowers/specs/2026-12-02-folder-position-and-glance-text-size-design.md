# Folder vertical position + At a Glance text size — design

Two small changes, approved together by the user.

## 1. Fixed-size folder vertical position
- **Why:** user wants to choose how high fixed-size folders open (One UI habit).
- **What:** slider "Vertical position" in Settings > Folders, shown only when
  "Fixed-size folders" is on. 0% = top of the folder bounding box,
  50% = centered (default, current behavior), 100% = bottom.
- When the folder is taller than the bounding box it stays centered (existing rule).
- Pref: `fixed_size_folders_vertical_position`, float 0..1, default 0.5.
- Change: `top = box.top + round((box.height() - height) * position)` in the
  fixed path of `Folder.centerAboutIcon()`.

## 2. At a Glance text size (Lawnchair engine)
- **Why:** text is too small. Note: `BcSmartspaceView.onMeasure` also scales the
  whole view down when the workspace cell is shorter than 104dp.
- **What:** new "Style" group in At a Glance settings with two sliders:
  - main text size (date / title): 50%..200%, default 100%;
  - subtitle size (subtitle, action subtitle, alarm text): 50%..200%, default 100%.
- Prefs: `smartspace_title_text_size_factor`, `smartspace_subtitle_text_size_factor`,
  float, default 1.0, `onSet = reloadGrid`.
- Applied in `BcSmartspaceCard.onFinishInflate()` by multiplying each view's
  inflated text size (px); read prefs with `firstCached()`.

## Approaches
- Folder: slider (chosen) vs. Top/Center/Bottom presets — the slider covers presets.
- Glance: scale inflated sizes in code (chosen) vs. per-size styles/dimens — code
  scaling is one place, keeps XML untouched.

## Non-goals (for now)
Glance colors, fonts, alignment, free text: second pass after user feedback.

## Left to the builder
Slider step (5%), label strings.
