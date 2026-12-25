#!/usr/bin/env bash
# Runs on the emulator: installs SoulSeen, feeds it real notifications and a real
# statuses folder, then captures what a person would see. Fails loudly.
set -uo pipefail
OUT="${1:-shots}"
API="${2:-unknown}"
mkdir -p "$OUT"
PKG=com.soultechnologies.soulseen
COMP="$PKG/com.soultechnologies.soulseen.ListenerService"

adb wait-for-device
echo "booted; settling"
sleep 8
adb shell settings put global window_animation_scale 0 >/dev/null 2>&1 || true
adb shell settings put global transition_animation_scale 0 >/dev/null 2>&1 || true
adb shell settings put global animator_duration_scale 0 >/dev/null 2>&1 || true

APK=""
if [ -n "${SIGNED_APK_URL:-}" ]; then
  if curl -fsSL -o /tmp/signed.apk "$SIGNED_APK_URL"; then
    APK=/tmp/signed.apk
    echo "using the signed release APK"
  fi
fi
if [ -z "$APK" ]; then
  APK=release/app-debug.apk
  echo "using the debug APK"
fi
adb install -r -t "$APK" || { echo "FAIL: the app did not install"; exit 1; }

adb shell pm grant "$PKG" android.permission.READ_EXTERNAL_STORAGE >/dev/null 2>&1 || true
adb shell pm grant "$PKG" android.permission.WRITE_EXTERNAL_STORAGE >/dev/null 2>&1 || true
adb shell pm grant "$PKG" android.permission.POST_NOTIFICATIONS >/dev/null 2>&1 || true

# Notification access, the way the system grants it.
adb shell cmd notification allow_listener "$COMP" >/dev/null 2>&1 || true
sleep 2
ENABLED=$(adb shell settings get secure enabled_notification_listeners | tr -d '\r')
case "$ENABLED" in
  *soulseen*) echo "notification access: granted" ;;
  *)
    echo "notification access: granting through settings"
    adb shell settings put secure enabled_notification_listeners "$COMP" >/dev/null 2>&1 || true
    adb shell am force-stop "$PKG" >/dev/null 2>&1 || true
    sleep 1
    ;;
esac

# The folder WhatsApp leaves its statuses in.
adb shell mkdir -p /sdcard/WhatsApp/Media/.Statuses >/dev/null 2>&1 || true
adb push tools/samples/status-1.jpg /sdcard/WhatsApp/Media/.Statuses/seen-1.jpg >/dev/null || true
adb push tools/samples/status-2.jpg /sdcard/WhatsApp/Media/.Statuses/seen-2.jpg >/dev/null || true
adb push tools/samples/status-3.mp4 /sdcard/WhatsApp/Media/.Statuses/seen-3.mp4 >/dev/null || true

adb logcat -c >/dev/null 2>&1 || true

# Let the debug build accept the shell's notifications, then post real ones.
adb shell am start -a android.intent.action.VIEW -d "soulseen://debug/enable?pkg=com.android.shell" -n "$PKG/.MainActivity" >/dev/null 2>&1 || true
sleep 4
adb shell cmd notification post --tag seen1 -t "أحمد" "السلام عليكم، وصلت البيت؟" >/dev/null 2>&1 || echo "warn: notification 1 not posted"
sleep 2
adb shell cmd notification post --tag seen2 -t "منى" "هتيجي بكرة الساعة كام؟" >/dev/null 2>&1 || echo "warn: notification 2 not posted"
sleep 2
adb shell cmd notification post --tag seen3 -t "محمد فتحي" "الملف وصل، شكراً يا صاحبي" >/dev/null 2>&1 || echo "warn: notification 3 not posted"
sleep 3

adb shell am start -n "$PKG/.MainActivity" >/dev/null 2>&1
sleep 6
adb exec-out screencap -p > "$OUT/$API-01-messages.png"

adb shell am start -a android.intent.action.VIEW -d "soulseen://tab/statuses" -n "$PKG/.MainActivity" >/dev/null 2>&1
sleep 5
adb exec-out screencap -p > "$OUT/$API-02-statuses.png"

adb shell am start -a android.intent.action.VIEW -d "soulseen://view?i=0" -n "$PKG/.MainActivity" >/dev/null 2>&1
sleep 5
adb exec-out screencap -p > "$OUT/$API-03-viewer.png"

adb shell am start -a android.intent.action.VIEW -d "soulseen://chat?id=1" -n "$PKG/.MainActivity" >/dev/null 2>&1
sleep 4
adb exec-out screencap -p > "$OUT/$API-04-chat.png"

adb shell am start -a android.intent.action.VIEW -d "soulseen://tab/settings" -n "$PKG/.MainActivity" >/dev/null 2>&1
sleep 4
adb exec-out screencap -p > "$OUT/$API-05-settings.png"

adb logcat -d > "$OUT/logcat.txt" 2>/dev/null || true
adb shell dumpsys activity activities > "$OUT/activities.txt" 2>/dev/null || true

fail=0
check() {
  if grep -q "$1" "$OUT/logcat.txt"; then
    echo "ok: $2"
  else
    echo "FAIL: $2"
    fail=1
  fi
}
check "SEEN main start" "the app started"
check "SEEN listener connected" "the notification listener connected"
check "SEEN captured pkg=com.android.shell" "a real notification was captured and stored"
check "SEEN statuses=3" "the three status files were found"

if grep -q "FATAL EXCEPTION" "$OUT/logcat.txt"; then
  echo "FAIL: the app crashed"
  grep -A25 "FATAL EXCEPTION" "$OUT/logcat.txt" | head -40
  fail=1
fi
if ! adb shell pidof "$PKG" >/dev/null 2>&1; then
  echo "FAIL: the app is not running"
  fail=1
fi

echo "=== what the app logged ==="
grep "SoulSeen" "$OUT/logcat.txt" | tail -20 || true
md5sum "$OUT"/*.png 2>/dev/null || true
exit $fail
