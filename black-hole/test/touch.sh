# Runs on the virtual phone as root: a real finger (kernel touch events), with pictures taken all the way through.
W=$1; H=$2; Y=$((H*62/100)); D=/data/local/tmp/s; rm -rf $D; mkdir -p $D
EV=$(getevent -pl 2>/dev/null | awk '/^add device/{d=$NF} /name:.*multi_touch_1"/{print d; exit}')
[ -z "$EV" ] && EV=$(getevent -pl 2>/dev/null | awk '/^add device/{d=$NF} /ABS_MT_POSITION_X/{print d; exit}')
MAX=$(getevent -pl $EV | grep ABS_MT_POSITION_X | grep -o 'max [0-9]*' | cut -d' ' -f2)
echo "touch device $EV max $MAX"
T0=$(date +%s%3N); say(){ echo "$(( $(date +%s%3N) - T0 )) ms  $1  pid=$(pidof com.blackhole.app)"; }
N=1
at(){ sendevent $EV 3 53 $(($1*MAX/W)); sendevent $EV 3 54 $(($2*MAX/H)); sendevent $EV 0 0 0; }
down(){ N=$((N+1)); sendevent $EV 3 47 0; sendevent $EV 3 57 $N; sendevent $EV 3 58 50; at $1 $2; }
up(){ sendevent $EV 3 47 0; sendevent $EV 3 57 4294967295; sendevent $EV 0 0 0; }
tap(){ down $1 $2; sleep 0.05; up; }
( while [ ! -f $D/stop ]; do t=$(( $(date +%s%3N) - T0 )); screencap -p $D/$(printf %06d $t).png; done ) &
say "hold"; down $((W*14/1080)) $Y; sleep 3
say "drag"; at $((W*2/10)) $Y; at $((W*3/10)) $Y; at $((W*4/10)) $((Y-20)); sleep 1.5
say "fling"; for x in 45 55 65 76 88; do at $((W*x/100)) $((Y-20-x/2)); done; up
say "flung"; sleep 3
say "tap middle"; tap $((W/2)) $((H/2)); sleep 0.7
say "tap left"; tap $((W/3)) $((H/3)); sleep 0.4
say "tap right edge"; tap $((W-6)) $((H/2)); sleep 1.2
say "edge gesture"; down 3 $((H/2)); for x in 8 16 24 32 40; do at $((W*x/100)) $((H/2)); done; up
say "gesture done"; sleep 6; touch $D/stop; wait; say "end"
