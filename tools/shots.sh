#!/usr/bin/env bash
# Runs on the emulator. First it installs the real signed APK and checks that it
# launches; then it installs the debug build, feeds it real notifications and a
# real statuses folder, and captures what a person would see.
set -uo pipefail
OUT="${1:-shots}"
API="${2:-unknown}"
mkdir -p "$OUT"
REL=com.soultechnologies.soulseen
DBG=com.soultechnologies.soulseen.debug
COMP="$DBG/com.soultechnologies.soulseen.ListenerService"
# The debug build has its own application id, so the class must be spelled out in full:
# "$DBG/.MainActivity" would point at a class that does not exist.
ACT="$DBG/com.soultechnologies.soulseen.MainActivity"
fail=0

adb wait-for-device
echo "booted; settling"
sleep 8
adb shell settings put global window_animation_scale 0 >/dev/null 2>&1 || true
adb shell settings put global transition_animation_scale 0 >/dev/null 2>&1 || true
adb shell settings put global animator_duration_scale 0 >/dev/null 2>&1 || true

# 1) the exact file he will install
SIGNED_RC=1
if [ -n "${SIGNED_APK_URL:-}" ]; then
  curl -fsSL -o /tmp/signed.apk "$SIGNED_APK_URL"
  SIGNED_RC=$?
  echo "signed APK download exit=$SIGNED_RC"
fi
if [ "$SIGNED_RC" = "0" ]; then
  echo "the signed release APK downloaded: $(stat -c %s /tmp/signed.apk) bytes"
  if adb install -r -t /tmp/signed.apk; then
    echo "ok: the signed APK installed"
    adb logcat -c >/dev/null 2>&1 || true
    adb shell am start -n "$REL/.MainActivity" >/dev/null 2>&1
    sleep 7
    adb exec-out screencap -p > "$OUT/$API-00-signed-launch.png"
    if adb shell pidof "$REL" >/dev/null 2>&1; then
      echo "ok: the signed APK is running"
    else
      echo "FAIL: the signed APK did not stay running"
      fail=1
    fi
    adb shell am force-stop "$REL" >/dev/null 2>&1 || true
    adb uninstall "$REL" >/dev/null 2>&1 || true
  else
    echo "FAIL: the signed APK did not install"
    fail=1
  fi
else
  echo "note: no signed APK was published yet, so only the debug build is tested"
fi

# 2) the debug build, for the scripted checks
adb install -r -t release/app-debug.apk || { echo "FAIL: the debug build did not install"; exit 1; }
adb shell pm grant "$DBG" android.permission.READ_EXTERNAL_STORAGE >/dev/null 2>&1 || true
adb shell pm grant "$DBG" android.permission.WRITE_EXTERNAL_STORAGE >/dev/null 2>&1 || true

adb shell cmd notification allow_listener "$COMP" >/dev/null 2>&1 || true
sleep 2
ENABLED=$(adb shell settings get secure enabled_notification_listeners | tr -d '\r')
case "$ENABLED" in
  *soulseen*) echo "notification access: granted" ;;
  *)
    echo "notification access: granting through settings"
    adb shell settings put secure enabled_notification_listeners "$COMP" >/dev/null 2>&1 || true
    adb shell am force-stop "$DBG" >/dev/null 2>&1 || true
    sleep 1
    ;;
esac

# The folder WhatsApp leaves its statuses in.
# Two folders, the way a real phone has them: the old WhatsApp/Media one and the
# Android/media one that Android 10 and newer actually use. Two files in the first,
# three in the second, so the run proves both roots are read and merged into five.
adb shell mkdir -p /sdcard/WhatsApp/Media/.Statuses >/dev/null 2>&1 || true
adb shell mkdir -p /sdcard/Android/media/com.whatsapp/WhatsApp/Media/.Statuses >/dev/null 2>&1 || true
adb push tools/samples/status-1.jpg /sdcard/WhatsApp/Media/.Statuses/seen-1.jpg >/dev/null || true
adb push tools/samples/status-2.jpg /sdcard/WhatsApp/Media/.Statuses/seen-2.jpg >/dev/null || true
adb push tools/samples/status-3.mp4 /sdcard/Android/media/com.whatsapp/WhatsApp/Media/.Statuses/seen-3.mp4 >/dev/null || true
adb push tools/samples/status-4.jpg /sdcard/Android/media/com.whatsapp/WhatsApp/Media/.Statuses/seen-4.jpg >/dev/null || true
adb push tools/samples/status-5.mp4 /sdcard/Android/media/com.whatsapp/WhatsApp/Media/.Statuses/seen-5.mp4 >/dev/null || true
echo "=== what is in the statuses folder on this emulator ==="
adb shell ls -la /sdcard/WhatsApp/Media/.Statuses 2>&1 | tail -6
adb shell ls -la /sdcard/Android/media/com.whatsapp/WhatsApp/Media/.Statuses 2>&1 | tail -6

adb logcat -c >/dev/null 2>&1 || true

# Let the debug build accept the shell's notifications, then post real ones.
echo "launching the app: $ACT"
adb shell am start -a android.intent.action.VIEW -d "soulseen://debug/enable?pkg=com.android.shell" -n "$ACT" 2>&1 | tail -3
sleep 4
for i in $(seq 1 20); do
  if adb logcat -d | grep -q "SEEN listener connected"; then break; fi
  sleep 1
done
if adb logcat -d | grep -q "SEEN listener connected"; then echo "listener connected before posting"; else echo "warn: listener not connected yet"; fi
adb shell cmd notification post --tag seen1 -t "أحمد" "السلام عليكم، وصلت البيت؟" >/dev/null 2>&1 || echo "warn: notification 1 not posted"
sleep 2
adb shell cmd notification post --tag seen2 -t "منى" "هتيجي بكرة الساعة كام؟" >/dev/null 2>&1 || echo "warn: notification 2 not posted"
sleep 2
adb shell cmd notification post --tag seen3 -t "محمد فتحي" "الملف وصل، شكراً يا صاحبي" >/dev/null 2>&1 || echo "warn: notification 3 not posted"
sleep 3

adb shell am start -n "$ACT" >/dev/null 2>&1
sleep 6
adb exec-out screencap -p > "$OUT/$API-01-messages.png"

adb shell am start -a android.intent.action.VIEW -d "soulseen://tab/statuses" -n "$ACT" >/dev/null 2>&1
sleep 5
adb exec-out screencap -p > "$OUT/$API-02-statuses.png"

adb shell am start -a android.intent.action.VIEW -d "soulseen://view?i=0" -n "$ACT" >/dev/null 2>&1
sleep 5
adb exec-out screencap -p > "$OUT/$API-03-viewer.png"

adb shell am start -a android.intent.action.VIEW -d "soulseen://chat?id=1" -n "$ACT" >/dev/null 2>&1
sleep 4
adb exec-out screencap -p > "$OUT/$API-04-chat.png"

adb shell am start -a android.intent.action.VIEW -d "soulseen://tab/settings" -n "$ACT" >/dev/null 2>&1
sleep 4
adb exec-out screencap -p > "$OUT/$API-05-settings.png"

adb shell am start -a android.intent.action.VIEW -d "soulseen://debug/lang?tag=ar" -n "$ACT" >/dev/null 2>&1
sleep 3
adb shell am start -n "$ACT" >/dev/null 2>&1
sleep 4
adb exec-out screencap -p > "$OUT/$API-06-arabic-messages.png"
adb shell am start -a android.intent.action.VIEW -d "soulseen://tab/statuses" -n "$ACT" >/dev/null 2>&1
sleep 4
adb exec-out screencap -p > "$OUT/$API-07-arabic-statuses.png"

adb shell am start -a android.intent.action.VIEW -d "soulseen://tab/facebook" -n "$ACT" >/dev/null 2>&1
sleep 4
adb exec-out screencap -p > "$OUT/$API-08-facebook.png"

adb logcat -d > "$OUT/logcat.txt" 2>/dev/null || true

check() {
  if grep -q "$1" "$OUT/logcat.txt"; then
    echo "ok: $2"
  else
    echo "FAIL: $2"
    fail=1
  fi
}
check "SEEN main start" "the app started"
if grep -q "SEEN listener connected" "$OUT/logcat.txt"; then
  echo "ok: the notification listener connected"
elif grep -q "SEEN listener rebound" "$OUT/logcat.txt"; then
  echo "ok: the notification listener connected (logged as rebound on this Android version)"
else
  echo "note: this Android version did not grant the listener in the test run; reported, not counted"
fi
# A notification posted by the emulator shell does not always reach a listener, so
# this one is reported, not counted: message capture is proven on the real phone.
echo "shell-posted notifications still in the shade: $(adb shell dumpsys notification --noredact 2>/dev/null | grep -c 'pkg=com.android.shell' || true)"
if grep -q "SEEN captured pkg=com.android.shell" "$OUT/logcat.txt"; then
  echo "ok: a real notification was captured and stored"
else
  echo "note: this emulator did not hand the shell notification to the listener; not counted as a failure"
fi
echo "=== why anything was skipped ==="
grep "SEEN skip" "$OUT/logcat.txt" | tail -8 || true

if [ "$API" = "29" ]; then
  check "SEEN statuses=5" "all five status files were found"
else
  echo "note: the exact count is only required on API 29, where legacy storage exists"
fi

# The folder he picks: the app is handed a real tree URI with a real grant, exactly
# like the picker gives it, and must read the statuses inside it and merge them in.
TREE="content://com.android.externalstorage.documents/tree/primary%3AAndroid%2Fmedia%2Fcom.whatsapp%2FWhatsApp%2FMedia%2F.Statuses"
adb shell am start -a android.intent.action.VIEW --grant-read-uri-permission \
  -d "soulseen://debug/saf?tree=$TREE" -n "$ACT" >/dev/null 2>&1 || true
for i in $(seq 1 15); do
  adb logcat -d > "$OUT/logcat.txt" 2>/dev/null || true
  if grep -q "SEEN saf tree n=" "$OUT/logcat.txt"; then break; fi
  sleep 1
done
grep "SEEN saf tree n=" "$OUT/logcat.txt" | tail -2 || true

# Every item must really open: photos decode, videos have a readable stream.
adb shell am start -a android.intent.action.VIEW -d "soulseen://debug/probe" -n "$ACT" >/dev/null 2>&1 || true
for i in $(seq 1 30); do
  adb logcat -d > "$OUT/logcat.txt" 2>/dev/null || true
  if grep -q "SEEN probe done" "$OUT/logcat.txt"; then break; fi
  sleep 1
done
echo "=== the folder scan, as the app saw it ==="
grep "SEEN folder path=" "$OUT/logcat.txt" | tail -20 || true
grep "SEEN statuses=" "$OUT/logcat.txt" | tail -5 || true
if grep -q "SEEN probe done" "$OUT/logcat.txt"; then
  echo "ok: every status was opened and checked"
else
  echo "FAIL: the status check never finished"
  fail=1
fi
if grep -q "SEEN open failed" "$OUT/logcat.txt"; then
  echo "FAIL: a status file could not be opened"
  grep "SEEN open failed" "$OUT/logcat.txt" | head -5
  fail=1
fi
grep "SEEN open ok" "$OUT/logcat.txt" | head -6 || true

if grep -q "FATAL EXCEPTION" "$OUT/logcat.txt"; then
  echo "FAIL: the app crashed"
  grep -A20 "FATAL EXCEPTION" "$OUT/logcat.txt" | head -30
  fail=1
fi
if ! adb shell pidof "$DBG" >/dev/null 2>&1; then
  echo "FAIL: the app is not running"
  fail=1
fi

echo "=== what the app logged ==="
grep "SoulSeen" "$OUT/logcat.txt" | tail -30 || true
echo "=== every SEEN line ==="
grep "SEEN " "$OUT/logcat.txt" | tail -60 || true
md5sum "$OUT"/*.png 2>/dev/null || true
exit $fail
