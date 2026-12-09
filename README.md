# ZENITH — Focus & Productivity App for Android

[![Zenith Android CI](https://github.com/Dev99Vivek/Zenith/actions/workflows/android-ci.yml/badge.svg?branch=main)](https://github.com/Dev99Vivek/Zenith/actions/workflows/android-ci.yml)

ZENITH is a local-first native Android productivity application built with Kotlin, Jetpack Compose, Material Design 3, Room, DataStore, WorkManager, Android `UsageStatsManager`, a Kotlin Coroutine-based `FocusForegroundService`, and an optional `AccessibilityService` app blocker.

## App Screenshots

The screenshots below show the app's Home, Tasks, Insights, Screen Time, and Profile experiences, including Light, Dark, and Calm Mode appearances.

### Home & Tasks

| Home dashboard | Tasks |
|---|---|
| ![Zenith Home dashboard](Screenshot_20261209_085509_Zenith.jpg) | ![Zenith Tasks screen](Screenshot_20261209_085505_Zenith.jpg) |
| ![Zenith Quick Action sheet](Screenshot_20261209_085453_Zenith.jpg) | ![Zenith Tasks empty state](Screenshot_20261209_085502_Zenith.jpg) |

### Insights & Screen Time

| Focus insights | Screen Time — Today |
|---|---|
| ![Zenith Focus Insights](Screenshot_20261209_085445_Zenith.jpg) | ![Zenith Screen Time Today](Screenshot_20261209_085430_Zenith.jpg) |

| Screen Time — 7 Days |
|---|
| ![Zenith Screen Time 7 Days](Screenshot_20261209_085437_Zenith.jpg) |

### Profile & Appearance

| Light appearance | Calm Mode |
|---|---|
| ![Zenith Profile Light appearance](Screenshot_20261209_085410_Zenith.jpg) | ![Zenith Profile Calm Mode](Screenshot_20261209_085420_Zenith.jpg) |

| Dark appearance |
|---|
| ![Zenith Profile Dark appearance](Screenshot_20261209_085424_Zenith.jpg) |

---

## Core Capabilities

- **Editorial Light, Midnight Dark & Calm Mode**: Calm Glass aesthetic (`#F6F7FB` canvas, `#5B50F6` violet-indigo primary) with locally bundled `Plus Jakarta Sans`, `Inter`, and `JetBrains Mono` typography. Calm Mode shifts the UI to muted neutral stone/slate tones and hides streak and competitive score metrics.
- **Drift-Free Background Focus Timer (`FocusForegroundService`)**:
  - 1–240 minute custom slider plus `25`, `45`, `60`, and `90` minute presets.
  - Kotlin Coroutine ticker anchored to persisted epoch timestamps (`ActiveTimerSnapshot` in DataStore) so active time stays accurate across lock screen, Doze, pause/resume intervals, process death, and device reboots (`BootRecoveryReceiver`).
  - Live ongoing notification with **Pause / Resume / Finish & Save** controls and completion alert notifications.
  - Midnight-crossing session splitting across exact calendar dates and hours in the session's timezone while preserving one canonical UUID `sessionId` (preventing duplicate session records).
- **Task Manager**: Full Room-backed CRUD, priorities (`Low`–`Urgent`), due dates, categories, subjects, estimated durations, interactive `0–100%` progress sliders, search, filtering, priority/due-date sorting, and separate Pending/Completed sections.
- **Real Focus & Screen-Time Analytics**:
  - Custom Compose `Canvas` bar charts with dynamic Y-axis ticks and tap-to-inspect tooltips.
  - Today (hourly) & 7-Day focus graphs, earlier/legacy focus record entry, session history, and CSV export.
  - Real Android `UsageStatsManager` screen-time analytics (Today / 7 Days, Top 5 / Show All apps with launcher icons, midnight boundary clamping, never fabricated).
- **Streaks, Mood Check-in & Transparent Productivity Score**:
  - Streaks calculated strictly from actual saved daily focus totals meeting your daily goal (preserving historical peak streaks).
  - Transparent `60% Focus / 30% Tasks / 10% Mood` Daily Productivity Score with expandable formula breakdown.
  - Daily mood journal with mood distribution analytics and CSV export.
- **Optional App Blocker (`ZenithAccessibilityService`)**:
  - Searchable list of launchable installed apps via scoped `<queries>`.
  - Mindful full-screen intervention (`BlockingOverlayActivity`) with active countdown and **Return to Focus** action.
  - Automatically disengages when focus ends or pauses; explicitly discloses that Accessibility blocking is voluntary and not tamper-proof.
- **Local-First Ownership**: No account required. Full portable JSON Backup & Restore plus CSV exports via Android Storage Access Framework (zero broad storage permissions).

## Project Architecture

```text
app/src/main/java/com/example/
├── database/       # Room entities, DAOs (idempotent UUID inserts), ZenithDatabase & migrations
├── data/           # SettingsDataStore (ActiveTimerSnapshot), BackupManager, Moshi DTOs
├── repositories/   # FocusRepository, TaskRepository, MoodRepository, BlockedAppRepository
├── domain/         # SessionTimeSplitter (drift-free math & midnight/hour splitting)
├── analytics/      # FocusAnalyticsEngine (daily/weekly/streaks/60-30-10) & ScreenTimeAnalyticsEngine
├── services/       # FocusForegroundService, BootRecoveryReceiver, ZenithAccessibilityService, DailyMaintenanceWorker
├── permissions/    # PermissionManager (Usage Access, Accessibility health, Notifications, launchable apps)
├── notifications/  # NotificationHelper (channels, ongoing timer controls, completion & reminder alerts)
├── utilities/      # TimeFormatters & CSV escaping
└── ui/             # Theme, ViewModel, Canvas Charts, Home, Tasks, FocusTimer, Insights, AppBlocker, Profile
```

## Setup & Build Instructions

### Prerequisites
- Android Studio Ladybug / Meerkat or newer
- JDK 21
- Android SDK (API 26–36.1)

### Local Commands

```bash
# Run JVM & Robolectric automated tests
./gradlew :app:testDebugUnitTest

# Build Debug APK
./gradlew assembleDebug

# Build Release APK (provide KEYSTORE_PATH, STORE_PASSWORD, KEY_PASSWORD env vars)
./gradlew :app:assembleRelease
```

- Debug APK output: `app/build/outputs/apk/debug/app-debug.apk`
- Application ID: `com.zenith.focus` (`minSdk = 26`, Android 8.0 Oreo+)

## CI / Automated Builds

The included `.github/workflows/android-ci.yml` workflow validates the Gradle wrapper, sets up JDK 21 and Android SDK (`platform-tools`, `platforms;android-36.1`, `build-tools;36.0.0`), runs `:app:testDebugUnitTest`, builds `assembleDebug`, verifies the APK file, and uploads `zenith-debug-apk` as a downloadable build artifact.

See [PERMISSIONS_GUIDE.md](PERMISSIONS_GUIDE.md) for detailed Android permission setup instructions and transparency notes.


## Download the Debug APK

The latest successful GitHub Actions build publishes a temporary `zenith-debug-apk` artifact:

1. Open [GitHub Actions](https://github.com/Dev99Vivek/Zenith/actions/workflows/android-ci.yml).
2. Select the latest successful **Zenith Android CI** run.
3. Under **Artifacts**, download `zenith-debug-apk` and extract the APK.
4. Install `app-debug.apk` on an Android 8.0+ device. You may need to allow installation from your browser or file manager.

GitHub Actions artifacts expire after 30 days. A tagged GitHub Release is the better option for a permanent public download; no permanent release is published yet.

## Project Status

- Public source repository and automated Android CI are available.
- CI runs unit/Robolectric tests and builds a debug APK on pushes and pull requests targeting `main` or `master`.
- Ten app screenshots are published in the gallery above; a permanent release APK is not published yet.
- The debug APK is for testing. A separately managed release signing key is required for production distribution and app updates.
