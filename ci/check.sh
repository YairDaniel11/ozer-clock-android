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
  adb shell am start -W -n $A/.MainActivity >/dev/null; sleep 1
  local t=$(( $(adb shell date +%s | tr -d '\r') )); local s=$((t%60)); [ $s -gt 45 ] && sleep $((62-s))
  local h=$(adb shell date +%H | tr -d '\r') m=$(adb shell date +%M | tr -d '\r'); local x=$(( (10#$h*60+10#$m+1)%1440 ))
  adb shell am start -W -a android.intent.action.SET_ALARM --ei android.intent.extra.alarm.HOUR $((x/60)) --ei android.intent.extra.alarm.MINUTES $((x%60)) --es android.intent.extra.alarm.MESSAGE $1 --ez android.intent.extra.alarm.SKIP_UI true -n $A/.ApiActivity >/dev/null
  [ -n "$2" ] && { sleep 1; eval "$2"; }
  for i in $(seq 50); do adb shell dumpsys window windows | grep -E "mCurrentFocus|mFocusedWindow" | grep -q RingActivity && { sleep 2; echo "ringing $1"; return; }; adb shell dumpsys activity activities | grep -E "ResumedActivity" | grep -q RingActivity && { sleep 2; echo "ringing $1"; return; }; sleep 2; done; echo "FAIL $1 not ringing"; BAD=1; }
G=""; [ $API -ge 23 ] && G="-g"
adb install $G -r app/build/outputs/apk/debug/ozer-clock.apk | tail -1
adb shell input keyevent 82; adb shell wm dismiss-keyguard 2>/dev/null
[ $API -ge 31 ] && adb shell appops set $A SCHEDULE_EXACT_ALARM allow
[ $API -ge 34 ] && adb shell appops set $A USE_FULL_SCREEN_INTENT allow
adb shell am start -W -n $A/.MainActivity >/dev/null; sleep 4; shot first; k 4; sleep 1
adb shell mkdir -p $P/files; seed
edit(){ adb shell am start -W -n $A/.EditActivity --ei id $1 >/dev/null; sleep 2; }
sel(){ if [ $TOUCH = 0 ] || [ "$2" = keys ]; then ui down "$1" && k 23; else ui tap "$1"; fi; sleep 1.5; }

echo "== 2: עריכת שעון קיים"
edit 1; shot edit; sel "שעה"; T="$(ui texts)"; is "קבועה - ישר לשעה" "$T" "דקות"; [[ "$T" == *"לפי זמני היום"* ]] && { echo "FAIL asks type"; BAD=1; }; shot edit-hour; k 4; k 4
edit 2; sel "שעה"; T="$(ui texts)"; is "זמן היום - ישר לרשימת הזמנים" "$T" "לפי איזה זמן"; [[ "$T" == *"שעה קבועה"* ]] && { echo "FAIL asks type"; BAD=1; }; shot edit-zman; k 4; k 4
adb shell am start -W -n $A/.EditActivity --ez new true --ei minutes 400 >/dev/null; sleep 2; ui down "שעה" 19 >/dev/null 2>&1; [ $TOUCH = 1 ] && ui tap "שעה" || k 23; sleep 1.5; T="$(ui texts)"; is "חדש - עדיין שואל" "$T" "שעה קבועה"; shot new-type; k 4; k 4; k 22; k 23
echo "== 1: נודניק מותאם"
edit 3; T="$(ui texts)"; is "ערך 7 מוצג" "$T" "7 דקות"; k 4
edit 1; sel "נודניק"; shot snooze-list; sel "זמן אחר"; shot snooze-wheel; k 8 14; sleep 1; shot snooze-typed; k 66; sleep 1
T="$(ui texts)"; is "17 דקות בשורה" "$T" "17 דקות"; shot edit-17; k 17; sleep 2
is "נשמר 17" "$(field kavua snooze)" "17"; is "שאר השעון לא השתנה" "$(field kavua hour):$(field kavua minute)" "6:15"
adb shell am start -W -n $A/.SettingsActivity >/dev/null; sleep 2; sel "נודניק"; sel "זמן אחר"; k 10; sleep 2; k 66; sleep 1; is "ברירת מחדל 3" "$(ui texts)" "3 דקות"
sel "נודניק"; sel "זמן אחר"; k 9; k 66; sleep 1; is "ברירת מחדל 2" "$(pref def_snooze)" 'value="2"'
echo "== 3: מקש אישור"
is "אין ערך שמור" "[$(pref ring_key)]" "[]"
ui texts; ringnow aa; F="$(ui focus)"; is "ברירת מחדל: מיקוד" "$F" "כיבוי"; shot ring-dismiss; k 23; sleep 2; is "אישור כיבה" "$(snoozed aa)" "0"; adb shell dumpsys window windows | grep -E "mCurrentFocus" | grep -q RingActivity && { echo "FAIL still ringing"; BAD=1; }
adb shell am start -W -n $A/.SettingsActivity >/dev/null; sleep 2; sel "מקש אישור"; shot key-choose; sel "נודניק"; shot key-row; is "נשמר נודניק" "$(pref ring_key)" 'value="1"'; k 3
ringnow bb; is "נודניק: מיקוד" "$(ui focus)" "נודניק 2 דקות"; shot ring-snooze; k 23; sleep 2; is "אישור = נודניק 2" "$(snoozed bb)" "2"
if [ $TOUCH = 1 ]; then
  ringnow cc 'adb shell input swipe $((W/2)) $((H*3/4)) $((W/2)) $((H/2)) 200'; is "אחרי נגיעה: מיקוד" "$(ui focus)" "נודניק"; k 23; sleep 2; is "אחרי נגיעה: אישור ראשון פועל" "$(snoozed cc)" "2"
  ringnow dd; ui tap "כיבוי"; sleep 2; is "נגיעה אחת בכיבוי" "$(snoozed dd)" "0"; adb shell dumpsys window windows | grep -E "mCurrentFocus" | grep -q RingActivity && { echo "note: a window still rings"; ui texts; }
  ringnow ee; ui tap "נודניק"; sleep 2; is "נגיעה אחת בנודניק" "$(snoozed ee)" "2"
fi
ringnow ff; k 20; is "מעבר בחץ לכיבוי" "$(ui focus)" "כיבוי"; k 18; sleep 2; is "# מכבה" "$(snoozed ff)" "0"
adb shell am start -W -n $A/.MainActivity >/dev/null; sleep 1; adb shell am start -W -a android.intent.action.SET_TIMER --ei android.intent.extra.alarm.LENGTH 6 --ez android.intent.extra.alarm.SKIP_UI true -n $A/.ApiActivity >/dev/null
for i in $(seq 15); do sleep 2; T="$(ui texts)"; [[ "$T" == *עצירה* ]] && break; done; is "טיימר: מיקוד על עצירה" "$(ui focus)" "עצירה"; shot timer; k 23; sleep 1
is "הבחירה בגיבוי" "$(adb shell cat /sdcard/Ozer/clock-backup.json /sdcard/Android/data/$A/files/Ozer/clock-backup.json /sdcard/Android/data/$A/files/clock-backup.json 2>/dev/null | grep -o ring_key | head -1)" "ring_key"
echo "@@LOG"; adb shell cat $(adb shell find /sdcard/ -name "*.txt" -path "*zer*" 2>/dev/null | tr -d '\r') 2>/dev/null | tail -40
echo "@@CRASH"; adb logcat -d | grep -E "FATAL|WindowLeaked|BadToken" -A6 | head -40; echo "@@END bad=$BAD"
exit $BAD
