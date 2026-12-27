P=com.edgegestures.app; O=/tmp/out
set -x
adb install -r edge-gestures/app/build/outputs/apk/debug/app-debug.apk
adb shell settings put secure enabled_accessibility_services $P/$P.EdgeService
adb shell settings put secure accessibility_enabled 1
adb logcat -c; sleep 3
svcon(){ sleep 3; for n in 1 2 3 4; do adb shell settings put secure enabled_accessibility_services $P/$P.EdgeService; adb shell settings put secure accessibility_enabled 1; sleep 2; adb shell dumpsys accessibility | grep -q "Bound services:.*Enigma" && sleep 5 && adb shell settings get secure enabled_accessibility_services | grep -q Edge && echo service on && return; adb shell settings delete secure enabled_accessibility_services; sleep 1; done; echo SERVICE OFF; }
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
svcon
adb shell am start -W -n $P/.MainActivity; sleep 3

torch(){ adb logcat -d | grep -i 'torch' | tail -2; }
adb shell getevent -p > /tmp/out/devices.txt
DV=$(awk '/add device/{d=$NF} /KEY \(0001\)/{k=1} /^    [A-Z]+ \(000[^1]/{k=0} k && / 0072/{print d; exit}' /tmp/out/devices.txt)
echo "button device: $DV"
adb root; sleep 3; adb wait-for-device; adb shell setenforce 0; adb unroot; sleep 3; adb wait-for-device; adb shell id | cut -c1-40
# press CODE seconds, as real hardware events, timed on the phone itself
key(){ echo "sendevent $DV 1 $1 1; sendevent $DV 0 0 0; sleep $2; sendevent $DV 1 $1 0; sendevent $DV 0 0 0; sleep ${3:-0.12};"; }
ph(){ adb shell "$*"; }
log(){ adb logcat -d -s Enigma | tail -${1:-4}; }
vol(){ adb shell dumpsys audio | grep -A12 'STREAM_MUSIC:' | grep -m1 streamVolume; }
adb shell settings put secure camera_double_tap_power_gesture_disabled 1
svcon; adb shell am start -n $P/.MainActivity; sleep 3
echo "=== screen on: short presses change volume (want 2 lower)"; vol; ph "$(key 114 0.1 0.8) $(key 114 0.1 0.8)"; sleep 1; vol
echo "=== screen on: hold volume down -> light, volume same"; ph "$(key 114 1.4)"; sleep 1; log 2; vol
echo "=== screen on: double volume up -> home, volume same"; ph "$(key 115 0.06) $(key 115 0.06)"; sleep 1; log 1; adb shell dumpsys window | grep mCurrentFocus; vol
echo "=== single volume up still works"; ph "$(key 115 0.06)"; sleep 1; vol
echo "=== tap spot"; adb shell "input tap 540 100; input tap 540 100"; sleep 1; log 1
echo "=== power x3"; ph "$(key 116 0.06 0.45) $(key 116 0.06 0.45) $(key 116 0.06 0.45)"; sleep 3; log 2; adb logcat -d -s EnigmaFlip; adb logcat -d | grep -i "powermanagerservice.*\(Going to sleep\|Waking up\|sleep\)" | tail -8
echo "=== Shizuku"
S=moe.shizuku.privileged.api
U=https://github.com/RikkaApps/Shizuku/releases/download/v13.6.0/shizuku-v13.6.0.r1086.2650830c-release.apk
curl -sL -o /tmp/sz.apk "$U"; adb install -r -g /tmp/sz.apk
adb shell input keyevent WAKEUP; adb shell wm dismiss-keyguard
adb shell pm grant $P moe.shizuku.manager.permission.API_V23
L=$(adb shell pm path $S | sed 's/package://;s/base.apk//' | tr -d '\r'); adb shell "ls $L/lib/*; $L/lib/x86_64/libshizuku.so" 2>&1 | tail -15
sleep 3; adb shell am force-stop $P
svcon
adb shell am start -W -n $P/.MainActivity; sleep 3
tapt "Button Mapping tab"; tapt "Feel"; shot 04_setup_ready
echo "=== SCREEN OFF"; adb shell input keyevent SLEEP; sleep 5; adb shell dumpsys power | grep mWakefulness=
adb shell ps -Af | grep -i keyreader
echo "--- hold volume down (want: light)"; ph "$(key 114 1.3)"; sleep 2; log 2; torch
echo "--- same again (want: light off)"; ph "$(key 114 1.3)"; sleep 2; log 2; torch
echo "--- two quick bumps (want: nothing new)"; ph "$(key 114 0.08) $(key 114 0.08)"; sleep 2; log 1
adb shell dumpsys power | grep mWakefulness=
echo "--- pocket: something over the screen (want: ignored)"; adb emu sensor set proximity 0; sleep 1; ph "$(key 114 1.3)"; sleep 2; log 1; adb emu sensor set proximity 5
echo "--- shake"; for n in 1 2 3 4 5 6; do adb emu sensor set acceleration 25:0:9.8; sleep 0.1; adb emu sensor set acceleration -25:0:9.8; sleep 0.1; done; adb emu sensor set acceleration 0:0:9.8; sleep 1; log 1
echo "--- power x3 from dark"; ph "$(key 116 0.06 0.45) $(key 116 0.06 0.45) $(key 116 0.06 0.45)"; sleep 3; log 1; adb logcat -d -s EnigmaFlip | tail -4
echo "--- screen back on: reader stops"; adb shell input keyevent WAKEUP; sleep 3; adb shell ps -Af | grep -i keyreader
adb shell wm dismiss-keyguard; sleep 1
adb shell am start -W -n $P/.MainActivity; sleep 2; tapt "Refresh"; shot 05_noticed
adb logcat -d -s Enigma > $O/enigma.txt
echo "=== crashes"; adb logcat -d | grep -A25 'FATAL EXCEPTION' | head -80
