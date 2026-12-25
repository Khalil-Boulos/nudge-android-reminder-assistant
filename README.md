# Nudge

A personal reminder and task assistant for Android. Write what you need to do in plain English, and Nudge reminds you
at the right moment and keeps coming back until you have dealt with it.

Nudge works completely offline. It has no account, no ads, no paid services, and no permission to use the internet.

## What it does

**Reminders**
- Date, time, several times a day, or a task for the whole day
- Repeats daily, weekly on chosen weekdays, monthly (same date or "last Friday"), yearly, or every few days, weeks or months
- Four priorities, each with its own sound, vibration and follow-up rhythm
- Heads-up reminders before the due time
- Snooze for 5, 10, 15 or 30 minutes, or any other length; complete, skip, or move to another day
- Follow-ups until the task is done: every 5 minutes for urgent tasks, every 2 hours for low priority (all adjustable)
- Quiet hours, which hold back follow-ups but never a reminder you set yourself
- Urgent reminders fill a locked screen like an alarm clock and ring for up to two minutes at a time

**Everything around them**
- Dashboard with today's progress, a timeline of the day, overdue and upcoming tasks, habits and suggestions
- Tasks by category, with search, filters, checklists and notes
- Habits with flexible schedules, daily targets, streaks and statistics
- Calendar with a dot for every open task, a day schedule and upcoming deadlines
- Quick capture from the dashboard, the app icon, Quick Settings, the share menu or selected text, typed or spoken
- Morning briefing and evening check-in
- Light and dark theme, optional wallpaper colors, tablet layout
- Backup and restore, automatic backups to a folder of your choice, CSV export
- App lock, hidden reminder texts on the lock screen, blocked screenshots

## Install

[Build the APK](#build), copy it to the phone, open it, and allow installing from that source when Android asks.
Android 8.0 or newer is required.

The first screens ask for the permission to send notifications. For the best result also allow background work there.
**Settings → Reliable reminders** shows at any time whether something is in the way, and can send a test reminder.

## Build

Requirements: JDK 17 or newer and the Android SDK with platform 37.2. Android Studio installs both.

```bash
# Tell Gradle where the SDK is, unless ANDROID_HOME is set or Android Studio has done it already
echo "sdk.dir=/path/to/Android/sdk" > local.properties

./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleRelease      # app/build/outputs/apk/release/app-release.apk
./gradlew testDebugUnitTest    # all tests
./gradlew installDebug         # onto a connected phone
```

The debug version has its own package name (`com.nudge.app.debug`) and can be installed next to the release version.

### Signing

`assembleRelease` signs with the key described in `keystore.properties` in the project root:

```properties
storeFile=nudge-release.jks
storePassword=…
keyAlias=nudge
keyPassword=…
```

Without that file it uses the debug key, so the build still produces an APK that can be installed. Keep the keystore and
its password safe and out of version control: Android only accepts an update that is signed with the same key.

## How it is built

Kotlin, Jetpack Compose with Material 3, Room, DataStore, WorkManager, Navigation Compose, view models with `StateFlow`.
One module, with dependencies pointing in one direction:

| Package | Contents |
|---|---|
| `domain` | Models and rules in plain Kotlin: recurrence, alert planning, streaks, the language parser. No Android code. |
| `data` | Room database, settings, backup and export |
| `reminders` | The reminder engine, alarms, notifications, broadcast receivers |
| `ui` | Screens and view models, one package per area |
| `platform`, `work`, `di` | Permissions and system screens, background jobs, object wiring |

### How reminders stay reliable

- The database is the only source of truth. `ReminderEngine.sync()` works out what is due, shows it, and sets **one**
  system alarm for whatever comes next. It can run at any time, any number of times, with the same result.
- It runs on every alarm, after a restart, after an update, when the clock, the time zone or the alarm permission changes,
  whenever the app starts, and once an hour as a safety net.
- Alarms are exact (`setExactAndAllowWhileIdle`, `setAlarmClock` for urgent tasks), with an inexact fallback should Android
  withhold the permission.
- When an alarm goes off, the very first step is to set another one five minutes ahead. Should Android stop the app before
  the work is done, that one carries on. Normally it is replaced a moment later.
- Every task has exactly one notification, so a follow-up replaces the previous one instead of adding to it.
- A reminder stays on screen until it is answered or swiped away. If anything else removes it, such as a restart or an app
  update, Nudge puts it back without a sound. One that was swiped away returns with its next follow-up.
- Dates and times are stored as local wall-clock time. 8 AM stays 8 AM after a flight or a daylight saving change.
- A habit reminder belongs to its day. Answered or snoozed past midnight, it still counts for the day before.
- Between a restart and the first unlock the database is still encrypted. Nudge then shows a neutral notice at the times it
  has remembered, and the actual reminder as soon as the phone is unlocked.

### Tests

The tests run on the computer, with Robolectric where Android is needed. They cover the domain rules, the database, the
engine with its alarms and notifications, and every screen on a real database.

```bash
./gradlew testDebugUnitTest -PrecordScreenshots   # also writes images of all screens to app/build/screenshots
```

They run on Android 14 by default. To use another version, change `sdk` in `app/src/test/resources/robolectric.properties`.
They pass on Android 8, 12, 13, 14 and 16.

## Permissions

| Permission | Reason |
|---|---|
| Notifications | Showing reminders |
| Exact alarms | Reminders on the minute |
| Full-screen notifications | Urgent reminders on a locked phone |
| Run at startup | Setting the alarms again after a restart |
| Ignore battery optimization (optional) | Keeping the phone from putting Nudge to sleep |
| Vibrate, keep awake | Alerting, and finishing the work of an alarm |
| Biometrics | The optional app lock |

## Known limits

- The interface and the language parser are English only.
- After a *force stop* in the system settings, Android blocks every alarm of an app until it is opened again. No app can
  work around that.
- Some manufacturers (Xiaomi, Huawei, Samsung, OnePlus and others) stop background apps more aggressively than Android
  itself. Settings → Reliable reminders says what to change on the phone at hand.
- Voice input uses the speech recognition installed on the phone. Depending on that app it may need the internet.
- Backups are not encrypted, and there is no synchronization between devices.
- For a release on Google Play, the exact alarm and battery permissions have to be declared as core features of a reminder
  app.

## License

The typeface Onest is included under the SIL Open Font License 1.1 (`app/src/main/assets/licenses/onest.txt`).
