# Care Clock — Android app

Care Clock is a medicine reminder app for Android. It is written in **Kotlin** on the
Android (Java) platform, using the Android SDK, Material Components, `AlarmManager` and a
small local SQLite database.

The app is fully offline: medicines, photos and history stay on the phone.

## Install the ready APK

The built APK is:

```
CareClockAndroid/CareClock-debug.apk
```

1. Copy `CareClock-debug.apk` to the phone (USB cable, Google Drive, email, etc.).
2. Open the file on the phone and allow "Install unknown apps" for the app you used to
   open it (Files, Chrome, etc.).
3. Install and open **Care Clock**.
4. Allow **notifications** when asked. On Android 12+ also allow **alarms and reminders**
   in Settings → Apps → Care Clock → Alarms & reminders (the app shows a shortcut on the
   Settings tab).
5. On some phones also set Battery usage to "Unrestricted" so the reminder is not delayed.

Minimum Android version: **7.0 (API 24)**. Compiled and APK-signed against Android 14 (API 34).
Note: the APK was built and verified in this environment but not launched on a physical phone
here, so check the reminder on your own device after installing.

## Features

| Requirement | Where it is |
|---|---|
| Add medicine in 5 steps: name → time → quantity → food → photo | "+ Add medicine" on Home or Medicines. The wizard always follows that order. |
| Reminder timer / alarm at the chosen time | Daily exact alarm + full-screen alarm screen with **I took it / Snooze / Skip**. |
| Quantity per dose | Step 3: quantity + unit (tablet, capsule, ml, drops, puff, sachet, injection, spoon). |
| Before / after food | Step 4: Before food, With food, After food, No food rule. |
| Medicine photo | Step 5: choose a photo from the phone gallery. It is copied into the app and shown on the alarm screen, medicine card and history detail. |
| Home page monitoring everything | Big clock, today's progress, next dose with countdown, full list of today's doses with status chips. |
| All taken history | History tab: filters for period, medicine and status (Taken is the default), plus double-tap/tap detail with photo. |
| Family control | Family tab: optional 4–8 digit PIN protects adding, editing, pausing and removing medicines, changing settings, changing the PIN and clearing data. Taking/snoozing stays free for the person taking medicine. Every change is written to an activity log. |
| Snooze / missed doses | Snooze length and missed-dose grace time are configurable. A dose not taken in time becomes **Missed**. |
| Pause a medicine | Medicines tab → Pause / Resume. |
| Test reminder | Settings → Send test reminder. |
| Data control | Settings → Clear all data (PIN protected). |

## How to use

1. **Add a medicine** — Home → `+ Add medicine`.
   - Name (and an optional note)
   - Time (12-hour picker; rings every day)
   - Quantity and unit
   - Food rule
   - Photo (can be skipped)
2. **At reminder time** the alarm screen opens even on the lock screen:
   - **I took it** records the exact time.
   - **Snooze** reminds again after the configured minutes.
   - **Skip** records the dose as skipped.
3. **Home** shows what is due, what was taken and what is next.
4. **History** lists every dose, defaulting to the taken ones.
5. **Family control** — set a PIN in the Family tab and turn it on. A family member can
   unlock for a session, make changes, then press **Lock now**.

## Build from source

Requirements: JDK 17, Android SDK (platform 34, build-tools 34.0.0). The project uses the
Gradle 8.7 distribution directly (no wrapper needed).

```powershell
$env:JAVA_HOME='C:\Program Files\Eclipse Adoptium\jdk-17.0.19.10-hotspot'
$env:ANDROID_HOME='C:\Users\surya\android-sdk'
C:\Users\surya\android-build\gradle-8.7\bin\gradle.bat assembleDebug --no-daemon --no-watch-fs
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

`local.properties` points Gradle at the SDK on this machine; edit it for another computer.
File-system watching is disabled in `gradle.properties` because this project lives inside a
OneDrive folder, where the Gradle native file watcher can crash.

## Project layout

```
CareClockAndroid/
├── app/src/main/AndroidManifest.xml
├── app/src/main/java/com/careclock/app/
│   ├── MainActivity.kt        home + navigation + PIN dialogs
│   ├── MedicinesTab.kt        medicine cards, pause/edit/remove
│   ├── HistoryTab.kt          filters and dose history
│   ├── FamilyTab.kt           family control and activity log
│   ├── SettingsTab.kt         snooze/grace, permissions, data
│   ├── AddMedicineActivity.kt 5-step add/edit wizard
│   ├── AlarmActivity.kt       full-screen alarm screen
│   ├── Db.kt                  SQLite schema, medicines, doses, history
│   ├── Reminders.kt           AlarmManager daily + snooze alarms
│   ├── Notifications.kt       notification channel and action buttons
│   ├── Receivers.kt           alarm, action and boot receivers
│   ├── PhotoStore.kt          photo copying and downsampled loading
│   ├── Prefs.kt (Util.kt)     time/food helpers, PIN hashing, settings
│   └── Ui.kt                  shared UI helpers
└── app/src/main/res/          layouts, colours, theme, icons
```

## Notes

- One reminder time per medicine per day. To take the same medicine twice a day, add it
  twice with different times (the history shows a `#id` to tell them apart).
- Reminders are re-scheduled after reboot, app updates, and clock/time-zone changes.
- Android may delay alarms if "Alarms & reminders" is not allowed or if the phone uses
  aggressive battery saving. The Settings tab shows the permission status.
- If a reminder does not ring: check Settings → Notifications (allowed), Settings →
  Alarms & reminders (allowed), and set the app's battery usage to Unrestricted in the
  phone's Android settings.
- There is no PIN recovery. If the family PIN is forgotten, clear the app's data in
  Android Settings → Apps → Care Clock → Storage. This deletes medicines and history.
- Care Clock is a reminder helper, not medical advice.
