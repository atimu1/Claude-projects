exec > >(tee /tmp/o/test.log) 2>&1
U=com.updateall.app; F=com.fivegswitch.app; B=com.blackhole.app
ver(){ for p in $F $B; do echo "$p $(adb shell dumpsys package $p | grep -m1 versionCode) installer=$(adb shell pm list packages -i $p | sed 's/.*installer=//')"; done; }
shot(){ adb exec-out screencap -p > /tmp/o/$1.png; }
ui(){ adb shell uiautomator dump /sdcard/u.xml >/dev/null; adb shell cat /sdcard/u.xml | grep -o 'text="[^"]*"' | grep -v '""' | tr '\n' ' '; echo; }
for a in update-all five-g-switch black-hole; do adb install /tmp/$a.apk; done
adb shell pm grant $U android.permission.POST_NOTIFICATIONS
adb shell appops set $U REQUEST_INSTALL_PACKAGES allow
echo "== start"; ver
adb shell am start -n $U/.MainActivity; sleep 15; shot 1-check; ui
echo "== same command Shizuku runs, then back to the old build with Update All as installer"
adb push /tmp/black-hole.apk /data/local/tmp/b.apk
curl -sLo /tmp/bn.apk https://github.com/atimu1/Claude-projects/releases/download/black-hole/BlackHole.apk; adb push /tmp/bn.apk /data/local/tmp/bn.apk
adb shell 'cat /data/local/tmp/bn.apk | sh -c "pm install -r -i com.updateall.app -S $(stat -c %s /data/local/tmp/bn.apk) 2>&1"'; ver
adb shell "pm uninstall $B; pm install -i $U /data/local/tmp/b.apk"; ver
adb shell input keyevent HOME; sleep 35
echo "== background idle job, no Shizuku: Black Hole should update quietly, 5G Switch needs OK"
adb shell cmd jobscheduler run -f $U 2; sleep 40; ver
adb shell dumpsys notification --noredact | grep -A25 "pkg=$U" | grep -i 'android.title\|android.text' | head
echo "== from the screen: 5G Switch asks once"
adb shell am start -a com.updateall.app.UPDATE_ALL -n $U/.MainActivity; sleep 25; shot 2-ask; ui
adb shell uiautomator dump /sdcard/u.xml >/dev/null
P=$(adb shell cat /sdcard/u.xml | tr '>' '\n' | grep -i 'text="update"' | grep -o 'bounds="[^"]*"' | tail -1 | tr -c '0-9\n' ' ')
echo "tap $P"; set -- $P; [ -n "$4" ] && adb shell input tap $((($1+$3)/2)) $((($2+$4)/2)); sleep 15; ver; shot 3-done; ui
adb shell input swipe 500 1900 500 300 300; sleep 2; shot 4-lower; adb shell input swipe 500 1900 500 300 300; sleep 2; shot 5-bottom
adb logcat -d | grep -A15 'FATAL EXCEPTION' | head -60
true
