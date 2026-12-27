# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

# עוזר אישי - שעון

שעון מעורר וטיימרים בעברית, אופליין, מאנדרואיד 4.4 עד 16 (Java, minSdk 19, compileSdk/targetSdk 36, בלי AndroidX, ממשק בקוד בלי XML, RTL, מתאים למכשירי מקשים). אפליקציה נלווית ל"עוזר אישי" (`C:\Users\HP\Desktop\מאגרי גיטאב\אפליקציות\עוזר אישי`, אפיון ב-`docs/ecosystem.md` שם, פרק 3), אבל **עובדת מלאה גם בלי העוזר**. מזהה: `il.ozerishi.clock`. כל התקשורת עם המשתמש וכל הטקסטים באפליקציה - בעברית בלבד.

## בנייה והרצה
- רק ב-GitHub Actions (`.github/workflows/build.yml`). לא לבנות מקומית ולא להוריד SDK/NDK/JDK/Gradle. בדיקות יחידה ב-JVM (`app/src/test`, JUnit 4) ב-job `test`; ה-job `app` תלוי בו.
- **כל push ל-main מפרסם Release בשם `v1.N`** (N = מספר תגיות `v1.*` שכבר קיימות; הראשונה v1.0), עם `ozer-clock.apk`. `versionName` זהה, `versionCode` = מספר הריצה. הוחלט במפורש ע"י המשתמש; pull request בונה בלבד.
- לעקוב אחרי הבנייה: `gh run list -L 1`, `gh run view <id> --log-failed`. הרשת (NetFree) מנתקת לפעמים - לנסות שוב.
- AGP 8.9.1, Gradle 8.11.1 (בלי wrapper). ה-APK נקרא `ozer-clock.apk` (`outputFileName` = שם הפרויקט) - לא לשנות.
- `testOptions.unitTests.returnDefaultValues = true`: מחלקות אנדרואיד (כולל org.json) הן סטאבים - לבדוק רק פונקציות טהורות (`Schedule`, `Ring`, `HebDate`...).
- חתימה: `app/debug.keystore` (העתק של המפתח של "עוזר אישי", סיסמה android, alias androiddebugkey) - **חובה**, כי ההרשאה `il.ozerishi.permission.LINK` היא מסוג signature ועובדת רק בין אפליקציות שנחתמו באותו מפתח.
- API: לוודא מול API 19; כל קריאה חדשה יותר - מאחורי `Build.VERSION.SDK_INT`, ובלי מתודות Java 8+ (`Math.floorDiv` ועוד).

## ארכיטקטורה
- שני אירועי AlarmManager לכל היותר: `Scheduler.update` מחשב מחדש אחרי כל שינוי ובכל אתחול/שינוי שעה/עדכון את השעון הקרוב (כולל נודניק) ואת סוף הטיימר הקרוב. שעונים: 21+ `setAlarmClock`; טיימרים (PendingIntent נפרד, request code 4) - בלי `setAlarmClock`, כדי שלא יוצגו במערכת כ"השעון הבא". 23+ `setExactAndAllowWhileIdle`, 19 `setExact`; 31+ בלי הרשאת מדויק - נפילה ל-`setAndAllowWhileIdle`. שניהם שולחים FIRE, ו-`Clock.fire` אוסף כל מה שהגיע זמנו.
- `Alarm`/`Timer` - נתונים; `Schedule.next` - חישוב טהור של המופע הבא (שעון קיר, בטוח למעבר שעון קיץ, ימי חול בלבד לפי הלוח העברי, זמני היום, דילוג). `Store` - `files/clock.json`, מסונכרן, מחזיר עותקים; שינוי רק דרך `edit`. `Clock` - ה-facade: כל שינוי עובר `Clock.changed` (תזמון + גיבוי + מסכים).
- צלצול: `AlarmReceiver` -> `Clock.fire` -> `RingService` (foreground specialUse, תור, MediaPlayer על STREAM_ALARM, רטט, עוצמה עולה, השתקה אוטומטית) + `RingActivity` (מעל מסך הנעילה; מקשים: ✱/ספרות = נודניק, # = ביטול, אישור = הכפתור הממוקד, ובתחילת הצלצול הוא לפי `Prefs.ringKey`). שעון שאיחר יותר מ-15 דקות - התראת "פוספס" ולא צלצול. `Missed` - רשימת השעונים שפוספסו (20 האחרונים), נפתחת מההתראה ומהתפריט.
- `Backup` - `Ozer/clock-backup.json` (מפתח חדש ב-`Prefs` - להוסיף ל-`Backup.EXCLUDED` אם הוא מצב מכשיר). כותרת, `clock-backup.prev.json` ודחיית גרסה חדשה - לפי `BackupFormat` (משותף לכל האפליקציות). באנדרואיד 10+ כשהגיבוי בתיקייה הפרטית - גם עותק ב-`Documents/Ozer` (`SharedBackup`, MediaStore, בלי הרשאה), ושחזור ממנו דרך "שחזור מקובץ אחר" (בוחר הקבצים). `Root` - שלב אופציונלי (su): גיבוי/ייבוא/השבתת השעון המקורי.
- `ApiActivity` - הכוונים הסטנדרטיים של AlarmClock (SET_ALARM וכו'). `Link` (חיבור לעוזר) - ראו `docs/link.md`.
- קבצים שהועתקו מ"עוזר אישי" (commit 9f4977b): `Ui`, `HebDate`, `Holidays`, `Zmanim`, `SunTimes`, `Files` (חלקי), `Updater`. תיקון בהם - לשקול להחיל גם שם (הערה בראש כל קובץ).

## כללי ממשק (קבועים, מהמשתמש)
- **אישור/המשך/שמירה - תמיד בצד שמאל. ביטול/חזרה - תמיד בצד ימין. בכל שורת כפתורים הכפתורים מתחלקים שווה בשווה על כל רוחב החלון** - גם כפתור יחיד (סגירה/ביטול/חזרה) נמתח על כל הרוחב.
- הכול דרך `Ui`: `pair(ok, cancel)` (חצי-חצי), `trio(ok, middle, cancel)` (שליש-שליש, הפעולה הנוספת באמצע), `single(b)`. השורה LTR קבועה (גם מתחת ל-API 17), לכן הארגומנטים לפי הסדר משמאל לימין. אסור לבנות שורת כפתורים ידנית.

## מלכודות
- `setBackgroundResource` מאפס padding; `nextFocusLeft/Right` פיזיים ולא מתהפכים ב-RTL.
- אין תמיכה ב-Direct Boot: על מכשיר מוצפן (FBE) שעון שמגיע לפני הפתיחה הראשונה אחרי אתחול לא יצלצל עד שהמכשיר ננעל/נפתח.
- אין push לריפו של "עוזר אישי" משם, ולא לערוך אותו מכאן.

- `Tls` (עדכון גרסה, רק מתחת לאנדרואיד 8): GitHub מקבל רק צפני GCM, וב-4.4 המערכת יודעת אותם אבל לא מכירה את שמותיהם - מוסיפים אותם ב-reflection. בנוסף חסרות תעודות השורש של GitHub (גם באנדרואיד 5-7) - הן ב-`app/src/main/resources/il/ozerishi/clock/roots.pem`. האימות תמיד קודם מול המערכת (כולל תעודת משתמש, נטפרי), ורק אם היא דוחה - מול roots.pem. אסור להחליש אימות. אם העדכון נכשל שוב במכשירים ישנים - לבדוק מי חותם ל-`api.github.com`, `github.com` ו-`release-assets.githubusercontent.com` (מ-Actions, לא מרשת מסוננת) ולעדכן את roots.pem ואת `TlsTest`.
- קוד משותף (תאריך עברי, זמני היום, חגים, גיבוי, PrivateCopy): מקור האמת הוא המאגר ozer-common. לא לשנות עותק כאן לבד: לתקן שם ולהריץ `java tools/DriftCheck.java <ozer-common> <המאגר הזה> --sync`. ה-CI בודק שאין סטייה.
