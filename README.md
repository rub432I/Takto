# Takto Launcher

> Local-first, zero-telemetry Android launcher inspired by Blloc Ratio — built in pure Android Java Views with zero AndroidX bloat (~261 KB APK).

---

## Overview

Takto combines a distraction-free, OLED-friendly Android home launcher with a dual-write **SQLite + Logseq Markdown** capture engine and a **Termux AI Agent** bridge.

### 3-Page Horizontal Matrix + Swipe-Up A–Z Drawer
1. **Left Page (`MetroDashboardView`):**
   - Opt-in **Open-Meteo Weather & US AQI** (city-level 2-decimal coordinates, locally cached)
   - **Clock & World Clock:** 12h, 24h, or **Military DTG with seconds & NATO time-zone letters** (e.g. `18075312F DEC 26`), plus configurable World Clock strip
   - **Digital Wellbeing:** Today's screen time, top apps, and per-app daily usage goals
   - **Device Status & Torch:** Battery %, charging state, free internal storage, and flashlight toggle
   - **Focus Timer & Unit Converter:** Offline utility tiles
   - **Terminal & Agent:** Inline local shell + interactive `agy` / `claude` / Termux launcher
   - **Android AppWidgets Host:** Pin, configure, and remove standard Android widgets
2. **Center / Home Page (`HomePageView`):**
   - Live **Thread** stream anchored at the top (`ALL`, `NOTES`, `TASKS`, `EXPENSES`, `#tags`, multi-day history)
   - **Customizable App Drawers** anchored at the bottom (`Favorites`, `Most used`, `Essentials`, custom drawers — rename, recolor, reorder)
   - **5-App Dock** + **Universal Capture Bar** (`j`, `t`, `$`, math, `>`, `agy`, `claude`, `?`)
3. **Right Page (`ConversationsView`):**
   - Local-only messaging hub fed by `NotificationListenerService` (`All`, `Unread`, `Individual`, `Groups` filters, inline `RemoteInput` replies, locked-app exclusion)
4. **Swipe-Up Alphabetical App Drawer (`AppDrawerView`):**
   - All installed apps in a 5-column **A–Z** grid (`*`, `A`–`Z`, `#`), right-edge haptic scrubber, Windows 11-style **Jump to** letter grid, `48h NEW` badges, and lock indicators.

---

## Customization, Privacy & Security
- **10 Linux / Omarchy Themes:** Pure OLED Black, Tokyo Night, Catppuccin Mocha, Gruvbox Dark, Nord, Dracula, Rosé Pine, Kanagawa, Everforest, One Dark, plus custom accent colors and dimmed system wallpaper mode.
- **Third-Party Icon Packs:** Nova/ADW/Apex `appfilter.xml` icon pack loader + monochrome/API 33+ themed icons.
- **Biometric Lock Gate:** Framework `BiometricPrompt` (API 28+) / `KeyguardManager` fallback (API 26–27) with `FingerprintLockView` animation; locked apps are excluded from notifications and conversations.
- **Backup & Restore:** Export/restore `takto.db`, `takto_prefs.json`, and full CSV entries.

---

## Screenshots

*Add fresh screenshots of `v0.0.0` in `docs/screenshots/` and link them here.*

---

## Build & Test (In-Termux)

```bash
# Run deterministic unit tests (127/127)
bash tools/test_takto.sh

# Build & sign APK (outputs takto/build/Takto-debug.apk)
bash tools/build_takto_apk.sh
```
