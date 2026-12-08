# ZENITH — Android Permission Setup Guide

ZENITH follows least-privilege Android design. Core features (Focus Timer, Task Management, Focus Analytics, Streaks, Mood Tracking, CSV Export, JSON Backup/Restore) work immediately without mandatory permissions or accounts. Optional system permissions unlock enhanced functionality below.

---

## 1. Notifications (`POST_NOTIFICATIONS` — Android 13+)

- **Why it is used**: Displays the ongoing Focus Timer countdown notification (with quick Pause/Resume/Stop buttons) and notifies you when a focus session finishes or an optional daily reminder triggers.
- **How to enable**:
  1. Start your first focus session in Zenith and tap **Allow** on the system prompt, or
  2. Go to **Profile → Notifications → Open Notification Settings** and enable notifications for **Zenith**.

---

## 2. Usage Access (`PACKAGE_USAGE_STATS` — Optional, for Screen-Time Analytics)

- **Why it is used**: Reads actual on-device foreground app usage events via Android `UsageStatsManager` for Today / 7-Day screen-time charts and Top Apps breakdowns. Zenith **never fabricates usage data** when this permission is off.
- **How to enable**:
  1. Open **Insights → Screen Time** (or **Profile → Permissions → Usage Access**).
  2. Tap **Open Usage Access Settings**.
  3. Find **Zenith** in the list and enable **Permit usage access**.
  4. Return to Zenith and tap the refresh icon.

---

## 3. Accessibility Service (`BIND_ACCESSIBILITY_SERVICE` — Optional, for App Blocking)

- **Why it is used**: Detects when a user-selected distracting app enters the foreground **strictly while a Zenith focus session is actively running**, displaying a calm full-screen reminder with a **Return to Focus** button. Blocking automatically disengages the moment your focus timer pauses, completes, or stops.
- **How to enable**:
  1. Open **Profile → Configure App Blocker** (or tap **Set Up Optional App Blocker** on the Timer screen).
  2. Tap **Open Accessibility Settings**.
  3. Locate **Installed apps** (or **Downloaded apps**) → **Zenith Focus Blocker**.
  4. Toggle the service **On** and confirm the Android disclosure dialog.
  5. Return to Zenith to verify the badge shows **Accessibility Active**.

### Important Transparency Notice
Accessibility-based app blocking is a **voluntary mindful friction tool**, not a tamper-proof parental or enterprise lock. On standard Android devices, it can always be bypassed by disabling Accessibility permission in Android Settings or force-stopping Zenith. If the Accessibility service is disabled or disconnected, Zenith clearly displays its real status and never claims apps are being blocked.

---

## 4. Storage & Backups (Zero Broad Storage Permissions)

Zenith does **not** request `READ_EXTERNAL_STORAGE`, `WRITE_EXTERNAL_STORAGE`, or `READ_MEDIA_*`. All CSV exports and JSON Backup/Restore operations use Android's zero-permission **Storage Access Framework (SAF)** file picker so you choose exact files safely.
