#!/bin/bash
# Runs the real app on a virtual phone: hold, fling, tap, edge gesture. Pictures and logs go to $OUT.
OUT=${OUT:-/tmp/shots}; mkdir -p $OUT
P=com.blackhole.app
adb root; sleep 3; adb wait-for-device
adb install -r -g "$1"
adb shell am start -W -n $P/.MainActivity; sleep 4; adb exec-out screencap -p > $OUT/00_app.png
adb shell am force-stop $P
cat > look.xml <<X
<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map><string name="key">test</string><int name="fling_hard" value="1" /><int name="suck_ms" value="${SUCK:-9000}" /><int name="sharp" value="30" /></map>
X
D=/data/data/$P/shared_prefs; U=$(adb shell stat -c %U /data/data/$P | tr -d '\r')
adb shell mkdir -p $D; adb push look.xml $D/look.xml; adb shell chown -R $U:$U $D; adb shell restorecon -R $D
adb logcat -c
adb shell am start -W -n $P/.MainActivity; sleep 3   # a force-stopped app isn't allowed to run its service
adb shell wm size 540x1200; adb shell wm density 210; sleep 4   # software graphics: a quarter of the pixels
for i in 1 2 3 4 5 6; do
  adb shell settings put secure enabled_accessibility_services $P/$P.BtnService; adb shell settings put secure accessibility_enabled 1
  sleep 8; adb shell dumpsys accessibility | grep -q "Bound services:{Service" && { echo "service on, try $i" >> $OUT/steps.txt; break; }
done
adb shell am start -a android.settings.SETTINGS; sleep 12
adb shell dumpsys accessibility | grep "Bound services" | cut -c1-60 >> $OUT/steps.txt
adb push $(dirname "$0")/touch.sh /data/local/tmp/touch.sh; adb shell sh /data/local/tmp/touch.sh 540 1200 >> $OUT/steps.txt 2>&1
adb pull /data/local/tmp/s $OUT/seq
adb logcat -d > $OUT/log.txt
grep -E "FATAL|AndroidRuntime|BlackHole|F DEBUG" $OUT/log.txt | head -60 > $OUT/crash.txt
cat $OUT/steps.txt $OUT/crash.txt
