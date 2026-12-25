<div align="center">

# Pomora

<img src="./docs/screenshots/logo.png" width="120px" />

### "A HyperOS-styled Pomodoro timer for Android"

[![Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)](https://www.android.com/)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.4.21-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org/)
[![Compose](https://img.shields.io/badge/Jetpack%20Compose-1.12.1-4285F4?logo=jetpackcompose&logoColor=white)](https://developer.android.com/jetpack/compose)
[![License](https://img.shields.io/badge/License-AGPL--3.0-orange)](./LICENSE)
[![Downloads](https://img.shields.io/github/downloads/fernbyte2/pomora/total?label=Downloads&logo=github&logoColor=green&cacheSeconds=3600)](https://github.com/fernbyte2/pomora/releases)
[![Stars](https://img.shields.io/github/stars/fernbyte2/pomora?label=Stars&logo=github&logoColor=yellow&cacheSeconds=3600)](https://github.com/fernbyte2/pomora/stargazers)

</div>

---

[简体中文](./README.md) ｜ **English**

## Introduction

Pomora is a **Pomodoro technique timer** that follows the visual language of Xiaomi HyperOS: full-bleed white cards, oversized headings, capsule-shaped buttons, and a floating tab bar with real backdrop blur and velocity-driven follow animation. The four pages — Timer, Tasks, Stats, Settings — switch by horizontal paging.

- **Ending means "ring, then stop"**: when time is up the alarm rings first, and the phase only ends once the ringtone stops. Whether the next phase starts automatically is a setting, not a forced chain.
- **Timers bind to tasks**: tap the session card on the Timer screen to switch, clear, or quick-create a task; set optional target pomodoros (`2/4` progress) and archive finished tasks into a collapsible section without losing history.
- **Stats by hour, task, and habit**: beyond Today / Last 7 Days / Last 30 Days / Last Year, Pomora tracks current and longest goal streaks, renders a custom Canvas focus heatmap, breaks down focus time by task, and includes a Focus History screen to inspect or delete individual records.
- **Glass has thickness**: the tab bar and About cards use real backdrop blur, and the capsule lens refracts through an AGSL shader. Android 13+ includes a toggle for frosted glass and dynamic backgrounds that respects system "Remove animations"; below API 33 it degrades cleanly to translucent solid colors.

> Unofficial app, not affiliated with Xiaomi. It does not connect to the network or upload anything; all records stay on your device.

## Features

- **Timer**: focus 25 min / short break 5 min / long break 15 min with customizable multi-plan presets (Standard, Deep Work, Light Focus, Sprint — switching mid-session takes effect smoothly on the next phase). Tap the session card to switch or quick-create tasks, control Pause / Resume / Skip from notifications, and optionally keep the screen on while timing.
- **System shortcuts**: Quick Settings tile in the control center (one-tap start/pause with live phase & remaining time) and a lightweight native home-screen widget showing today's focus progress with battery-friendly `Chronometer` countdown.
- **Alerts**: ringtone + vibration when a phase ends. The ringtone uses its own audio stream (following alarm volume) and switches to the media stream in headphone mode to avoid speaker blast. Optionally enter Do Not Disturb while focusing.
- **Tasks**: create / edit / archive / restore / delete with optional target pomodoros (`2/4` progress). Archiving folds completed tasks away and unbinds active timers automatically; tap a card to make it the current task, tap again to clear.
- **Stats**: today's focus and break time, current & longest streaks, daily goal progress bar, Last 7 Days / Last 30 Days / Last Year trends powered by DST-safe `java.time` calendar boundaries, and a custom Canvas focus heatmap. Tap a range card for detailed breakdowns including per-task focus distribution, or open Focus History to review and delete individual sessions (syncing task pomodoro counts).
- **Backup**: export every task, session, timer plan, and app setting (schema v3) to a single JSON file with a pre-import preview dialog, while remaining backwards compatible with legacy schema v1 and v2 backups; Android cloud auto-backup is disabled so local JSON backup stays the single source of truth for migration
- **Appearance**: follow system / light / dark, with a fixed tomato red `#E5484D` accent (no wallpaper-based color extraction), plus a frosted glass & dynamic background toggle on Android 13+ that follows system reduced-motion settings.
- **Language**: English and Simplified Chinese, switchable inside the app without changing the system language.
- **Other**: in-app log viewer and export, and in-app reading of full third-party license texts.

> The app is still being polished; available features may change between versions.

## Compatibility and Known Issues

- **Android 8.0 (API 26) minimum, targetSdk 37.** Verified on a physical device and fully validated on an API 37 emulator.
- **No frosted glass below API 33**: those systems lack `RuntimeShader`, so glass falls back to a translucent solid color. Functionality is unaffected, only the blur is missing.
- **Background timing relies on a foreground service**: some vendor ROMs kill background processes, so whitelist the app in system settings. Since `v1.1.0` the timer state is persisted: after the OS reclaims the process or the device reboots, reopening the app resumes the remaining time; a phase that has not finished yet is also settled by an `AlarmManager` wake-up while the device sleeps.
- **Exact alerts need manual authorization (Android 12+)**: `SCHEDULE_EXACT_ALARM` is a special access permission. Timing works without it, but alerts may be delayed by a few minutes in deep sleep; grant it under "Settings → Timer → Exact Alerts".
- **Do Not Disturb requires manual authorization**: `ACCESS_NOTIFICATION_POLICY` is a special permission that must be granted separately in system settings.
- **No cloud sync**: no account, no server. Data stays local; use JSON backup to migrate.

<h2 align="center">Screenshots</h2>

<p align="center"><em>Taken on an API 37 emulator (1080×2400). Results may differ by device, font size, and theme.</em></p>

<h3 align="center">Timer</h3>

<div align="center">
<table>
  <tr>
    <td align="center"><a href="docs/screenshots/timer.png"><img src="docs/screenshots/timer.png" width="200px" alt="Timer idle"></a><br><sub><span style="color:#8a8a8a">Idle</span></sub></td>
    <td align="center"><a href="docs/screenshots/timer_running.png"><img src="docs/screenshots/timer_running.png" width="200px" alt="Timer running"></a><br><sub><span style="color:#8a8a8a">Running</span></sub></td>
    <td align="center"><a href="docs/screenshots/timer_dark.png"><img src="docs/screenshots/timer_dark.png" width="200px" alt="Timer dark"></a><br><sub><span style="color:#8a8a8a">Dark</span></sub></td>
  </tr>
</table>
</div>

<h3 align="center">Tasks</h3>

<div align="center">
<table>
  <tr>
    <td align="center"><a href="docs/screenshots/tasks.png"><img src="docs/screenshots/tasks.png" width="200px" alt="Task list"></a><br><sub><span style="color:#8a8a8a">Task list</span></sub></td>
    <td align="center"><a href="docs/screenshots/tasks_dark.png"><img src="docs/screenshots/tasks_dark.png" width="200px" alt="Task list dark"></a><br><sub><span style="color:#8a8a8a">Dark</span></sub></td>
  </tr>
</table>
</div>

<h3 align="center">Stats</h3>

<div align="center">
<table>
  <tr>
    <td align="center"><a href="docs/screenshots/stats.png"><img src="docs/screenshots/stats.png" width="200px" alt="Stats overview"></a><br><sub><span style="color:#8a8a8a">Overview</span></sub></td>
    <td align="center"><a href="docs/screenshots/stats_detail.png"><img src="docs/screenshots/stats_detail.png" width="200px" alt="Range detail"></a><br><sub><span style="color:#8a8a8a">Range detail</span></sub></td>
    <td align="center"><a href="docs/screenshots/stats_dark.png"><img src="docs/screenshots/stats_dark.png" width="200px" alt="Stats dark"></a><br><sub><span style="color:#8a8a8a">Dark</span></sub></td>
  </tr>
</table>
</div>

<h3 align="center">Settings &amp; About</h3>

<div align="center">
<table>
  <tr>
    <td align="center"><a href="docs/screenshots/settings.png"><img src="docs/screenshots/settings.png" width="200px" alt="Settings"></a><br><sub><span style="color:#8a8a8a">Settings</span></sub></td>
    <td align="center"><a href="docs/screenshots/language.png"><img src="docs/screenshots/language.png" width="200px" alt="Language"></a><br><sub><span style="color:#8a8a8a">Language</span></sub></td>
    <td align="center"><a href="docs/screenshots/about.png"><img src="docs/screenshots/about.png" width="200px" alt="About"></a><br><sub><span style="color:#8a8a8a">About</span></sub></td>
  </tr>
</table>
</div>

## Building

Requires JDK 21 and the Android SDK (`compileSdk 37`, `build-tools 36.0.0`).

```bash
git clone https://github.com/fernbyte2/pomora.git
cd pomora
./gradlew :app:assembleDebug
```

The output is at `app/build/outputs/apk/debug/app-debug.apk`.

```bash
# Unit tests (JVM, no device needed)
./gradlew :app:testDebugUnitTest

# Room DAO instrumented tests (requires a connected emulator or device)
./gradlew :app:connectedDebugAndroidTest
```

> **About the two lines in `gradle.properties`**: this project disables AGP's built-in Kotlin
> (`android.builtInKotlin=false`, together with `android.newDsl=false`). The reason is that Miuix 0.9.4
> is compiled with Kotlin 2.4.x while AGP 9.1 bundles only 2.2.x, which fails with
> `Class ... was compiled with an incompatible version of Kotlin`.
> It works out of the box; no extra configuration is needed.

## Project Structure

```
app/src/main/java/io/github/fernbyte2/pomora/
├── MainActivity.kt              # Entry: enableEdgeToEdge + PomoraTheme
├── DetailActivity.kt            # Secondary page host (separate Activity, system window transition)
├── PomoraApp.kt                 # Scaffold + Pager + floating tab bar
├── PomoraApplication.kt         # Manual DI: database, repositories, logging
├── data/
│   ├── model/                   # Task / PomoraSession / SessionPhase / SessionStatus
│   ├── db/                      # Room entities, DAOs, Migrations, schema
│   ├── repository/              # suspend / Flow APIs exposed to UI
│   └── backup/                  # Full JSON backup and restore
├── timer/                       # TimerController (app-scoped singleton) + TimerUiState
├── util/                        # TimerStateMachine (pure Kotlin, testable with a virtual clock)
├── service/                     # TimerService foreground service, PhaseAlerter, DndController
├── settings/                    # DataStore settings
├── theme/                       # MiuixTheme + tomato red palette
├── logger/                      # Logging facade and file logs
└── ui/
    ├── timer/ tasks/ stats/     # The four top-level tabs
    ├── settings/ about/ logs/   # Secondary pages
    ├── navigation/              # PomoraTabBar (follow animation + velocity stretch + spring bounce)
    ├── glass/                   # backdrop blur and AGSL capsule refraction
    └── effect/                  # OS3 animated gradient background
```

## Design Decisions

- **Timer state is not held in a ViewModel**: `TimerController` is a singleton on `PomoraApplication`, so page destruction, rotation, and Activity switches do not affect timing — the UI just reads the current state when it returns.
- **The state machine is pure Kotlin**: `util/TimerStateMachine` takes the current time from its caller, so pause / skip / phase transitions can all run as JVM unit tests on a virtual clock instead of waiting 25 real minutes.
- **The UI ticks every 200ms while the ongoing notification syncs once per second**: frequent updates keep the timer smooth, so the notification channel is set to `IMPORTANCE_LOW` to stay silent, while phase-end alerts play through a separate `Ringtone` so the two volumes stay independent.
- **Settings read a single snapshot Flow**: opening ~20 separate coroutines for ~20 settings would trigger 20 DataStore reads on cold start; merging them into one reduces startup cost.
- **Secondary pages are separate Activities**: system window transitions feel more responsive than in-Compose navigation, at the cost of non-overlapping ViewModel scopes across Activities — so detail pages query the database themselves.

## Disclaimer

This project is provided for learning, research, and personal use. By using it you understand and accept:

- Timer alerts depend on system notifications and a foreground service, and background policies differ across ROMs. **Please verify that alerts work in your critical scenarios.**
- Back up your data yourself. The author is not liable for records lost through mistakes, system cleanup, or uninstallation.
- This project collects and uploads nothing, and requests no network permission.

## License and Third-Party Notices

The original code in this project is released under the **GNU Affero General Public License v3.0 (AGPL-3.0)**; the full text is in [LICENSE](./LICENSE).

It is AGPL rather than MIT because the project ports the OS3 animated gradient background from [HyperMusicCover](https://github.com/zyl6932/HyperMusicCover) (AGPL-3.0) and the AGSL capsule refraction shader from [HyperModifier](https://github.com/AritxOnly/HyperModifier) (GPL-3.0). Copyleft requires the overall distribution to carry whichever upstream license is strictest, and to ship complete source alongside the binary.

- Files based on or adapted from third-party projects retain their original license and file headers; see [NOTICE](./NOTICE) for the exact scope.
- Third-party components include AGPL-3.0 (OS3 background files derived from HyperMusicCover), GPL-3.0 (the refraction shader derived from HyperModifier, plus Tomato as a reference for the timer model and stats methodology), Apache-2.0 (HyperNavBar, Miuix, AndroidLiquidGlass, and the AndroidX / Kotlin stack), and LGPL-2.1 (Deadliner's glass recipe scales).
- As required by AGPL-3.0, anyone distributing this project or a modified version must also provide the complete corresponding source code.
- The in-app "About → Third-party licenses" page lists every open-source project bundled with the app, with license texts available offline.

## Acknowledgements

This app stands on the shoulders of the projects below. The full list is in the in-app "About → Credits" page.

- [HyperNavBar](https://github.com/HyperNavBar/HyperNavBar) — top bar progressive blur, OS3 animated gradient background, About scroll fade, and system bar icon sync
- [Miuix](https://github.com/compose-miuix-ui/miuix) — UI components, icons, progressive blur, floating tab bar, and back gesture
- [AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass) — the glass refraction algorithm for the capsule lens
- [HyperMusicCover](https://github.com/zyl6932/HyperMusicCover) — HyperOS style references: card layout, gradient background, and detail-page transitions
- [HyperModifier](https://github.com/AritxOnly/HyperModifier) — capsule-lens refraction approach and motion feel
- [Tomato](https://github.com/nsh07/Tomato) — timer state machine, phase model, stats methodology, and settings hierarchy
- [Deadliner](https://github.com/AritxOnly/Deadliner) — the original glass recipe scales

> Source files ported from other repositories (the OS3 background and the AGSL refraction shader) are listed separately in [NOTICE](./NOTICE) by legal provenance; that list is distinct from this acknowledgements section.

<div align="center">
<a href="https://www.star-history.com/#fernbyte2/pomora&Date">

 <picture>
   <source media="(prefers-color-scheme: dark)" srcset="https://api.star-history.com/svg?repos=fernbyte2/pomora&type=Date&theme=dark" />
   <source media="(prefers-color-scheme: light)" srcset="https://api.star-history.com/svg?repos=fernbyte2/pomora&type=Date" />
   <img alt="Star History Chart" src="https://api.star-history.com/svg?repos=fernbyte2/pomora&type=Date" />
 </picture>

</a>
</div>

---

<p align="center">Made with Jetpack Compose · Pomora</p>
