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
adb shell settings put secure enabled_accessibility_services $P/$P.BtnService
adb shell settings put secure accessibility_enabled 1
sleep 6; echo "service pid: $(adb shell pidof $P)"; adb shell dumpsys accessibility | grep -iE 'bound|enabled|crashed' | head >> $OUT/steps.txt
adb shell am start -a android.settings.SETTINGS; sleep 5
S=$(adb shell wm size | grep -o '[0-9]*x[0-9]*' | tail -1); W=${S%x*}; H=${S#*x}
adb exec-out screencap -p > $OUT/01_button.png
adb shell dumpsys window windows | grep -E "Window #|mFrame|frame=|mAttrs|touchable" | grep -A4 blackhole > $OUT/windows.txt
Y=$((H*62/100))
shot(){ adb exec-out screencap -p > $OUT/$1.png; echo "$(date +%s.%N) $1 pid=$(adb shell pidof $P)" >> $OUT/steps.txt; }
adb shell "input motionevent DOWN 14 $Y; sleep 2.5"; shot 02_holding
adb shell "input motionevent MOVE 200 $Y; input motionevent MOVE 400 $((Y-100)); sleep 1"; shot 03_dragging
adb shell "input motionevent MOVE 500 $((Y-100)); input motionevent MOVE 700 $((Y-120)); input motionevent MOVE 950 $((Y-140)); input motionevent UP 1000 $((Y-150))"
shot 04_flung
sleep 1; adb shell input tap $((W/2)) $((H/2)); shot 05_after_tap1
adb shell input tap $((W/3)) $((H/3)); adb shell input tap $((W-12)) $((H/2)); shot 06_after_tap3
adb shell input swipe 4 $((H/2)) 420 $((H/2)) 160
shot 07_gesture; sleep 0.7; shot 08_float; sleep 0.8; shot 09_float; sleep 0.8; shot 10_wind; sleep 3; shot 11_end
adb logcat -d > $OUT/log.txt
grep -E "FATAL|AndroidRuntime|BlackHole|F DEBUG" $OUT/log.txt | head -60 > $OUT/crash.txt
cat $OUT/steps.txt $OUT/windows.txt $OUT/crash.txt
