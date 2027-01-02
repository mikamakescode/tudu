# TUDU for Android

A native Android app (Kotlin + Jetpack Compose) for your own TUDU server. It
talks to the same JSON API as the web app.

- **Works offline.** Your tasks are kept on the phone. Anything you add, tick
  off, move or delete without a connection is saved and sent to your server
  as soon as it can be reached.
- **Syncs** when you open the app, when you pull down on a list, and in the
  background about every 15 minutes.
- **Reminders** are ordinary Android notifications, set from each task's
  reminder time, so they ring even when the app is closed or the phone is
  offline. "Done" and "In 10 min" work right from the notification.
- **Today** (step through days) with Someday (tasks without a date) at the bottom, **Week**, **Projects**, a task
  editor (date, time, how long, reminder, priority, project, repeat, notes,
  steps) and **Settings** (light, dark or follow the phone; highlighter colour).
- **Home-screen widget** with today's appointments and tasks. Tick tasks off
  right there; tap the + to add one.
- **Quick add** from the widget, a long press on the app icon ("Add task"), or
  the "Add task" tile in the quick settings panel.
- **Week**: hold a task and drag it to another day, or up and down to reorder.
- **Calendar**: Day by the hour (hold an appointment to move it), Month and Agenda. Appointments
  with repeats, reminders that ring on the phone, colours, tags and guests ([more](../docs/calendar.md)).
- **Timer** on any task (in its editor): a running clock on Today and in a
  notification, counting down the planned time, with a ring when it's up.
- **Morning summary**: a notification with the day's appointments and tasks,
  at a time you pick in Settings (or off).
- **Black** look: plain black with greys, no pictures behind the page.
- **Analogue** look: an old leather diary on yellowed paper, besides Light,
  Dark and Auto.
- Share text from another app to TUDU: each line becomes a task under Someday, at the bottom of Today.
- Typing shortcuts work like on the web: `Dentist 14:30 45m #health`. Or tap the clock on the line to pick the time and how long it takes.

Not in the app yet: labels editing. It stays available in the web app.

## Install it with Obtainium

[Obtainium](https://github.com/ImranR98/Obtainium) installs apps straight from
GitHub releases and tells you when there's an update.

1. On your phone, install Obtainium. The easiest way is to download the newest
   `app-...-release.apk` from
   <https://github.com/ImranR98/Obtainium/releases/latest> and open it. Android
   will ask you to allow installing apps from your browser: allow it.
2. Open Obtainium and tap **Add App** at the bottom.
3. In **App Source URL**, type `https://github.com/mikamakescode/tudu` and tap
   **Add**.
4. Tap **Install**. Android asks once more if Obtainium may install apps:
   allow it, then tap **Install** again.
5. Open TUDU. Type your TUDU address (for example `tudu.tdgs.org`), your user name and
   password, and tap **Log in**.
6. To get reminders, open **Settings** (the cog at the top right) and tap
   **Turn on reminders**.

Obtainium checks for new versions on its own and shows a notification when an
update is ready. Tap it, then **Update**.

## Making a release (for the maintainer)

Each GitHub release builds the app and attaches the APK to the release, which
is what Obtainium looks for.

1. On GitHub, open **Releases** → **Draft a new release**.
2. Make a tag like `v0.3.0` (numbers only; it becomes the app's version),
   give it a title and press **Publish release**.
3. Wait a few minutes. The **Android** workflow adds `tudu-0.3.0.apk` to the
   release.

The tests run here too, but a failing one only shows a warning on the run and
doesn't hold back the APK. On pull requests and on `main` it fails the run.

### Signing key

Android only installs an update if it's signed with the same key as the
installed app, so every release is signed with one key kept in the
repository's GitHub secrets:

| Secret | What it is |
| --- | --- |
| `TUDU_KEYSTORE_BASE64` | The keystore file, base64-encoded |
| `TUDU_KEYSTORE_PASSWORD` | The keystore's password |
| `TUDU_KEY_ALIAS` | The key's name in the keystore |
| `TUDU_KEY_PASSWORD` | The key's password |

Keep a copy of the keystore and its passwords somewhere safe. If it's lost,
the next release can't update the installed app; you'd have to uninstall it
and install again.

To make a key (needs Java):

```sh
keytool -genkeypair -v -keystore tudu.jks -alias tudu -keyalg RSA -keysize 4096 -validity 36500
base64 -w0 tudu.jks   # paste this into TUDU_KEYSTORE_BASE64
```

## Building it yourself

You need JDK 17 and the Android SDK (Android Studio has both).

```sh
cd android
./gradlew :app:testDebugUnitTest   # tests, and screenshots in app/build/screenshots
./gradlew :app:assembleDebug       # app/build/outputs/apk/debug/app-debug.apk
```

The debug build installs next to the real app as "TUDU" with the id
`io.github.mikamakescode.tudu.debug`.
