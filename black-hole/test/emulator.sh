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
CC=$(ls -d $ANDROID_HOME/ndk/*/toolchains/llvm/prebuilt/linux-x86_64/bin | tail -1)
"$CC"/x86_64-linux-android33-clang -O1 -o finger $(dirname "$0")/finger.c && adb push finger /data/local/tmp/finger && adb shell chmod 755 /data/local/tmp/finger
adb shell wm size 360x800; adb shell wm density 140
sleep 75   # a new phone keeps updating itself for a while, which also wipes the setting below
for i in 1 2 3 4 5 6; do
  adb shell settings put secure enabled_accessibility_services $P/$P.BtnService; adb shell settings put secure accessibility_enabled 1
  sleep 10; adb shell dumpsys accessibility | grep -q "Bound services:{Service" && { echo "service on, try $i" >> $OUT/steps.txt; break; }
done
adb shell am start -a android.settings.SETTINGS; sleep 10
run(){ # $1 = folder, $2 = 1 to finish with an edge gesture
  adb shell dumpsys accessibility | grep "Bound services" | cut -c1-60 >> $OUT/steps.txt
  adb shell "D=/data/local/tmp/$1; rm -rf \$D; mkdir -p \$D; T=\$(date +%s%3N); ( while [ ! -f \$D/stop ]; do screencap -p \$D/\$(printf %06d \$((\$(date +%s%3N)-T))).png; sleep 0.15; done ) & /data/local/tmp/finger \$T $2; touch \$D/stop; wait; echo pid \$(pidof $P)" >> $OUT/steps.txt 2>&1
  adb pull /data/local/tmp/$1 $OUT/$1
}
run warm 0; sleep 3; run seq 1; sleep 3
adb shell am start -a android.settings.SETTINGS; sleep 3
adb shell am start -n $P/.TalkActivity; sleep 5; adb exec-out screencap -p > $OUT/20_handsfree.png
adb shell input tap 180 500; adb shell input tap 100 250; adb shell input tap 300 300; sleep 1; adb exec-out screencap -p > $OUT/21_after_taps.png
adb shell input tap 180 715; sleep 2; adb exec-out screencap -p > $OUT/22_after_done.png
adb logcat -d > $OUT/log.txt
grep -E "FATAL|AndroidRuntime|BlackHole|F DEBUG" $OUT/log.txt | head -60 > $OUT/crash.txt
cat $OUT/steps.txt $OUT/crash.txt
