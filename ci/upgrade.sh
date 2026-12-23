#!/bin/bash
export PATH=$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$PATH
C=~/.android/avd/qin.avd/config.ini
sed -i '/hw.lcd\|hw.ramSize\|hw.dPad\|hw.mainKeys\|hw.keyboard/d' $C
printf "hw.lcd.width=$W\nhw.lcd.height=$H\nhw.lcd.density=$D\nhw.ramSize=2048\nhw.dPad=yes\nhw.mainKeys=yes\nhw.keyboard=yes\n" >> $C
[ $TOUCH = 0 ] && echo "hw.screen=no-touch" >> $C
mksdcard 200M /tmp/sd.img
emulator -avd qin -sdcard /tmp/sd.img -no-window -no-audio -no-boot-anim -no-snapshot -gpu swiftshader_indirect -memory 2048 > /tmp/emu.log 2>&1 &
timeout 200 adb wait-for-device
for i in $(seq 120); do [ "$(timeout 5 adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && break; sleep 2; done; sleep 10
adb root; sleep 4; timeout 60 adb wait-for-device; adb shell getprop ro.build.version.release; adb shell wm size
A=il.ozerishi.clock; N=0; P=/data/data/$A; BAD=0
shot(){ N=$((N+1)); sleep 1; adb shell screencap -p /data/local/tmp/s.png; adb pull /data/local/tmp/s.png s.png >/dev/null 2>&1; convert s.png -resize 480x -quality 75 s.jpg; echo "@@SHOT $(printf %02d $N) $1 $(base64 -w0 s.jpg)"; }
ui(){ python3 ci/ui.py "$@"; }
k(){ for x in "$@"; do adb shell input keyevent $x; sleep 0.7; done; }
is(){ if [[ "$2" == *"$3"* ]]; then echo "PASS $1: $2"; else echo "FAIL $1: got '$2' want '$3'"; BAD=1; fi; }
pref(){ adb shell cat $P/shared_prefs/clock.xml | grep "\"$1\"" | tr -d '\r'; }
field(){ adb shell cat $P/files/clock.json | python3 -c "import sys,json,time;o=json.load(sys.stdin);print([a.get('$2') for a in o['alarms'] if a['label']=='$1'][0])"; }
snoozed(){ local u=$(field "$1" snooze_until); local now=$(adb shell date +%s | tr -d '\r'); echo $(( u > 0 ? (u/1000 - now + 30)/60 : 0 )); }
# כותב קובץ נתונים ישן (מגרסה קודמת) עם שעונים לדוגמה
seed(){ adb shell am force-stop $A; python3 - "$@" > /tmp/clock.json <<'PY'
import json
al=lambda i,l,**k:dict(dict(id=i,hour=6,minute=15,days=127,no_rest=False,chol_hamoed=True,label=l,sound="-",sound_title="",vibrate=True,snooze=10,silence=10,ring_mode=0,enabled=False,zman=-1,offset=0,created=1,skip=0,snooze_until=0,last_fired=0,next_at=0),**k)
print(json.dumps(dict(format=1,next_id=5,alarms=[al(1,"kavua"),al(2,"zman",zman=4,offset=-25),al(3,"sheva",snooze=7,hour=8)],timers=[]),ensure_ascii=False))
PY
adb push /tmp/clock.json $P/files/clock.json >/dev/null 2>&1; adb shell chmod 666 $P/files/clock.json; adb shell "chown \$(stat -c %u:%g $P 2>/dev/null || ls -ld $P | awk '{print \$2\":\"\$3}') $P/files/clock.json" 2>/dev/null; [ $API -ge 23 ] && adb shell restorecon $P/files/clock.json; }
ringnow(){ # קובע שעון לדקה הבאה ומחכה לצלצול. האפליקציה פתוחה: באנדרואיד חדש מסך הצלצול לא נפתח מעל אפליקציה אחרת
  timeout 12 adb shell am start -n $A/.MainActivity >/dev/null; sleep 1
  local t=$(( $(adb shell date +%s | tr -d '\r') )); local s=$((t%60)); [ $s -gt 45 ] && sleep $((62-s))
  local h=$(adb shell date +%H | tr -d '\r') m=$(adb shell date +%M | tr -d '\r'); local x=$(( (10#$h*60+10#$m+1)%1440 ))
  timeout 12 adb shell am start -a android.intent.action.SET_ALARM --ei android.intent.extra.alarm.HOUR $((x/60)) --ei android.intent.extra.alarm.MINUTES $((x%60)) --es android.intent.extra.alarm.MESSAGE $1 --ez android.intent.extra.alarm.SKIP_UI true -n $A/.ApiActivity >/dev/null
  [ -n "$2" ] && { sleep 1; eval "$2"; }
  for i in $(seq 50); do adb shell dumpsys window windows | grep -E "mCurrentFocus|mFocusedWindow" | grep -q RingActivity && { sleep 2; echo "ringing $1"; return; }; adb shell dumpsys activity activities | grep -E "ResumedActivity" | grep -q RingActivity && { sleep 2; echo "ringing $1"; return; }; sleep 2; done; echo "FAIL $1 not ringing"; BAD=1; }
G=""; [ $API -ge 23 ] && G="-g"
adb install $G -r old.apk | tail -1; adb shell dumpsys package $A | grep -m1 versionName
timeout 12 adb shell am start -n $A/.MainActivity >/dev/null; sleep 4; k 4
sa(){ timeout 12 adb shell am start -a android.intent.action.SET_ALARM --ei android.intent.extra.alarm.HOUR $1 --ei android.intent.extra.alarm.MINUTES $2 --es android.intent.extra.alarm.MESSAGE $3 --ez android.intent.extra.alarm.SKIP_UI true -n $A/.ApiActivity >/dev/null; sleep 1; }
sa 5 40 aa; sa 7 25 bb
timeout 12 adb shell am start -n $A/.SettingsActivity >/dev/null; sleep 2; ui tap "השתקה אוטומטית"; sleep 1; ui tap "אחרי 3 דקות"; sleep 2
B="$(adb shell cat $P/files/clock.json | tr -d '\r')"; S="$(pref def_silence)"
adb install -r app/build/outputs/apk/debug/ozer-clock.apk | tail -1; sleep 3
is "גרסה" "$(adb shell dumpsys package $A | grep -m1 versionName)" "v1.6"
timeout 12 adb shell am start -n $A/.MainActivity >/dev/null; sleep 3; shot after
C="$(adb shell cat $P/files/clock.json | tr -d '\r')"; python3 - "$B" "$C" <<'PY' && echo "PASS alarms kept" || { echo "FAIL alarms"; BAD=1; }
import json,sys
a,b=[[{k:v for k,v in x.items() if k not in("next_at",)} for x in json.loads(s)["alarms"]] for s in sys.argv[1:3]]
print(len(a),len(b)); sys.exit(0 if a==b and len(a)==2 else 1)
PY
is "הגדרה נשמרה" "$(pref def_silence)" 'value="3"'; echo "old: $S"
T="$(ui texts)"; is "השעונים מוצגים" "$T" "bb"
echo "@@CRASH"; adb logcat -d | grep -E "FATAL" -A6 | head -20; echo "@@END bad=$BAD"; exit $BAD
