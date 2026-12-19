# Shuuchuu （集中） Privacy Policy

**Effective date:** December 18, 2026
**App:** Shuuchuu (`com.shuuchuu.app`) for Android
**Developer:** Ardhi Imron Sholihin
**Privacy contact:** [INSERT DEVELOPER EMAIL HERE — must be replaced before publishing]

## Summary

Shuuchuu is a focus timer that runs entirely on your device. The app
**does not hold the internet permission**
(`android.permission.INTERNET` is not declared), has no server, asks
for no cloud account, shows no ads, and includes no third-party analytics,
tracking, or crash-reporting SDKs. We do not collect, transmit, sell,
or share any personal data — the app is technically unable to send
data anywhere.

## Data stored on your device

To run the focus cycle and its statistics, Shuuchuu stores the
following **only in the app's internal storage on your device**:

- Focus session history (phase mode, start/end time, duration,
  clean/cancelled status, EXP earned).
- Daily summaries (focus minutes, completed blocks, streak, EXP).
- Daily app-usage summaries consisting of app package names and total
  foreground duration, used for screen-time statistics and blocklist
  suggestions. These are only created if you enable Usage Access.
- Per-app rules you choose yourself (blocked / notifications held /
  exception).
- Duration presets, bedtime-preparation schedule, theme, and other
  preferences.
- The most recent crash log (time, app version, and technical stack
  trace) if the app crashes, stored only on the device so you can
  copy/share it yourself from the Permission Status menu. This log is
  never sent automatically anywhere.
- A numeric count of notifications held during a session. Notification
  content is never read or stored (see below).
- An optional local account profile you create yourself under
  Rules → Account: display name, email address, and a profile photo
  you pick (copied into the app's internal storage). The profile is
  preparation for a future sync feature; for now it is stored only on
  your device, there is no password, and no profile data is sent
  anywhere.

This data never leaves your device. Android cloud backup is disabled
for this app (`allowBackup=false`), so Shuuchuu data is not uploaded
to your Google Drive backup either.

## Device permissions and why they are used

Every permission is optional and enabled step by step by you, after an
in-app explanation. The basic timer works with no permissions at all.
Each permission is used only on-device:

- **Usage Access** (`PACKAGE_USAGE_STATS`) — detects which app is in
  the foreground during an active session so apps on your blocklist
  can be intercepted, and computes screen-time summaries in the
  Statistics tab.
- **Display Over Other Apps** (`SYSTEM_ALERT_WINDOW`) — shows the
  full-screen black rest screen during Screen-Free Rest, Transition,
  and Bedtime Preparation phases, and the intercept when a blocked app
  is opened during Focus. Incoming phone calls and system alarms
  always take priority and are never blocked.
- **Notification Access** (notification listener) — holds distracting
  notifications during a session and counts **how many** there were.
  Shuuchuu never reads, records, or stores notification titles,
  message content, or senders.
- **Notifications** (`POST_NOTIFICATIONS`) — the running-session
- **Live Updates** (`POST_PROMOTED_NOTIFICATIONS`, Android 16+) — shows the session timer chip in the status bar; can be turned off per app in system settings.
  notification, phase-transition alarms, bedtime-preparation reminders, and the daily focus
  soft-cap reminder.
- **Exact Alarms** (`SCHEDULE_EXACT_ALARM`) — starts the
  bedtime-preparation reminder and lock exactly at the time you
  scheduled. If denied, the app falls back to inexact alarms.
- **Do Not Disturb access** (`ACCESS_NOTIFICATION_POLICY`, optional) —
  silences the device during rest/sleep phases if you enable it, then
  restores your previous setting exactly.
- **Phone State** (`READ_PHONE_STATE`, optional) — detects incoming
  calls so the lock screen steps aside automatically. Phone numbers
  are never read or stored.
- **Run at Boot** (`RECEIVE_BOOT_COMPLETED`) — restores a running
  session and reschedules the bedtime reminder after a restart.
- **Vibration** (`VIBRATE`) — haptic patterns marking phase changes.
- **Wake lock** (`WAKE_LOCK`) — keeps the strict-discipline lock-mode flip sensor/timer running, timed out at max 30 minutes.
- **Foreground service** — keeps the phase countdown and lock screen
  running during a session you started yourself, with an always-visible
  persistent notification.

Shuuchuu does not use an accessibility service, does not act as a
device administrator, and does not request access to your full
installed-app list (`QUERY_ALL_PACKAGES`).

## Deleting your data

You are in full control:

- **Rules → Data & Privacy → Delete All Data** permanently erases all
  session history, statistics, app rules, custom presets, the local
  account profile including its photo, and preferences from the
  device.
- Clearing the app's storage in Android Settings, or uninstalling
  Shuuchuu, also removes everything.

Because there is no cloud account and no server, there is no data you need
to ask us to delete.

## Children

Shuuchuu is a general-audience productivity app and is not directed at
children under 13. Because the app collects no data from anyone, no
children's data is collected, processed, or stored.

## Policy changes

If a future version adds features that change how data is handled,
this policy will be updated at the same page with a new effective
date before that feature ships.

## Contact

Privacy questions: [INSERT DEVELOPER EMAIL HERE].
