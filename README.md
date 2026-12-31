# Elsewhere

A small Android app that makes your phone report a location you choose, for testing apps that use GPS.
No ads, no account, no tracking, no root. The app is about 240 KB.

<img src="docs/screenshot.webp" width="270" alt="Map with the fake location in the middle, coordinates and a stop button at the bottom">

- Drag the map or type coordinates, then press start
- Move the location while it runs
- Floating joystick over other apps, from 1 to 300 km/h
- Saved places, with GPX import and export
- Home screen widget, and a Stop button in the notification
- Speed, accuracy and altitude in every location

Needs Android 11 or later.

## Install

1. Download the APK from [Releases](../../releases) and open it on your phone. Android asks you to allow installs from
   that app first.
2. Turn on Developer options: tap **Build number** seven times. On Samsung it's under
   **Settings > About phone > Software information**.
3. In **Developer options**, tap **Select mock location app** and pick Elsewhere.
4. Open Elsewhere, choose a spot and press start.

To get your real location back, press stop.

Other apps can see that a location is mocked, and some block it. See [how it works](docs/how-it-works.md).

## Build

Open the folder in Android Studio, or with the Android SDK and Java 21:

```sh
./gradlew assembleDebug
adb install app/build/outputs/apk/debug/app-debug.apk
```

`./gradlew testReleaseUnitTest` runs the unit tests. `scripts/try-on-emulator.sh` drives the installed app on an emulator,
which GitHub Actions does for Android 11, 15 and 16.

## Control it from a computer

```sh
SERVICE=io.github.jerichosiahaya.elsewhere/app.elsewhere.mock.MockLocationService
adb shell am start-foreground-service -n $SERVICE -a app.elsewhere.START -e lat -6.175392 -e lng 106.827153
adb shell am start-foreground-service -n $SERVICE -a app.elsewhere.STOP
```

Send START again with other coordinates to move. Ordinary apps can't send these commands.

## License

[MIT](LICENSE).

The app includes [osmdroid](https://github.com/osmdroid/osmdroid) and the Kotlin standard library, both under the Apache
License 2.0. The full texts are in [licenses.txt](app/src/main/assets/licenses.txt), which is also inside the APK.
Map data © [OpenStreetMap](https://www.openstreetmap.org/copyright) contributors, under the Open Database License.
