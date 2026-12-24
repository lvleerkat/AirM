# AirM architecture

```
Front camera -> HandTracker (CameraX + MediaPipe) -> HandTrackingService
             -> GestureEngine (pure Kotlin) -> GestureBus -> AirMAccessibilityService
```

| Part | Role |
|---|---|
| `service/HandTracker` | Camera frames to 21 hand landmarks |
| `engine/GestureEngine` | Landmarks to cursor position and gesture events |
| `service/HandTrackingService` | Foreground service that owns the camera and engine |
| `bus/GestureBus` | In-process state and events |
| `service/AirMAccessibilityService` | Cursor, buttons, injected touches, Back/Home/Recents |
| `service/ControlBar` | The on-screen buttons |
| `service/MediaControls` | Volume and media keys |

The engine runs on its own thread; the accessibility service works on the main thread.

Safety: no input is injected while disarmed. `DragEnd` and `PinchEnd` are always delivered so nothing stays held.
