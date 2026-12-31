#!/bin/bash
# Runs the real watch app on a virtual watch and talks to it. Pictures and logs go to $OUT.
OUT=${OUT:-/tmp/shots}; mkdir -p $OUT; P=com.wristclaude.app; D=/data/data/$P
shot(){ adb exec-out screencap -p > $OUT/$1.png; }
note(){ echo "== $*" | tee -a $OUT/steps.txt; adb shell log -t WristTest "'$*'"; echo "== $*" >> $OUT/servers.txt; }
play(){ adb push -q $1.pcm /data/local/tmp/x >/dev/null; adb shell "mkdir -p $D/files; cp /data/local/tmp/x $D/files/tmp.pcm; chown -R $U:$U $D/files; restorecon -R $D/files; mv $D/files/tmp.pcm $D/files/say.pcm"; }
home(){ adb shell input keyevent KEYCODE_HOME; sleep 2; }
adb root; sleep 4; adb wait-for-device
adb install -r "$1" | tee -a $OUT/steps.txt
adb shell settings put global stay_on_while_plugged_in 3
sleep 60   # a new watch is still setting itself up
adb shell 'ip route; ping -c 1 -W 2 10.0.2.2' | tee -a $OUT/steps.txt
adb logcat -G 8M; adb logcat -c
U=$(adb shell stat -c %U $D | tr -d '\r')
adb shell pm grant $P android.permission.RECORD_AUDIO; adb shell pm grant $P android.permission.POST_NOTIFICATIONS
cat > s.xml <<X
<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map><string name="claude_key">sk-ant-test</string><string name="groq_key">gsk_test</string><boolean name="wake" value="true" /></map>
X
adb shell mkdir -p $D/shared_prefs; adb push s.xml $D/shared_prefs/s.xml; adb shell chown -R $U:$U $D/shared_prefs; adb shell restorecon -R $D/shared_prefs
adb shell settings put secure tts_default_synth $P
note button press, question, follow-up, goodbye
adb shell am start -W -n $P/.AskActivity | tail -3; sleep 1; play ask0; sleep 1.5; shot 01_listening; sleep 6; shot 02_answering
sleep 4; shot 03_followup_wait; play more0; sleep 6; shot 04_followup; sleep 3; play stop1; sleep 5; shot 05_after_goodbye
adb shell cmd role add-role-holder android.app.role.ASSISTANT $P; adb shell settings get secure voice_interaction_service | tee -a $OUT/steps.txt
home; note ordinary talk, nothing should happen; for i in 0 1 2; do play talk$i; sleep 8; done; for i in 0 1 2; do note sound-alike $i; play near$i; sleep 8; done; shot 06_still_watch_face
for i in 0 1 2; do note hey claude and question, voice $i; play call$i; sleep 7; shot 07_called$i; sleep 14; home; done
note only hey claude, then a pause, then the question; play name0; sleep 5; shot 08_name; play ask1; sleep 7; shot 09_name_then_question; sleep 14; home
note interrupt a long answer; play call0; sleep 8; shot 10_long; play name0; sleep 3; shot 10_long_interrupted; play stop1; sleep 12; home
note after the app is killed; adb shell kill -9 $(adb shell pidof $P); sleep 12; play call0; sleep 7; shot 11_after_kill; sleep 14
adb shell top -b -n 2 -d 20 | grep -i wristclaude | tail -1 | tee -a $OUT/steps.txt
adb logcat -d > $OUT/log.txt
grep -E "Wrist(Ear|Talk|Test)|FATAL|AndroidRuntime|F DEBUG" $OUT/log.txt | cut -c1-200 | tail -150 >> $OUT/steps.txt
cat $OUT/steps.txt | cut -c1-170
want(){ n=$(grep -c "$1" $OUT/$3); [ "$n" -ge "$2" ] && echo "ok: $4 ($n)" || { echo "MISSING: $4 ($n of $2)"; bad=1; }; }
want "CLAUDE .*claude-haiku" 8 servers.txt "questions that reached Claude"; want "not meant for Claude" 3 steps.txt "sound-alikes dropped"
want "VOICE stopped" 1 steps.txt "interrupted while speaking"; want "VOICE says" 12 steps.txt "sentences spoken"
grep -q FATAL $OUT/steps.txt && bad=1; exit ${bad:-0}
