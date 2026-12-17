# Takto Launcher Roadmap

## Completed (v0.4.0)
- [x] 3-page GPU-layered horizontal pager (`MetroDashboardView`, `InternalThreadView`, `AppDrawerView`)
- [x] Dual-write SQLite + Logseq Markdown sync (`j`, `t`, `$`, math, SAF, multi-day history, edit/delete/copy/share)
- [x] Metro dashboard: 12h/24h clock, stats, monthly expense budget & `#tag` breakdown, CSV export, device status & torch, notifications hub (`Clear All`), quick launch, terminal & agent (`agy` / `claude` / Termux), tasks, focus timer, unit converter, tile visibility toggles
- [x] App drawer: UsageStats, unread badges, monochrome/API 33+ icons, shortcuts, hidden apps, category overrides, quick-jump pills, auto-launch single match
- [x] Backup & restore (`takto.db` + `takto_prefs.json`), Home `onNewIntent` snap-to-center, `?`/`help` cheat sheet

## In Progress / Planned (v0.5.0+)
- [x] **Back Button Fix:** Never exit Home Launcher on Back; clear active search/filter or snap back to center page.
- [x] **Military DTG Clock (with seconds) + World Clock:** `DDHHMMSS MMM YY` live-ticking DTG format and configurable secondary timezone strip on Metro.
- [x] **Weather, AQI & Meteorological Hero Card:** Replace `Today →` with live Open-Meteo temperature, condition, US AQI, PM2.5, humidity, wind, UV, and sunrise/sunset with local cache.
- [x] **Ratio-Style Onboarding Flow:** Multi-step interactive onboarding (welcome, permissions, SAF folder, default home, theme/accent, quick-launch selection) modeled directly after Blloc Ratio's walkthrough.
- [x] **Native Settings Screen:** Replace `AlertDialog` settings menus with a dedicated full-screen OLED `SettingsActivity` / sheet with categorized sections, toggles, and previews.
- [x] **Theme, Accent Color & Wallpaper Engine:** Selectable accent palettes (Ratio Yellow, Cyan, Emerald, Crimson, Pure White), OLED/Dark/Light surface modes, and custom wallpaper/blur/dimming controls.
- [x] **Android AppWidgets Host on Metro (Leftmost Page):** `AppWidgetHost` + `AppWidgetManager` integration allowing users to pin, resize, and remove standard Android widgets directly on the leftmost Metro page.
