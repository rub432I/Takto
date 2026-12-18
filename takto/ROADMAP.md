# Takto Launcher Roadmap (Ratio-Parity & Beyond)

## Completed (v0.5.0 + P0 Fixes)
- [x] 3-page GPU-layered horizontal pager (`MetroDashboardView`, `InternalThreadView`, `AppDrawerView`)
- [x] Dual-write SQLite + Logseq Markdown sync (`j`, `t`, `$`, math, SAF, multi-day history, edit/delete/copy/share)
- [x] Dedicated `networkIO()` executor, opt-in 2-decimal Open-Meteo Weather & AQI, Military DTG (with seconds) + World Clock
- [x] Theme/Accent/Wallpaper engine (`recreate()` on change), Ratio-style 6-step `OnboardingActivity`, full-screen `SettingsActivity`, `AppWidgetHost` on Metro
- [x] 5-App Bottom Dock with unread dots, Top-app yellow tile highlight, proportional top usage bar

## Active Build Order (Post-v0.5.0)
### Phase 1: Layout, Navigation & A–Z Drawer (Completed)
- [x] **Measured Bottom Bar Insets + Scrim:** `OnLayoutChangeListener` on `BottomBarView` feeding `setClipToPadding(false)` and dynamic bottom padding on every page's `ScrollView`.
- [x] **Weather & DTG Header Split:** Weighted weather column + fixed clock column; drop ticking Military DTG onto its own line so `km/h` never collides.
- [x] **Dock Usage Labels:** Show `"3min"` usage label under dock icons.
- [x] **Default-Home Banner:** `RoleManager.isRoleHeld(ROLE_HOME)` + `createRequestRoleIntent` on API 29+ (`ACTION_HOME_SETTINGS` below) banner at top of home pages.
- [x] **A–Z App Drawer Mode + Scrubber + NEW Pill:** `CAT` / `A–Z` toggle, `*` + letter sections in 5-column grid, right-edge touch scrubber with `CLOCK_TICK` haptic + letter bubble, `NEW` pill (`firstInstallTime <= 48h`).

### Phase 2: Search Overlay & FTS4
- [ ] **Unified Search Overlay:** Focus capture bar -> cross-fade dock out, spring panel up with default-engine banner, up to 20 recent queries (SQLite), starred-contacts strip (`READ_CONTACTS` + manual pins), recent-apps row (`UsageStatsManager` events), live filtering across apps + entries (FTS4) + math + prefixes.

### Phase 3: Pill Menu, Usage Goals & App Dashboard
- [ ] **Hold-to-Lift Pill Menu + Multi-Select:** Scale/elevate pressed tile, dim siblings, pop staggered pill buttons (`OvershootInterpolator`) for Remove, Dock, Select, Usage goal, App dashboard; multi-select batch bar (Move, Hide, Lock, Dock).
- [ ] **Usage Goal Interstitial:** Per-app daily minutes cap checked on launch with delayed "Open anyway".
- [ ] **Full-Screen App Dashboard:** `versionName`, `StorageStatsManager` storage/data count-up (`ValueAnimator` 1.2s), 24-hour `queryEvents` bar chart, Info/Uninstall (`REQUEST_DELETE_PACKAGES`), Icon/Tile-style overrides, Lock/Mute/Expand row, `setBackgroundBlurRadius` (API 31+).

### Phase 4: Biometric Lock, Motion & Conversations (4th Page)
- [ ] **BiometricGate + `FingerprintLockView`:** `BiometricPrompt` (API 28+, `USE_BIOMETRIC`) / `KeyguardManager` fallback (API 26–27), per-app/category locks, 1.5s `PathMeasure.getSegment` concentric ridge + rotating shackle animation, reduce-motion toggle.
- [x] **Conversations Page (Right Page):** Fed by `TaktoNotificationService` (`MessagingStyle`, `EXTRA_CONVERSATION_TITLE`, `EXTRA_MESSAGES`, `EXTRA_IS_GROUP_CONVERSATION`, `RemoteInput` inline reply, SQLite thread persistence).

### Phase 5: User-Generated AI Plugins (Left Metro Page)
- [ ] **AI Plugin Zone:** Copyable base plugin prompt/spec inside Takto so users can generate custom tiles/tools with any AI agent, paste the code into a dedicated repeatable plugin zone on the Left Metro page with custom names, and run them safely in-app.
