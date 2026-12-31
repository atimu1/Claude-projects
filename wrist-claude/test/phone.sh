#!/bin/bash
# Opens each tab of the phone app on a virtual phone and takes pictures.
OUT=${OUT:-/tmp/shots}; mkdir -p $OUT; P=com.wristclaude.app
shot(){ adb exec-out screencap -p > $OUT/$1.png; }
adb shell settings put global hide_error_dialogs 1
adb install -r "$1"; sleep 60; adb logcat -c
adb shell am start -W -n $P/.MainActivity; sleep 5; shot 0_setup; adb shell input swipe 500 1900 500 500; sleep 2; shot 0_setup2; adb shell input swipe 500 1900 500 500; sleep 2; shot 0_setup3
n=1; for x in 160 420 670; do adb shell input swipe 500 600 500 2000 200; adb shell input tap $x ${Y:-370}; sleep 2; shot ${n}a; adb shell input swipe 500 1900 500 500; sleep 2; shot ${n}b; n=$((n+1)); done
adb logcat -d | grep -E "FATAL|AndroidRuntime|wristclaude" | tail -40 > $OUT/log.txt; cat $OUT/log.txt
