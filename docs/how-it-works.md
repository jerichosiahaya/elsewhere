# How it works

Elsewhere uses only public Android features. There is no root, no patching of other apps and no hiding.

| What you see | What does it |
| --- | --- |
| Fake location | `ACCESS_MOCK_LOCATION` in the manifest makes the app selectable under **Developer options > Select mock location app**. Then `LocationManager.addTestProvider`, `setTestProviderEnabled` and `setTestProviderLocation` replace the `gps`, `network` and `fused` providers. |
| Is it the chosen app? | `AppOpsManager.checkOpNoThrow(OPSTR_MOCK_LOCATION)`. Without it every test provider call throws `SecurityException`. |
| Speed and accuracy | Fields on each `Location`. A location without accuracy, time and elapsed time counts as incomplete and is refused. |
| Runs behind other apps | A foreground service of type `specialUse`. It has no time limit, and unlike type `location` it doesn't need the location permission. |
| Stop from the notification | A notification action with `PendingIntent.getForegroundService`. Android 13 and later ask for `POST_NOTIFICATIONS` first. If refused, everything else still works. |
| Joystick over other apps | A `TYPE_APPLICATION_OVERLAY` window, which needs **Appear on top** (`SYSTEM_ALERT_WINDOW`). |
| Moves straight, no jumps | Great circle steps by meters and bearing (`LatLng.moved`). Adding fixed degrees instead makes east and west too fast away from the equator, and breaks at the 180 degree line. |
| Nothing stuck after a crash | Test providers live in the system and outlast the app. The app removes them on a crash, and again at the next start if the process was killed. |
| Home screen widget | `AppWidgetProvider`. Tapping a widget is one of the cases where Android lets an app start a foreground service from the background. |
| Import and export | GPX waypoints through the system file picker, so no storage permission. |
| Map | [osmdroid](https://github.com/osmdroid/osmdroid) with OpenStreetMap tiles. |

## Why osmdroid

It needs no API key, no account and no AndroidX, and adds only a few hundred kilobytes. The catch is that its
repository was archived in 2024, so it gets no more updates. MapLibre with OpenFreeMap tiles is the maintained choice
without a key, but it brings native libraries of several megabytes. The map is only used in `ui/`, so it can be swapped.

OpenStreetMap's public tile server is meant for light use. An app with many users needs
[another tile source](https://operations.osmfoundation.org/policies/tiles/).

## Mock locations are visible

Android marks every location sent this way, and any app can read that mark with `Location.isMock()`. Games, ride hailing
and attendance apps often check it, and may block an account. Elsewhere is for testing and doesn't try to get around it.

## Limits

- With the screen off, Android may let the phone sleep. Updates then pause until it wakes.
- Google's location service blends in Wi-Fi and mobile signals. If an app flips between the real and the fake position,
  turn off **Settings > Location > Location services > Wi-Fi scanning** and Bluetooth scanning.
- Some apps don't allow other apps to draw over them. The joystick is hidden there.

## Sources

- [LocationManager](https://developer.android.com/reference/android/location/LocationManager)
- [Location.isMock](https://developer.android.com/reference/android/location/Location#isMock())
- [Foreground service types](https://developer.android.com/develop/background-work/services/fgs/service-types)
- [Starting a foreground service from the background](https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start)
- [Android 15 changes to overlays and edge to edge](https://developer.android.com/about/versions/15/behavior-changes-15)
