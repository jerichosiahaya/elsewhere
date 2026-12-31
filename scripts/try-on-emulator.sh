#!/usr/bin/env bash
# Installs the release build on a running emulator or phone and tries what a user would.
# Usage: scripts/try-on-emulator.sh <folder with the APKs>
# The release build is signed with a throwaway key here. Remove a properly signed copy first.
set -uo pipefail

APKS=$1
OUT=phone
PKG=io.github.jerichosiahaya.elsewhere
SERVICE=$PKG/app.elsewhere.mock.MockLocationService
failures=0
mkdir -p "$OUT"

check() { # check "what should hold" command...
    local what=$1
    shift
    for _ in 1 2 3 4 5 6 7 8 9 10; do
        if "$@"; then
            echo "PASS  $what" | tee -a "$OUT/results.txt"
            return
        fi
        sleep 1
    done
    echo "FAIL  $what" | tee -a "$OUT/results.txt"
    failures=$((failures + 1))
}

shot() { adb exec-out screencap -p > "$OUT/$1.png"; }
location() { adb shell dumpsys location; }
fake_at() { location | grep -q "last location=Location\[gps $1"; }
mocked() { location | grep -A3 'gps provider' | grep -qi 'mock'; }
not_mocked() { ! mocked; }
running() { [ -n "$(adb shell dumpsys activity services "$SERVICE" | grep 'isForeground=true')" ]; }
stopped() { ! running; }
notified() { adb shell dumpsys notification --noredact | grep -q "$1"; }
service() { adb shell am start-foreground-service -n "$SERVICE" -a "app.elsewhere.$1" "${@:2}" > /dev/null; }

screen() { # The names, texts and places of everything on screen, one element per line.
    adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1
    adb shell cat /sdcard/ui.xml | sed 's/<node/\n<node/g'
}
on_screen() { screen | tee "$OUT/screen.txt" | grep -qi -- "$1"; }
center_of() { screen | grep -i "$1" | head -1 | sed -E 's/.*bounds="\[([0-9]+),([0-9]+)\]\[([0-9]+),([0-9]+)\]".*/\1 \2 \3 \4/' |
    awk '{ print int(($1 + $3) / 2), int(($2 + $4) / 2) }'; }
tap() { # Waits for it to appear first.
    local at
    for _ in 1 2 3 4 5 6 7 8; do
        at=$(center_of "$1")
        [ -n "$at" ] && break
        sleep 1
    done
    # shellcheck disable=SC2086
    adb shell input tap $at
}

# --- install -----------------------------------------------------------------------------------
tools=$(find "$ANDROID_HOME/build-tools" -name apksigner | sort -V | tail -1)
release=$(find "$APKS" -name '*release*.apk' | head -1)
keytool -genkeypair -keystore throwaway.jks -storepass android -keypass android -alias a \
    -keyalg RSA -validity 2 -dname CN=test 2> /dev/null
"$tools" sign --ks throwaway.jks --ks-pass pass:android --out "$OUT/test.apk" "$release"
rm throwaway.jks
adb install -r "$OUT/test.apk"
rm "$OUT/test.apk"
adb shell settings put secure location_mode 3
# A freshly started emulator is so busy that its own apps "stop responding", with a dialog on top of ours.
adb shell settings put global hide_error_dialogs 1
for _ in $(seq 24); do
    load=$(adb shell cat /proc/loadavg | cut -d. -f1)
    [ "$load" -lt 4 ] && break
    sleep 5
done
echo "load when starting: $load"
adb logcat -c

# --- not chosen as mock location app yet ---------------------------------------------------------
adb shell am start -W -n "$PKG/app.elsewhere.ui.MainActivity" | tee "$OUT/startup.txt"
sleep 8
shot 1-map
tap 'content-desc="Start"'
check "explains the setup when it is not the mock location app" on_screen 'as mock location app'
shot 2-setup
adb shell input keyevent BACK

# --- start, move, stop ---------------------------------------------------------------------------
adb shell appops set "$PKG" android:mock_location allow
adb shell pm grant "$PKG" android.permission.POST_NOTIFICATIONS 2> /dev/null
sleep 1
tap 'content-desc="Start"'
check "start button starts a foreground service" running
check "GPS is mocked" mocked
check "shows the notification with a Stop button" notified 'Fake location is on'
check "stop button is shown" on_screen 'content-desc="Stop"'
shot 3-running

service START -e lat -6.902481 -e lng 107.618810
check "moves on the fly" fake_at '-6.902481,107.618810'
shot 3b-moved
check "the map shows the new position" on_screen '-6.902481, 107.618810'

adb shell input swipe 500 900 800 1300 400
check "dragging the map offers Move here" on_screen 'text="Move here"'
shot 4-move-here
tap 'text="Move here"'
sleep 2
check "Move here moves the location" bash -c '! adb shell dumpsys location | grep -q "last location=Location\[gps -6.902481,107.618810"'

# --- joystick over another app -------------------------------------------------------------------
adb shell appops set "$PKG" SYSTEM_ALERT_WINDOW allow
service START -e lat -6.902481 -e lng 107.618810
sleep 1
service JOYSTICK
sleep 1
# Not the Settings app: it hides every overlay to protect the user.
adb shell input keyevent HOME
sleep 3
shot 5-joystick-over-home
overlay=$(adb shell dumpsys window windows | grep -A40 "Window{.*$PKG}" | grep -oE '(frame|mFrame)=\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]' | head -1)
echo "overlay window: $overlay" | tee -a "$OUT/results.txt"
read -r left top right bottom <<< "$(echo "$overlay" | grep -oE '[0-9]+' | tr '\n' ' ')"
x=$(((left + right) / 2))
# The pad starts 40dp below the top of the window and is 152dp high.
density=$(adb shell wm density | grep -oE '[0-9]+' | tail -1)
y=$((top + (40 + 76) * density / 160))
adb shell input swipe $x $y $((x + 60 * density / 160)) $y 8000 &
sleep 3
shot 6-joystick-pushed
location | grep -m3 'last location=Location\[gps' | tee "$OUT/moving.txt"
shot 6b-joystick-pushed
wait
location | grep -m3 'last location=Location\[gps' | tee -a "$OUT/moving.txt"
python3 - "$OUT/moving.txt" << 'PY' | tee "$OUT/joystick.txt"
import re, sys
points = [tuple(map(float, m)) for m in re.findall(r'gps (-?[\d.]+),(-?[\d.]+)', open(sys.argv[1]).read())]
lat, lng = points[-1]
east = (lng - 107.618810) * 110600
north = (lat + 6.902481) * 110600
print(f"moved {east:.1f} m east, {north:.1f} m north")
print("STRAIGHT" if east > 1 and abs(north) < 0.5 else "WRONG")
PY
check "pushing the joystick right moves due east" grep -q STRAIGHT "$OUT/joystick.txt"
check "locations carry a speed and a bearing while moving" grep -qE 'vel=|bear=' "$OUT/moving.txt"

# --- other apps ----------------------------------------------------------------------------------
adb shell am startservice --user 0 -n "$SERVICE" > /dev/null
check "the app is still in the foreground service state" running

# --- stop from the notification ------------------------------------------------------------------
adb shell cmd statusbar expand-notifications
sleep 3
if ! on_screen 'text="Stop"'; then # Older versions fold it. Pulling it down opens it.
    read -r x y <<< "$(center_of 'text="Fake location is on"')"
    adb shell input swipe "$x" "$y" "$x" $((y + 500)) 600
    sleep 2
fi
shot 6c-notification
tap 'text="Stop"'
check "the notification button stops it" stopped
adb shell cmd statusbar collapse
service START -e lat -6.902481 -e lng 107.618810
check "starts again" running

# --- crash and stop ------------------------------------------------------------------------------
adb shell am crash "$PKG"
sleep 2
adb shell input keyevent HOME
sleep 1
adb shell am start -n "$PKG/app.elsewhere.ui.MainActivity" > /dev/null
sleep 4
service STOP
check "stops" stopped
check "GPS is handed back after a crash and a stop" not_mocked
adb shell am start -n "$PKG/app.elsewhere.ui.MainActivity" > /dev/null
sleep 2
shot 7-stopped

# --- saved places and night mode -----------------------------------------------------------------
tap 'content-desc="Saved places"'
sleep 2
tap 'text="Save this spot"'
check "asks for a name" on_screen 'text="Cancel"'
adb shell input text Home
tap 'text="Save"'
check "a saved place is listed" on_screen 'text="Home"'
shot 8-places
adb shell input keyevent BACK
adb shell cmd uimode night yes
sleep 3
shot 9-night
tap 'content-desc="Settings"'
sleep 1
shot 10-settings

# --- cost ----------------------------------------------------------------------------------------
adb shell dumpsys meminfo "$PKG" | tee "$OUT/memory.txt" | grep -m1 'TOTAL PSS' || true
adb shell dumpsys gfxinfo "$PKG" > "$OUT/frames.txt"
grep -E 'Total frames|Janky frames:|percentile' "$OUT/frames.txt" | head -6
adb logcat -d > "$OUT/log.txt"
crashes=$(grep -A3 'FATAL EXCEPTION' "$OUT/log.txt" | grep -v 'shell-induced' | grep -c "Exception:\|Error:")
check "no crashes of its own" [ "$crashes" -eq 0 ]

check "never stops responding" bash -c "! grep -q 'ANR in $PKG' $OUT/log.txt"
if grep -q "ANR in $PKG" "$OUT/log.txt"; then
    adb root && sleep 3 && adb shell 'cat /data/anr/*' > "$OUT/anr.txt"
fi

cat "$OUT/results.txt"
exit "$failures"
