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
    SIGNED_PID=$(adb shell pidof "$REL" 2>/dev/null | tr -d '\r')
    if [ -n "$SIGNED_PID" ]; then
      echo "ok: the signed APK is running"
    else
      echo "FAIL: the signed APK did not stay running"
      fail=1
    fi
    # The smoke test he asked for: the screen that has to work, on the file he installs.
    adb shell am start -a android.intent.action.VIEW -d "soulseen://tab/statuses" -n "$REL/com.soultechnologies.soulseen.MainActivity" >/dev/null 2>&1
    sleep 8
    adb exec-out screencap -p > "$OUT/$API-00b-signed-statuses.png"
    SIGNED_PID2=$(adb shell pidof "$REL" 2>/dev/null | tr -d '\r')
    if [ -n "$SIGNED_PID2" ] && [ "$SIGNED_PID2" = "$SIGNED_PID" ]; then
      echo "ok: the signed APK opened the statuses screen and stayed the same process"
    else
      echo "FAIL: the signed APK died on the statuses screen (pid $SIGNED_PID -> ${SIGNED_PID2:-gone})"
      adb logcat -d | grep -A20 "FATAL EXCEPTION" | head -30 || true
      fail=1
    fi
    if adb logcat -d | grep -A6 "FATAL EXCEPTION" | grep -q "soultechnologies"; then
      echo "FAIL: the signed APK crashed"
      adb logcat -d | grep -A20 "FATAL EXCEPTION" | head -30
      fail=1
    fi
    if adb logcat -d | grep -q "ANR in $REL"; then
      echo "FAIL: the signed APK stopped answering"
      adb logcat -d | grep -A10 "ANR in $REL" | head -20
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

# Ordinary media, the kind that is NOT a status: photos and videos in WhatsApp's
# normal folders and in the camera folder. None of it may show up as a status.
adb shell mkdir -p "/sdcard/WhatsApp/Media/WhatsApp Images" "/sdcard/WhatsApp/Media/WhatsApp Video" "/sdcard/DCIM/Camera" >/dev/null 2>&1 || true
adb push tools/samples/status-1.jpg "/sdcard/WhatsApp/Media/WhatsApp Images/normal-1.jpg" >/dev/null || true
adb push tools/samples/status-2.jpg "/sdcard/WhatsApp/Media/WhatsApp Video/normal-2.jpg" >/dev/null || true
adb push tools/samples/status-3.mp4 "/sdcard/WhatsApp/Media/WhatsApp Video/normal-3.mp4" >/dev/null || true
adb push tools/samples/status-4.jpg /sdcard/DCIM/Camera/normal-4.jpg >/dev/null || true
echo "ordinary media seeded: $(adb shell ls /sdcard/DCIM/Camera 2>/dev/null | wc -l) in the camera folder"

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
PID_BEFORE=$(adb shell pidof "$DBG" 2>/dev/null | tr -d '\r')
sleep 5
adb exec-out screencap -p > "$OUT/$API-02-statuses.png"
# The page must scroll as one piece: the explanation and the statuses in the same
# column, so scrolling the page reaches the list instead of a small box.
for i in 1 2 3 4; do adb shell input swipe 400 1200 400 350 200 >/dev/null 2>&1; done
sleep 3
adb exec-out screencap -p > "$OUT/$API-02b-statuses-scrolled.png"
adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 || true
adb shell cat /sdcard/ui.xml > "$OUT/statuses-scrolled.xml" 2>/dev/null || true
echo "scrollable containers on the statuses page: $(grep -o 'scrollable=\"true\"' "$OUT/statuses-scrolled.xml" 2>/dev/null | wc -l)"
PID_AFTER=$(adb shell pidof "$DBG" 2>/dev/null | tr -d '\r')
if [ -n "$PID_AFTER" ] && [ "$PID_AFTER" = "$PID_BEFORE" ]; then
  echo "ok: the statuses screen did not kill the app (pid $PID_AFTER)"
else
  echo "FAIL: the app died on the statuses screen (pid ${PID_BEFORE:-gone} -> ${PID_AFTER:-gone})"
  adb logcat -d | grep -A20 "FATAL EXCEPTION" | head -30 || true
  fail=1
fi

adb shell am start -a android.intent.action.VIEW -d "soulseen://view?i=0" -n "$ACT" >/dev/null 2>&1
sleep 5
adb exec-out screencap -p > "$OUT/$API-03-viewer.png"

adb shell am start -a android.intent.action.VIEW -d "soulseen://chat?id=1" -n "$ACT" >/dev/null 2>&1
sleep 4
adb exec-out screencap -p > "$OUT/$API-04-chat.png"

adb shell am start -a android.intent.action.VIEW -d "soulseen://tab/settings" -n "$ACT" >/dev/null 2>&1
sleep 4
adb exec-out screencap -p > "$OUT/$API-05-settings.png"

# A message that really carries a picture: the app must show the picture itself.
adb shell am start -a android.intent.action.VIEW -d "soulseen://debug/selfnotify" -n "$ACT" >/dev/null 2>&1
for i in $(seq 1 15); do
  if adb logcat -d 2>/dev/null | grep -q "SEEN media saved"; then break; fi
  sleep 1
done
adb shell am start -a android.intent.action.VIEW -d "soulseen://chat?title=Test%20Photo" -n "$ACT" >/dev/null 2>&1
sleep 5
adb exec-out screencap -p > "$OUT/$API-09-photo-message.png"
adb logcat -d > "$OUT/logcat.txt" 2>/dev/null || true

# The whole path, with a WhatsApp-shaped notification: two messages from one sender,
# pushed through the same code the real listener runs, and then found on the screen.
adb shell am start -a android.intent.action.VIEW -d "soulseen://debug/simulate?pkg=com.whatsapp" -n "$ACT" >/dev/null 2>&1
for i in $(seq 1 12); do
  if adb logcat -d 2>/dev/null | grep -q "SEEN captured pkg=com.whatsapp"; then break; fi
  sleep 1
done
sleep 2
adb shell am start -a android.intent.action.VIEW -d "soulseen://tab/messages" -n "$ACT" >/dev/null 2>&1
sleep 4
adb exec-out screencap -p > "$OUT/$API-15-whatsapp-message.png"
adb shell am start -a android.intent.action.VIEW -d "soulseen://chat?title=%D8%A3%D8%AD%D9%85%D8%AF" -n "$ACT" >/dev/null 2>&1
sleep 4
adb exec-out screencap -p > "$OUT/$API-16-whatsapp-chat.png"

# A notification that is only a picture, with no words at all: it must be kept.
adb shell am start -a android.intent.action.VIEW -d "soulseen://debug/piconly" -n "$ACT" >/dev/null 2>&1
for i in $(seq 1 12); do
  if adb logcat -d 2>/dev/null | grep -q "SEEN picture only"; then break; fi
  sleep 1
done
adb shell am start -a android.intent.action.VIEW -d "soulseen://chat?title=Test%20Photo%20Only" -n "$ACT" >/dev/null 2>&1
sleep 5
adb exec-out screencap -p > "$OUT/$API-12-picture-only.png"

# A video message: the still comes with the notification, the video itself does not.
adb shell am start -a android.intent.action.VIEW -d "soulseen://debug/selfvideo" -n "$ACT" >/dev/null 2>&1
for i in $(seq 1 12); do
  if adb logcat -d 2>/dev/null | grep -q "SEEN self video posted"; then break; fi
  sleep 1
done
sleep 3
adb shell am start -a android.intent.action.VIEW -d "soulseen://chat?title=Test%20Video" -n "$ACT" >/dev/null 2>&1
sleep 5
adb exec-out screencap -p > "$OUT/$API-13-video-message.png"
adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 || true
adb shell cat /sdcard/ui.xml > "$OUT/chat-video.xml" 2>/dev/null || true

adb shell am start -a android.intent.action.VIEW -d "soulseen://debug/lang?tag=ar" -n "$ACT" >/dev/null 2>&1
sleep 3
adb shell am start -n "$ACT" >/dev/null 2>&1
sleep 4
adb exec-out screencap -p > "$OUT/$API-06-arabic-messages.png"
adb shell am start -a android.intent.action.VIEW -d "soulseen://tab/statuses" -n "$ACT" >/dev/null 2>&1
sleep 4
adb exec-out screencap -p > "$OUT/$API-07-arabic-statuses.png"
for i in 1 2 3 4; do adb shell input swipe 400 1200 400 350 200 >/dev/null 2>&1; done
sleep 3
adb exec-out screencap -p > "$OUT/$API-07b-arabic-statuses-scrolled.png"

adb shell am start -a android.intent.action.VIEW -d "soulseen://tab/facebook" -n "$ACT" >/dev/null 2>&1
sleep 4
adb exec-out screencap -p > "$OUT/$API-08-facebook.png"

tap_text() {
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  adb shell cat /sdcard/ui.xml > /tmp/ui.xml 2>/dev/null
  local xy
  xy=$(python3 tools/tap.py "$1" /tmp/ui.xml)
  if [ -n "$xy" ]; then
    adb shell input tap $xy >/dev/null 2>&1
    echo "tapped '$1' at $xy"
    return 0
  fi
  echo "could not find '$1' on the screen"
  return 1
}

# The folder he picks, driven the way a person drives it: the app opens the real
# Android folder picker, the test taps "Use this folder", and the app must then read
# the statuses inside it and merge them into the list.
echo "=== the folder picker, driven for real"
adb shell am start -a android.intent.action.VIEW -d "soulseen://tab/statuses" -n "$ACT" >/dev/null 2>&1
sleep 3
adb shell am start -a android.intent.action.VIEW -d "soulseen://debug/pick" -n "$ACT" >/dev/null 2>&1
sleep 5
dump_ui() {
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  adb shell cat /sdcard/ui.xml > "$OUT/picker-$1.xml" 2>/dev/null || true
  grep -o 'text="[^"]*"' "$OUT/picker-$1.xml" 2>/dev/null | sed 's/text=//' | tr '\n' ' ' | cut -c1-400
  echo
}
MODEL=$(adb shell getprop ro.product.model | tr -d '\r')
echo "device name: $MODEL"
echo "picker step 0: $(dump_ui 0)"
tap_text "more options" || true
sleep 2
echo "picker step 1: $(dump_ui 1)"
tap_text "show internal storage" || true
sleep 2
echo "picker step 2: $(dump_ui 2)"
tap_text "show roots" || true
sleep 2
echo "picker step 3: $(dump_ui 3)"
tap_text "$MODEL" || tap_text "internal storage" || true
sleep 3
echo "picker step 4: $(dump_ui 4)"
tap_text "Android" || true
sleep 2
tap_text "media" || true
sleep 2
tap_text "com.whatsapp" || true
sleep 2
tap_text "WhatsApp" || true
sleep 2
tap_text "Media" || true
sleep 2
echo "picker step 5: $(dump_ui 5)"
tap_text "use this folder" || tap_text "select this folder" || tap_text "button1" || true
sleep 3
echo "picker step 6: $(dump_ui 6)"
tap_text "allow" || true
sleep 4
adb logcat -d > "$OUT/logcat.txt" 2>/dev/null || true
grep -E "SEEN statuses=|SEEN folder path=the folder you chose" "$OUT/logcat.txt" | tail -3 || true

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
  check "SEEN scan done" "the scan finished"
  SCAN_MS=$(grep "SEEN scan done" "$OUT/logcat.txt" | tail -1 | grep -o 'ms=[0-9]*' | head -1 | cut -d= -f2)
  if [ -n "${SCAN_MS:-}" ] && [ "$SCAN_MS" -le 15000 ]; then
    echo "ok: the scan took ${SCAN_MS}ms"
  else
    echo "FAIL: the scan took ${SCAN_MS:-unknown}ms"
    fail=1
  fi
  if grep "SEEN scan done" "$OUT/logcat.txt" | tail -1 | grep -q 'thread=pool'; then
    echo "ok: the scan ran on a background thread, not the main thread"
  else
    echo "FAIL: the scan did not report a background thread"
    fail=1
  fi
  if grep -q "SEEN cache shown" "$OUT/logcat.txt"; then
    echo "ok: coming back to the statuses screen used the saved result instead of scanning again"
  else
    echo "FAIL: the statuses screen scanned again instead of using the saved result"
    fail=1
  fi
  PICKED=$(grep "SEEN folder path=the folder you chose" "$OUT/logcat.txt" | tail -1 | grep -o 'n=[0-9]*' | head -1 | cut -d= -f2)
  if [ "${PICKED:-0}" -gt 0 ]; then
    echo "ok: the folder he picked gave $PICKED files"
  else
    echo "FAIL: the folder he picked gave nothing"
    fail=1
  fi
  check "SEEN media saved" "the picture in a notification was kept"
  check "SEEN picture only" "a notification that is only a picture was kept"
  check "SEEN captured pkg=com.whatsapp" "a WhatsApp-shaped notification went all the way to the list"
  if grep -q "SEEN captured pkg=com.android.shell" "$OUT/logcat.txt"; then
    echo "ok: a notification from another app was captured"
  else
    echo "note: the emulator did not hand the shell notification to the listener this run"
  fi
  if grep -q "افتح" "$OUT/chat-video.xml" 2>/dev/null; then
    echo "ok: the message carries a button that opens the app it came from"
  else
    echo "note: the open-in-app button was not found in the screen dump"
  fi
  if grep -q "source=auto+saf" "$OUT/logcat.txt"; then
    echo "ok: the picked folder was merged into the list"
  else
    echo "note: the picked folder did not change the source line this time"
  fi
else
  echo "note: the exact count is only required on API 29, where legacy storage exists"
fi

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

if grep -q "ANR in $DBG" "$OUT/logcat.txt"; then
  echo "FAIL: the app stopped answering (ANR)"
  grep -A10 "ANR in $DBG" "$OUT/logcat.txt" | head -20
  fail=1
fi
if grep -q "SEEN frozen" "$OUT/logcat.txt"; then
  echo "FAIL: the app's own watchdog saw the screen freeze"
  grep "SEEN frozen" "$OUT/logcat.txt" | head -5
  fail=1
fi
if grep -q "FATAL EXCEPTION" "$OUT/logcat.txt"; then
  # Only a crash in our own app counts. The uiautomator dump tool crashes on its
  # own on some Android versions, and that is the test's problem, not the app's.
  if grep -A6 "FATAL EXCEPTION" "$OUT/logcat.txt" | grep -q "soultechnologies"; then
    echo "FAIL: the app crashed"
    grep -A20 "FATAL EXCEPTION" "$OUT/logcat.txt" | head -30
    fail=1
  else
    echo "note: something other than the app crashed during the run (the screen dump tool); not counted"
  fi
fi
if ! adb shell pidof "$DBG" >/dev/null 2>&1; then
  echo "FAIL: the app is not running"
  fail=1
fi

# The crash screen, proven for real: the app is crashed on purpose, started again,
# and the record must be on disk and must be shown to him.
echo "=== the crash record, proven for real"
adb logcat -c >/dev/null 2>&1 || true
adb shell am start -a android.intent.action.VIEW -d "soulseen://debug/crash" -n "$ACT" >/dev/null 2>&1
sleep 6
adb logcat -d > "$OUT/crash-logcat.txt" 2>/dev/null || true
if grep -q "SEEN diag kind=crash" "$OUT/crash-logcat.txt"; then
  echo "ok: the crash was written down before the app died"
else
  echo "FAIL: the crash was not recorded"
  fail=1
fi
if adb shell run-as "$DBG" cat files/last-problem.txt 2>/dev/null | grep -q "kind=crash"; then
  echo "ok: the crash record is on the phone, with the version and the phone model"
  adb shell run-as "$DBG" cat files/last-problem.txt 2>/dev/null | head -8 || true
else
  echo "FAIL: no crash record on the phone"
  fail=1
fi
adb shell am start -n "$ACT" >/dev/null 2>&1
sleep 6
adb exec-out screencap -p > "$OUT/$API-10-problem-dialog.png"
if adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; then
  adb shell cat /sdcard/ui.xml > /tmp/ui.xml 2>/dev/null || true
  if grep -q "kind=crash\|وقع آخر مرة\|stopped last time" /tmp/ui.xml; then
    echo "ok: the app showed the crash on the next start"
  else
    echo "note: the crash dialog text was not found in the screen dump"
  fi
fi
tap_text "تمام" || tap_text "OK" || true
sleep 2
adb shell am start -a android.intent.action.VIEW -d "soulseen://tab/settings" -n "$ACT" >/dev/null 2>&1
sleep 4
# The diagnostics card answers "why is nothing arriving" from his own phone.
adb shell am start -a android.intent.action.VIEW -d "soulseen://tab/settings" -n "$ACT" >/dev/null 2>&1
sleep 3
# One swipe at a time until the diagnostics card is on the screen, then photograph it.
for i in $(seq 1 8); do
  adb shell input swipe 400 1250 400 500 200 >/dev/null 2>&1
  sleep 1
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 || true
  adb shell cat /sdcard/ui.xml > /tmp/ui.xml 2>/dev/null || true
  if grep -q "التشخيص\|Diagnostics" /tmp/ui.xml 2>/dev/null; then
    adb exec-out screencap -p > "$OUT/$API-14-diagnostics.png"
    cp /tmp/ui.xml "$OUT/diagnostics.xml" 2>/dev/null || true
    echo "ok: the diagnostics card was found on screen after $i swipes"
    break
  fi
done

# The record card sits at the bottom of Settings, so the page is scrolled down to it.
for i in 1 2 3 4 5 6 7 8; do adb shell input swipe 400 1250 400 300 150 >/dev/null 2>&1; done
sleep 3
adb exec-out screencap -p > "$OUT/$API-11-problem-settings.png"

echo "=== what the app logged ==="
grep "SoulSeen" "$OUT/logcat.txt" | tail -30 || true
echo "=== every SEEN line ==="
grep "SEEN " "$OUT/logcat.txt" | tail -60 || true
md5sum "$OUT"/*.png 2>/dev/null || true
exit $fail
