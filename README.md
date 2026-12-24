# AirM

AirM lets you control your Android phone with air hand gestures seen by the front camera. It drives a cursor and performs real taps on whatever app is open, using Android's AccessibilityService. Everything runs on the phone: AirM has **no internet permission** and never saves or sends camera frames.

## Gestures

| Gesture | Action |
|---|---|
| Horns: index and little finger up (hold 1 second) | Arm / disarm (nothing is clicked while disarmed) |
| Point and move | Move the cursor |
| Quick pinch | Tap |
| Pinch and hold | Long press |
| Pinch and move | Drag, scroll, swipe |
| Two fingers | Back |
| Three fingers | Show or hide the on-screen buttons |
| Four fingers (thumb folded) | Recents |
| Open palm (hold 1 second) | Home |

## On-screen buttons

Three buttons sit on the right edge (or the left, in Settings): **up**, **mode** and **down**. The mode button cycles through scroll, media and zoom controls, and AirM remembers your choice.

| Button | Scroll mode | Media mode | Zoom mode |
|---|---|---|---|
| Top | Scroll up | Volume up | Zoom in |
| Bottom | Scroll down | Volume down | Zoom out |
| Rewind | hidden | Previous track (hold the pinch to rewind) | hidden |
| Play/pause | hidden | Play or pause | hidden |
| Fast forward | hidden | Next track (hold the pinch to fast forward) | hidden |

Not all media apps are supported.

## Settings

| Setting | What it does |
|---|---|
| Camera zone | Where you hold your hand: **Full** (middle of the camera view), **Bottom**, **Bottom left** or **Bottom right**. The bottom zones are lower and need less movement. |
| Horizontal / vertical sensitivity | Higher means less hand movement to cross the screen |
| Smoothing | Higher is steadier, lower is quicker |
| Pinch closes / opens | How tight a pinch must be, and how far you open to release |
| Hand | Accept any hand, only the left or only the right |
| Scroll distance | How far each scroll button press moves |
| Auto-disarm | Time without a hand before AirM disarms, 5 to 120 seconds (10 by default) |
| Button side | Side buttons on the left or right |
| Colours | Separate button, cursor and app colours, or one colour for all |
| Status text | Turn off to hide all words drawn over other apps |
| Hand preview | Optional visual aid (off by default) |

Angle your hand slightly to the side if you get accidental taps.

**Reset all settings** restores the defaults.

## Set up

1. Open **AirM** and tap **Grant** for Camera and Notifications.
2. Tap **Open settings** next to *Accessibility service* and turn on **AirM**.
   - **Toggle greyed out?** Open **App info**, tap the three dots, then **Allow restricted settings**.
3. Prop the phone up so the front camera can see your hand, 40–70 cm away.
4. Tap **Start AirM**, then hold up horns to arm.

## Building

GitHub Actions builds the app. In your repository open **Actions**, choose **Build APK (test)**, press **Run workflow**, then download the `airm-apk` artifact. It is a small release build signed with a temporary key, so uninstall the previous build before installing a new one.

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
