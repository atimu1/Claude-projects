#!/bin/bash
# Runs the real watch app on a virtual watch and talks to it. Pictures and the log go to $OUT.
OUT=${OUT:-/tmp/shots}; mkdir -p $OUT; P=com.wristclaude.app; S=/data/data/$P/shared_prefs
shot(){ adb exec-out screencap -p > $OUT/$1.png; }
note(){ echo "== $*" | tee -a $OUT/steps.txt; }
play(){ paplay --device=mic "$1"; }
adb root; sleep 4; adb wait-for-device; adb emu avd hostmicon
adb install -r "$1" | tee -a $OUT/steps.txt
adb shell settings put global stay_on_while_plugged_in 3
sleep 60   # a new watch is still setting itself up
adb logcat -G 8M; adb logcat -c
adb shell am start -W -n $P/.AskActivity | tail -3; sleep 4; shot 00_first_open
adb shell am force-stop $P
adb shell pm grant $P android.permission.RECORD_AUDIO; adb shell pm grant $P android.permission.POST_NOTIFICATIONS
adb shell am start -W -n $P/.AskActivity | tail -3; sleep 3; shot 01_no_key
adb shell am force-stop $P
cat > s.xml <<X
<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map><string name="claude_key">sk-ant-test</string><string name="groq_key">gsk_test</string><boolean name="wake" value="true" /><int name="sens" value="50" />
<string name="last_q">x</string></map>
X
U=$(adb shell stat -c %U /data/data/$P | tr -d '\r'); adb shell mkdir -p $S; adb push s.xml $S/s.xml; adb shell chown -R $U:$U $S; adb shell restorecon -R $S
pactl list short source-outputs | tee -a $OUT/steps.txt
note button press, then a question
adb shell am start -W -n $P/.AskActivity | tail -3; sleep 2; pactl list short source-outputs | tee -a $OUT/steps.txt; shot 02_listening; play ask0.wav; sleep 1.5; shot 03_after_question; sleep 5; shot 04_result
adb shell cmd role add-role-holder android.app.role.ASSISTANT $P; adb shell cmd role get-role-holders android.app.role.ASSISTANT | tee -a $OUT/steps.txt
adb shell settings get secure voice_interaction_service | tee -a $OUT/steps.txt
adb shell input keyevent KEYCODE_HOME; sleep 4; shot 05_watch_face
note ordinary talk while waiting; for i in 0 1 2; do play talk$i.wav; sleep 1; done
sleep 1; note hey claude; for i in 0 1 2; do play call$i.wav; sleep 2; shot 06_called$i; sleep 5; adb shell input keyevent KEYCODE_HOME; sleep 4; done
adb shell top -b -n 2 -d 10 | grep -i wristclaude | tail -1 | tee -a $OUT/steps.txt
adb shell dumpsys activity services $P | grep -E "ServiceRecord|isForeground|foregroundId" | tee -a $OUT/steps.txt
note hold button; adb shell cmd voiceinteraction show; sleep 3; shot 07_assistant
note after the app is killed; adb shell am kill $P; adb shell kill -9 $(adb shell pidof $P); sleep 12; adb shell pidof $P | tee -a $OUT/steps.txt; play call0.wav; sleep 3; shot 08_after_kill
adb shell am start -n $P/.AskActivity -a $P.SHOW; sleep 2; adb shell input swipe 220 380 220 60; sleep 2; shot 09_buttons
adb logcat -d > $OUT/log.txt
grep -E "Wrist(Ear|Talk)|FATAL|AndroidRuntime|sherpa|F DEBUG" $OUT/log.txt | cut -c1-220 | tail -120 >> $OUT/steps.txt
cat $OUT/steps.txt
