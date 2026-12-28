# TingYe · 听夜

I built TingYe for my mom.

My mom often has nightmares that frighten her so much she cries out in her sleep. If no one is there to call out and wake her, she stays trapped in that frightening dream.

I wanted her phone to be able to help when no one was beside her. If it heard her cry out several times, it could play a familiar piece of music to try to wake her.

I know many other people around the world go through nights like these. I’ve made TingYe open source in the hope that it can help them too, and give the people who love them a little peace of mind.

**Fully offline · No ads · Free to use**

Sound detection and alarm playback run entirely on your phone. TingYe has no internet permission and never saves or uploads microphone recordings. Every feature is free, with no account, in-app purchases or subscriptions.

[简体中文](README.md) · **English** · [Download APK](https://github.com/AlexWangDa/TingYe/releases/download/v1.4.0/TingYe-1.4.0.apk) · [Illustrated guide](https://github.com/AlexWangDa/TingYe/releases/download/v1.4.0/TingYe-Guide-en.pdf) · [All releases](https://github.com/AlexWangDa/TingYe/releases)

TingYe is an Android app that plays an alarm after repeated loud sounds at night. The default hours are **22:00 to 07:00**. Once enabled, it plays music after **3 distinct sounds in 10 seconds**. You can change the hours, test the trigger silently and choose from 16 sounds or import multiple audio files. Tap the alert to silence an alarm on the lock screen. You can also set your schedule to start whenever you open TingYe.

<p>
  <img src="docs/screenshots/en-home.png" width="31%" alt="TingYe home and listening hours">
  <img src="docs/screenshots/en-schedule.png" width="31%" alt="Overnight timeline and background settings">
  <img src="docs/screenshots/en-music.png" width="31%" alt="Alarm sound library and preview controls">
</p>

Requires Android 8.0 or later, a microphone and a working speaker. The application ID is `cn.tingye.wakeup`.

## Before using TingYe

Frequent shouting during sleep or difficulty waking up are reasons to speak with a sleep specialist. Trying to wake someone during a sleep terror may increase distress. Ask whether a sound alarm is appropriate for you. See the [Mayo Clinic overview](https://www.mayoclinic.org/diseases-conditions/sleep-terrors/symptoms-causes/syc-20353524) and [NHS guidance on night terrors and nightmares](https://www.nhs.uk/conditions/night-terrors/).

TingYe measures sound levels. It cannot identify a speaker, a nightmare or a sleep condition. It can miss events or play the alarm by mistake, and cannot tell whether you woke up. Do not rely on it as your only safeguard.

## Install and choose a language

Download **TingYe-1.4.0.apk** from the [GitHub release](https://github.com/AlexWangDa/TingYe/releases/tag/v1.4.0). On Android, open the APK and follow the installation prompts. If you granted your file manager permission to install apps, you can turn that permission off afterward.

Tap the **globe** at the top right of the home screen. Choose **System default**, **简体中文** or **English**. By default, a Chinese system uses Simplified Chinese. English is the fallback for other unsupported languages. Android 13 and later also offer a per-app language setting. On older versions, the launcher label may keep the system language.

The official packages through 1.4.0 use the same signing certificate. To keep your preferences, local history and imported sounds, install the new version directly over the old one. An update can stop the listening service. Open TingYe afterward and tap **Resume schedule** if prompted.

## Set up for the night

When you open the home screen, TingYe checks microphone and notification access. If prompted, tap **Settings** to review the missing permissions. Choose **While using the app** for the mic. The status refreshes when you return. With the default settings, you choose when to start listening.

1. Open **Schedule**. Set your local start and end times, which can span midnight, and tap **Save settings**. The two times must differ.
2. Allow notifications and background activity. Under **Schedule**, check **Auto-start and battery**. If background processing is restricted, try Unrestricted. On Android 12 and later, use **Exact alarms** to allow alarms and reminders. Without that access the start may be delayed during sleep.
3. Under **Alarm sound**, lower the phone’s alarm volume first. Tap a title to select it and press play to preview it. Confirm where the sound plays with your usual Bluetooth, headphones and Do Not Disturb settings.
4. Place the phone by your bed with the mic and speaker clear. Tap **Sound test**. Allow microphone access while using the app. Say “ah” a few times, pausing for about a second. Watch the meter and count. You do not need to shout. This test is silent and ends when you leave the page.
5. Tap **Enable schedule** on the home screen. If you opted into auto-start, the schedule starts when you return home after saving. Check for **Listening** or **On standby** before locking the screen. Outside your chosen hours the microphone is released.
6. Test a short daytime schedule first. Set a start a few minutes ahead and an end shortly afterward. Lock the screen, check the status notification, test the alarm at a comfortable volume and check that the mic turns off. Restore your overnight hours afterward.

For manual use, turn off **Use daily schedule**, save and tap **Start listening**. You must stop manual listening yourself.

## Set up auto-start for a family member

[Download the one-page large-print reminder](https://github.com/AlexWangDa/TingYe/releases/download/v1.4.0/TingYe-LargePrint-en.pdf) to keep by the bed.

After setup, open TingYe and look for **Listening** or **On standby**. In standby the mic stays off. The schedule repeats daily while the foreground service is running.

1. Open **Schedule**, leave **Use daily schedule** on, enable **Start on opening TingYe** and tap **Save settings**. Auto-start is off by default on new installations and upgrades from earlier versions.
2. Check the home screen for any issues. Automatic starts require a working, permitted mic, notifications with both **Wake-up alarms** and **Listening status** enabled, and nonzero alarm volume. Correct any warnings and return home. Check that Do Not Disturb allows alarms.
3. **Android 11 and later** offer **Remind after reboot**. Leave this on and allow **Schedule reminders**. After a restart, tap the reminder or open TingYe to restore the schedule. Android restricts microphone access at boot. See the [Android 11 restrictions](https://developer.android.com/about/versions/11/privacy/foreground-services) and [boot receiver rules](https://developer.android.com/about/versions/15/behavior-changes-15#boot-completed).
4. **Android 8–10** offer a separate **Start after reboot** option, off by default. Where allowed, it restores your schedule after a restart. The microphone still operates only within your hours.

<p>
  <img src="docs/screenshots/en-auto.png" width="31%" alt="Schedule auto-start and reboot reminder">
  <img src="docs/screenshots/en-pause.png" width="31%" alt="Confirm a pause or keep the schedule on">
  <img src="docs/screenshots/en-lock.png" width="31%" alt="Large stop button on the lock screen">
</p>

- To silence one alarm, tap **I’m awake**. Within the scheduled hours, listening resumes in 30 seconds.
- For a break, tap **Pause schedule**, then **Confirm pause**. Tap **Keep schedule on** if you pressed it by accident. A confirmed pause lasts until the next visit. Rotating the screen or moving between pages in TingYe will keep it paused.
- To stop future automatic starts, turn off auto-start under **Schedule**, save and confirm. If a session is still running, tap **Disable schedule** on the home screen. Switching to manual mode also cancels auto-start.

## Stop an alarm on the lock screen

<p>
  <img src="docs/screenshots/en-setup.png" width="31%" alt="Permission check on the home screen">
  <img src="docs/screenshots/en-notifications.png" width="31%" alt="Notification settings and test alert">
  <img src="docs/screenshots/en-marches.png" width="31%" alt="Four original instrumental marches">
</p>

- On Home, tap **Access & alerts** or the **Settings** prompt. Check microphone and notification access, **Wake-up alarms** and **Listening status**. After a denial, tap that item to go to system settings.
- Try **Test lock screen stop**, then lock your phone. Within one minute, tap the preview or **I’m awake**. The test notification should disappear. This silent preview can dismiss only itself.
- Use **Send test alert** to check your banner, notification shade or lock screen within 20 seconds. Tap the alert to return home. A test uses no microphone, alarm music or full-screen controls. It leaves active listening alone.
- **While locked, tap the alarm notification to stop the sound. When unlocked, tapping it opens TingYe.** You can also expand the alert and tap **I’m awake** or **Open app**. TingYe does not request authentication to stop an alarm. The [system may still require it](https://developer.android.com/reference/android/app/Notification.Action.Builder#setAuthenticationRequired(boolean)).
- For stop controls over the lock screen, turn on **Alarm on lock screen**. This is off by default. Android 14 and later may also ask for full-screen access. Only real alarms use this page. It does not unlock the phone.
- For missing banners, check **Wake-up alarms**, its importance, pop-up and lock screen settings, and Do Not Disturb. TingYe can check channel importance and app permissions. Manufacturer-specific switches may be hidden from the app. See Android’s [notification channels](https://developer.android.com/develop/ui/views/notifications/channels) and [full-screen intent limits](https://source.android.com/docs/core/permissions/fsi-limits).

## How it works

| Status | Meaning |
| --- | --- |
| Sleep well | No session. Tap the main button to start. |
| On standby | The daily service is waiting. The microphone is off and the app holds no CPU wake lock. |
| Listening | The microphone is active. You can switch apps or lock the screen. |
| Listening paused | The microphone may be muted or busy. Check access and other apps while TingYe retries. |
| Alarm playing | Capture is paused. Tap **I’m awake** on the home screen or notification to silence the alarm. |
| Alarm stopped | After automatic or manual silencing, listening resumes in 30 seconds if still within the scheduled hours. Tap **Resume now** to skip the pause. |
| Schedule paused | Your hours are saved. Tap the main button to resume. With auto-start enabled, reopening TingYe also resumes your schedule. |
| Schedule is off | Automatic start did not complete. Check the permissions and volume prompts. |

With auto-start off, **Disable schedule** cancels future starts and keeps the saved hours. At the end of a scheduled window, audio playback and recording stop. You can edit alarm sounds and trigger settings when the microphone is off.

The trigger accepts 2 to 6 loud sounds within 5 to 30 seconds. A sound needs about 240 ms above the threshold. Brief gaps totaling up to 80 ms are allowed. There must be about 400 ms of quiet before another sound counts. A continuous sound counts only once. Sensitivity 50 corresponds to roughly −30 dBFS, a digital input level that does not measure room loudness in dB SPL.

If speech, television or snoring triggers the alarm, lower sensitivity or increase the required count. If you rarely reach the yellow line, try increasing sensitivity. Always test at the actual distance from your bed.

## Music

The 16 bundled tracks include acoustic instruments, nature sounds, melodies and four original marches. Try **Dawn Fanfare**, **Spring Parade**, **Horizon March** or **Morning Cadence**. The default is **Daybreak Piano**. Previews last up to 22 seconds. The alarm fades in over 6 seconds by default and loops for 30 seconds, 1 minute, 2 minutes or 3 minutes. Vibration is optional on supported hardware. TingYe uses the alarm volume and does not override Do Not Disturb.

Go to **Alarm sound → Import**. Choose MP3, M4A, WAV, OGG or other supported files, up to 100 MiB each. Long-press to select several files if your picker supports it. TingYe skips unreadable files and stores private offline copies under **Mine**. When listening is idle, it selects the first successful import. Deleting the copy leaves the original intact. If the selected file is missing or cannot play, TingYe tries **Morning Marimba**. Preview the opening of any imported track before relying on it.

## Background operation and privacy

A user-started foreground service keeps a visible notification when notifications are allowed. While listening, the app uses a time-limited partial wake lock, which consumes battery. The schedule follows the phone’s local clock and is recalculated after clock and time zone changes. Manufacturer policies, permission changes, other apps, calls, audio routing and system restarts may interrupt operation.

After a restart, force-stop, update or service interruption, open the app and check its status. It can post a reminder when Android allows it. Only Android 8–10 offer an explicit opt-in to start the service at boot. On newer phones tap the reminder or open TingYe. See Android’s [foreground service restrictions](https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start) and [alarm scheduling guidance](https://developer.android.com/develop/background-work/services/alarms/schedule).

The app handles short audio buffers in memory and does not save or upload microphone audio. There is no analytics SDK. Optional history stores start and end times, the alarm count, the most recent 30 alarm times and the last microphone interruption for up to seven sessions. Turning history off clears those entries. Uninstalling removes local settings, history and imported copies.

## Build and test

Open the project in Android Studio or set `ANDROID_HOME` and use JDK 17 or 21 with Android SDK Platform 36 and Build Tools 35.0.0. The included Gradle 8.14.9 wrapper downloads public build dependencies on first use. On Windows use `gradlew.bat`.

```sh
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
./gradlew :app:assembleRelease
```

The debug package uses a separate `.debug` ID. To run device tests, connect a dedicated test device and run `./gradlew :app:connectedDebugAndroidTest`. The audio-input test is opt-in and documented in [test notes](docs/验证记录.md).

Optional framework tests use JDK 21 and Robolectric. Set `uiSdk` to 26, 29, 30, 31, 33, 34, 35 or 36.

```sh
./gradlew -PuiSdk=35 :app:testDebugUnitTest --tests cn.tingye.wakeup.AndroidUiTest --tests cn.tingye.wakeup.ScheduleAndLockTest
```

The release build is unsigned unless you provide your own `TINGYE_KEYSTORE`, `TINGYE_STORE_PASS` and `TINGYE_KEY_PASS` environment variables with the alias `tingye`. A build signed with a different certificate cannot update the official releases. Keep signing keys and passwords private.

## About TingYe

[GitHub repository](https://github.com/AlexWangDa/TingYe) · [About screen](docs/screenshots/en-about.png)

Tap the moon or **TingYe** at the top left of Home, or go to **User guide → About**. This page shows the full repository address, version, credits and licenses. **Copy link** works offline. **Open repository** launches a browser or the GitHub app. Visiting GitHub requires an internet connection.

## License

Copyright (c) 2026 AlexWangDa. Distributed under the [MIT License](LICENSE). Include its copyright and permission notice with copies or substantial portions. See [third-party notices](THIRD_PARTY_NOTICES.md) for the font and Gradle Wrapper.
