# AirM

AirM lets you control your Android phone with air hand gestures seen by the front camera. It drives a cursor and performs real taps on whatever app is open, using Android's AccessibilityService. Everything runs on the phone: AirM has **no internet permission** and never saves or sends camera frames.

## Gestures

| Gesture | Action |
|---|---|
| Fist | Arm / disarm (nothing is clicked while disarmed) |
| Point and move | Move the cursor |
| Quick pinch | Tap |
| Pinch and hold | Long press |
| Pinch and move | Drag, scroll, swipe |
| Two fingers | Back |
| Three fingers | Home |
| Four fingers (thumb folded) | Recents |
| Open palm | Show or hide the on-screen buttons |

## On-screen buttons

Three buttons sit on the right edge: **up**, **mode** and **down**. The mode button switches between scroll and media controls, and AirM remembers your choice.

| Button | Scroll mode | Media mode |
|---|---|---|
| Up / plus | Scroll up | Volume up |
| Down / minus | Scroll down | Volume down |
| Rewind | hidden | Previous track (hold the pinch to rewind) |
| Play/pause | hidden | Play or pause |
| Fast forward | hidden | Next track (hold the pinch to fast forward) |

Not all media apps are supported.

## Set up

1. Open **AirM** and tap **Grant** for Camera and Notifications.
2. Tap **Open settings** next to *Accessibility service* and turn on **AirM**.
   - **Toggle greyed out?** Open **App info**, tap the three dots, then **Allow restricted settings**.
3. Prop the phone up so the front camera can see your hand, 40–70 cm away.
4. Tap **Calibrate** and follow the three steps.
5. Tap **Start AirM**, then make a fist to arm.

## Building

GitHub Actions builds the app. In your repository open **Actions**, choose **Build APK (debug)**, press **Run workflow**, then download the `airm-apk` artifact. It installs as "AirM Debug" (`com.melhive.airm.debug`).

`release.yml` publishes a signed release on every push to `main`, but only if the repository secrets `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD` and `KEY_PASSWORD` are set (key alias `airm`). To create a key:

```bash
keytool -genkeypair -v -keystore airm-release.jks -alias airm \
  -keyalg RSA -keysize 4096 -validity 10000
base64 -w0 airm-release.jks
```

Keep a private backup of the key and password. Updates must be signed with the same key.

## Privacy

- No `INTERNET` permission, and CI checks the APK for it.
- AirM does not read what is on your screen.
- Camera frames are processed in memory by MediaPipe and dropped immediately.
- AirM writes no logs of its own. Android and MediaPipe may still write system log messages.
- No analytics, no accounts, no cloud.

## Credits

The architecture follows the pattern of Google's open-source [Project Gameface](https://github.com/google/project-gameface) (Apache-2.0). Hand tracking uses [MediaPipe](https://developers.google.com/mediapipe) (Apache-2.0).
