R=/tmp/res; mkdir -p $R; exec >$R/phone.txt 2>&1
adb root; sleep 3; adb wait-for-device
# the old Black Hole's saved button, set to match the screen, and a shake action in PyroPhone
for a in /tmp/in/*.apk; do case $a in *watch*) continue;; esac; echo "$(basename $a): $(adb install -r -g $a 2>&1 | tail -1)"; done
put(){ U=$(adb shell stat -c %U /data/data/$1 | tr -d '\r'); D=/data/data/$1/shared_prefs; echo "$3" > f.xml; adb shell mkdir -p $D; adb push f.xml $D/$2.xml >/dev/null; adb shell chown -R $U:$U $D; adb shell restorecon -R $D; }
sens(){ echo "$1: $(adb shell dumpsys sensorservice | sed -n '/active connections/,/Previous Reg/p' | grep -c edgegestures)"; }
put com.blackhole.app tasks '<map><string name="sbtns">[{&quot;id&quot;:&quot;b1&quot;,&quot;on&quot;:true,&quot;edge&quot;:1,&quot;pos&quot;:40,&quot;len&quot;:160,&quot;depth&quot;:84,&quot;tlen&quot;:160,&quot;tdepth&quot;:84,&quot;src&quot;:1,&quot;sym&quot;:&quot;◉&quot;}]</string></map>'
put com.edgegestures.app edge '<map><string name="btn_on_SH">flash</string><string name="btn_on_TW">flash</string></map>'
adb shell settings put secure enabled_accessibility_services com.blackhole.app/com.blackhole.app.BtnService:com.edgegestures.app/com.edgegestures.app.EdgeService:com.voicetype.app/com.voicetype.app.DictateService
adb shell settings put secure accessibility_enabled 1; sleep 15
sens "shake set, switch off (want 0)"
for i in 1 2 3 4; do adb exec-out screencap -p > $R/home$i.png; sleep 4; done
adb shell settings put secure show_ime_with_hard_keyboard 1
adb shell am start -W -n com.voicetype.app/.MainActivity >/dev/null; sleep 4; adb exec-out screencap -p > $R/vt.png
XY=$(adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb shell cat /sdcard/u.xml | python3 -I -c "
import re,sys
s=sys.stdin.read(); m=re.search(r'text=\"FX\"[^>]*bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]',s); print((int(m[1])+int(m[3]))//2,(int(m[2])+int(m[4]))//2) if m else print(540,300)"); adb shell input tap $XY; sleep 3; adb exec-out screencap -p > $R/vtfx.png
adb shell input swipe 540 1900 540 300 300; sleep 1; adb shell input swipe 540 1900 540 500 300; sleep 2; adb exec-out screencap -p > $R/vtfx2.png
adb shell am start -a android.settings.APP_SEARCH_SETTINGS; sleep 6; adb shell input tap 540 200; sleep 4; for i in 1 2; do adb exec-out screencap -p > $R/type$i.png; sleep 4; done
adb shell input keyevent HOME; sleep 2
P=$(adb shell pidof com.blackhole.app); T(){ adb shell "cut -d' ' -f14,15 /proc/$P/stat"; }; echo "bh cpu ticks: $(T)"; sleep 30; echo "after 30s visible: $(T)"; adb shell input keyevent SLEEP; sleep 5; echo "off: $(T)"; sleep 20; echo "20s off: $(T)"; adb shell input keyevent WAKEUP; adb shell wm dismiss-keyguard; sleep 3
put com.edgegestures.app edge '<map><string name="btn_on_SH">flash</string><string name="btn_on_TW">flash</string><boolean name="mo_on" value="true" /></map>'
adb shell kill -9 $(adb shell pidof com.edgegestures.app); sleep 12; sens "switch on (want more)"
adb shell am start -W -n com.wristclaude.app/.MainActivity >/dev/null; sleep 3; adb shell input keyevent HOME; adb shell kill -9 $(adb shell pidof com.wristclaude.app); adb shell rm /data/data/com.wristclaude.app/shared_prefs/look.xml; adb install -r -g /tmp/in/wrist-claude-phone-debug.apk; echo "after the update:"; sleep 6; adb shell cat /data/data/com.wristclaude.app/shared_prefs/*.xml
for p in edgegestures wristclaude; do adb shell am start -W -n com.$p.app/.MainActivity | grep Status; sleep 3; done; adb exec-out screencap -p > $R/wrist.png
echo "--- crashes"; adb logcat -d | grep -A8 "FATAL EXCEPTION" | head -40
