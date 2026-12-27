P=com.edgegestures.app; O=/tmp/out
set -x
adb install -r edge-gestures/app/build/outputs/apk/debug/app-debug.apk
adb shell settings put secure enabled_accessibility_services $P/$P.EdgeService
adb shell settings put secure accessibility_enabled 1
adb logcat -c; sleep 3
shot(){ adb exec-out screencap -p > $O/$1.png; }
tapt(){ adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb exec-out cat /sdcard/u.xml > /tmp/u.xml
  read X Y < <(python3 - "$1" <<'P'
import re,sys
s=open('/tmp/u.xml').read()
for m in re.finditer(r'<node[^>]*>',s):
    n=m.group(0)
    if re.search(r'(text|content-desc)="%s[^"]*"'%re.escape(sys.argv[1]),n):
        a=list(map(int,re.findall(r'\d+',re.search(r'bounds="([^"]*)"',n).group(1)))); print((a[0]+a[2])//2,(a[1]+a[3])//2); break
P
); echo "tap $1 at $X $Y"; [ -n "$X" ] && adb shell input tap $X $Y; sleep 1.5; }
adb shell am start -W -n $P/.MainActivity; sleep 3; shot 01_open
tapt "Panels tab"; shot 02_panels
tapt "Button Mapping tab"; shot 03_light
i=4; for t in "Volume down" "Both volumes" "Power" "Back taps" "Motion" "Screen" "Other buttons" "Feel" "Update"; do tapt "$t"; shot $(printf %02d $i)_$(echo $t|tr ' ' _); i=$((i+1)); done
# what a fresh start opens on
adb shell am force-stop $P; adb shell settings put secure enabled_accessibility_services $P/$P.EdgeService; adb shell am start -W -n $P/.MainActivity; sleep 3; shot 14_reopened
adb shell am force-stop $P; sleep 1
echo "=== map things"
adb shell "run-as $P sh -c 'cat shared_prefs/edge.xml'" > /tmp/edge.xml
python3 - <<'P'
s=open('/tmp/edge.xml').read()
add=''.join('<string name="%s">%s</string>'%(k,v) for k,v in {"btn_on_D_":"flash","btn_on_UU":"home","btn_on_P3":"flash","btn_off_P3":"flash","btn_on_S2":"flash","btn_off_SH":"flash"}.items())
open('/tmp/edge.xml','w').write(s.replace('</map>',add+'<boolean name="flash_note" value="true"/></map>'))
P
adb push /tmp/edge.xml /data/local/tmp/edge.xml; adb shell chmod 644 /data/local/tmp/edge.xml
adb shell "run-as $P cp /data/local/tmp/edge.xml shared_prefs/edge.xml"
adb shell pm grant $P android.permission.POST_NOTIFICATIONS
adb shell settings put secure enabled_accessibility_services '""'; sleep 1
adb shell settings put secure enabled_accessibility_services $P/$P.EdgeService; adb shell settings put secure accessibility_enabled 1
adb shell am start -W -n $P/.MainActivity; sleep 3
torch(){ adb shell dumpsys media.camera | grep -i -m3 torch; }
key(){ adb emu event send EV_KEY:$1:1 >/dev/null; sleep $2; adb emu event send EV_KEY:$1:0 >/dev/null; }
log(){ adb logcat -d -s Enigma | tail -8; }
vol(){ adb shell dumpsys audio | grep -A12 'STREAM_MUSIC:' | grep -m1 'streamVolume\|Current'; }
echo "=== screen on: short press changes volume"; vol; key KEY_VOLUMEDOWN 0.1; sleep 1; vol
echo "=== screen on: hold volume down"; key KEY_VOLUMEDOWN 1.4; sleep 1; log; torch; vol
echo "=== screen on: double volume up -> home"; key KEY_VOLUMEUP 0.05; key KEY_VOLUMEUP 0.05; sleep 1; log; adb shell dumpsys window | grep mCurrentFocus
echo "=== tap spot double tap"; W=1080; adb shell "input tap 540 100; input tap 540 100"; sleep 1; log
adb shell cmd statusbar expand-notifications; sleep 2; shot 15_notification; adb shell cmd statusbar collapse
echo "=== power x3"; for n in 1 2 3; do adb shell input keyevent POWER; sleep 0.45; done; sleep 2; log
adb shell input keyevent WAKEUP; adb shell wm dismiss-keyguard; sleep 1
echo "=== screen-off reader, run with ADB rights like Shizuku does"
A=$(adb shell pm path $P | head -1 | sed 's/package://' | tr -d '\r')
(sleep 14 | adb shell "CLASSPATH='$A' exec /system/bin/app_process /system/bin $P.KeyReader 2>&1" > /tmp/reader.txt &) 
sleep 3; adb shell input keyevent SLEEP; sleep 2; key KEY_VOLUMEDOWN 1.2; sleep 1; key KEY_VOLUMEUP 0.1; sleep 8
cat /tmp/reader.txt; sleep 3; echo "left running:"; adb shell ps -A | grep app_process
echo "=== crashes"; adb logcat -d | grep -A25 'FATAL EXCEPTION' | head -80
