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
ui(){ local i; for i in 1 2 3; do [[ "$(python3 ci/ui.py texts)" == Unfortunately* ]] || break; adb shell input keyevent 23; adb shell input keyevent 23; sleep 1; done; python3 ci/ui.py "$@"; }
adb shell pm disable com.android.providers.contacts >/dev/null 2>&1
k(){ for x in "$@"; do adb shell input keyevent $x; sleep 0.7; done; }
is(){ if [[ "$2" == *"$3"* ]]; then echo "PASS $1: $2"; else echo "FAIL $1: got '$2' want '$3'"; BAD=1; fi; }
start(){ timeout 15 adb shell am start -n $A/.MainActivity "$@" >/dev/null; sleep 4; }
# seed <json-list של [id,label,דקות מעכשיו (שלילי = עבר),silence]>
seed(){ adb shell am force-stop $A; python3 - "$(adb shell date +%s | tr -d '\r')" "$1" > /tmp/clock.json <<'PY'
import json,sys,time
now=int(sys.argv[1]); L=[]
for i,l,m,s in json.loads(sys.argv[2]):
    t=now+int(m*60); g=time.gmtime(t)
    L.append(dict(id=i,hour=g.tm_hour,minute=g.tm_min,days=127,no_rest=False,chol_hamoed=True,label=l,sound="-",sound_title="",vibrate=True,snooze=10,silence=s,ring_mode=0,enabled=True,zman=-1,offset=0,created=1,skip=0,snooze_until=0,last_fired=0,next_at=t*1000))
print(json.dumps(dict(format=1,next_id=50,alarms=L,timers=[]),ensure_ascii=False))
PY
adb push /tmp/clock.json $P/files/clock.json >/dev/null 2>&1; adb shell "chown \$(stat -c %u:%g $P 2>/dev/null || ls -ld $P | awk '{print \$2\":\"\$3}') $P/files/clock.json"; adb shell chmod 666 $P/files/clock.json; [ $API -ge 23 ] && adb shell restorecon $P/files/clock.json; }
shade(){ if [ $API -ge 24 ]; then adb shell cmd statusbar expand-notifications; else adb shell service call statusbar 1 >/dev/null; fi; sleep 2; }
miss(){ adb shell cat $P/shared_prefs/missed.xml | tr -d '\r'; }
hm(){ python3 -c "import json,sys;print(['%d:%02d'%(a['hour'],a['minute']) for a in json.load(open('/tmp/clock.json'))['alarms'] if a['label']==sys.argv[1]][0])" "$1"; }
menu(){ if [ $TOUCH = 0 ]; then k 82; else k 82; fi; sleep 1; }
adb shell setprop persist.sys.timezone UTC
G=""; [ $API -ge 23 ] && G="-g"
adb install $G -r old.apk | tail -1; [ $API -ge 34 ] && adb shell appops set $A USE_FULL_SCREEN_INTENT allow
start; k 4; adb shell mkdir -p $P/files
echo "== גרסה 1.7: שני שעונים פוספסו, ואז עדכון"
seed '[[1,"אחד",-40,10],[2,"",-30,10]]'; O1=$(hm "אחד"); O2=$(hm ""); start; sleep 3; miss; shade; shot old-shade; k 4; k 3
adb install $G -r app/build/outputs/apk/debug/ozer-clock.apk | tail -1; sleep 4; is "גרסה" "$(adb shell dumpsys package $A | grep -m1 versionName)" "v1.8"
start; menu; ui texts; ui down "שעונים שפוספסו" || ui tap "שעונים שפוספסו"; [ $TOUCH = 0 ] && k 23 || ui tap "שעונים שפוספסו"; sleep 2; shot upgraded-list
T="$(ui texts)"; is "אחרי עדכון: עם שם" "$T" "$O1 · אחד"; is "אחרי עדכון: בלי שם" "$T" "$O2"; k 4 3
echo "== שלושה חדשים: שניים מאוחרים ואחד שהושתק"
seed '[[5,"שחרית",-26,10],[6,"",-1465,10],[7,"שיעור ערב עם שם ארוך במיוחד",1.1,1]]'; N1=$(hm "שחרית"); N2=$(hm ""); N3=$(hm "שיעור ערב עם שם ארוך במיוחד"); start; k 3
for i in $(seq 40); do miss | grep -q "הושתק אחרי דקה" && break; sleep 4; done; sleep 3; miss; k 3; sleep 1
shade; shot shade; T="$(ui texts)"; is "כותרת" "$T" "3 שעונים פוספסו"; [ $API = 19 ] && is "סדר לפי זמן" "$T" "$N1 · שחרית - הטלפון היה כבוי או שהשעה שונתה|$N2 - "
ui tap "שעונים פוספסו"; sleep 4; shot list; T="$(ui texts)"
is "כותרת הרשימה" "$T" "שעונים שפוספסו"; is "הושתק" "$T" "$N3 · שיעור ערב"; is "סיבה" "$T" "היום · הושתק אחרי דקה בלי תגובה"; is "שחרית" "$T" "$N1 · שחרית|היום"
echo "focus: $(ui focus)"
if [ $TOUCH = 0 ]; then
  for i in 1 2 3 4 5 6; do k 20; echo "down $i: $(ui focus)"; done; is "חץ מגיע לסגירה" "$(ui focus)" "סגירה"; shot list-end; k 23; sleep 1; T="$(ui texts)"
else
  adb shell input swipe $((W/2)) $((H*2/3)) $((W/2)) $((H/3)) 300; sleep 1; shot list-end; T="$(ui texts)"; is "אתמול" "$T" "אתמול · הטלפון היה כבוי"; ui tap "סגירה"; sleep 1; T="$(ui texts)"
fi
[[ "$T" == *"שעונים שפוספסו"* ]] && { echo "FAIL not closed"; BAD=1; }
shade; T="$(ui texts)"; [[ "$T" == *פוספס* ]] && { echo "FAIL notification still there: $T"; BAD=1; }; k 4
echo "== ספירה חדשה אחרי שנראו, ואפליקציה פתוחה"
seed '[[8,"יחיד",-20,10]]'; S=$(hm "יחיד"); start; sleep 3; shade; shot single; T="$(ui texts)"; is "אחד בלבד" "$T" "השעון של $S פוספס"; ui tap "פוספס"; sleep 3; T="$(ui texts)"; is "נפתח כשהאפליקציה פתוחה" "$T" "$S · יחיד"
k 4; k 3; start; T="$(ui texts)"; [[ "$T" == *"שעונים שפוספסו"* ]] && { echo "FAIL list reopened"; BAD=1; }
echo "== תפריט"; menu; shot menu; k 4
echo "@@CRASH"; adb logcat -d | grep -E "FATAL|WindowLeaked|BadToken" -A6 | head -30; echo "@@END bad=$BAD"; exit $BAD
