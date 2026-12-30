# חוזה החיבור (Link) - שעון

Provider: `content://il.ozerishi.clock.link`, מוגן בהרשאת החתימה `il.ozerishi.permission.LINK` (מוצהרת גם באפליקציה הזו). רק אפליקציה שנחתמה באותו מפתח (עוזר אישי) יכולה לקרוא לו; אחרת מתקבל `SecurityException`.

כל הפעולות: `getContentResolver().call(Uri.parse("content://il.ozerishi.clock.link"), method, arg, extras)`. אין `query`/`insert`/`update`/`delete` (מחזירים ריק).

## התשובה (Bundle)
| מפתח | משמעות |
|---|---|
| `ok` | boolean |
| `error` | הודעה בעברית, מוכנה להקראה (רק כש-`ok=false`) |
| `api` | `1` |
| נתונים | ערך בודד כ-extra; רשימה במחרוזת JSON ב-`json` |

מתודה לא מוכרת: `ok=false, error="unsupported"`. `api` יעלה רק כשמשהו נשבר בחוזה. כל פעולה מסתיימת בפחות משנייה.

## ימים (`days`)
ביטים לפי `Calendar.DAY_OF_WEEK - 1`: ראשון=1, שני=2, שלישי=4, רביעי=8, חמישי=16, שישי=32, שבת=64. `0` = פעם אחת. כל יום = 127.

## בחירת שעון (`enable`, `disable`, `delete`, `skip_next`)
אחד מ: extra `id` (או `arg` מספרי), `hour` + `minute` (כל השעונים בשעה קבועה זו), `all=true` (או `arg="all"`).

## המתודות

**`info`** - `version`, `summary` (למשל "3 שעונים פעילים, טיימר אחד"), `alarms`, `alarms_active`, `timers`, `ringing` (boolean).

**`list`** - `json` = `[{id, hour, minute, days, days_text, label, enabled, next_at, when?, zman?, zman_text?, offset?, skip?, no_rest?}]` + `count`. `next_at` במילישניות (0 = לא יצלצל); `zman` = אינדקס זמן היום (שעון לפי זמני היום; `hour`/`minute` הם המופע האחרון שחושב).

**`next`** - `found` (boolean). אם נמצא: `id`, `hour`, `minute`, `label`, `next_at`, `when` ("מחר 6:00"), `until` ("בעוד 8 שעות").

**`set`** - יוצר שעון או עורך (עם `id`). extras: `hour`, `minute`, `days`, `weekdays_only` (כל יום בלי שבת וחג), `label`, `zman` (אינדקס) + `offset` (דקות, שלילי = לפני), `vibrate`, `snooze` (דקות, 0 = בלי), `repeats` (נודניק אוטומטי: כמה פעמים לחזור לבד אם לא עונים, 0-10), `sound`, `enabled`. בלי `days` = פעם אחת. שעון זהה שכבר קיים לא משוכפל (מופעל ומוחזר, `existing=true`). מחזיר `id`, `hour`, `minute`, `label`, `next_at`, `when`, `until`, `existing`, `edited`.

**`enable` / `disable`** - מחזיר `count` (ובשעון בודד גם פרטיו).

**`delete`** - מחזיר `count`. (אישור "מחק הכול" - באחריות העוזר.)

**`skip_next`** - דילוג על הצלצול הבא ("אל תעיר אותי מחר"), בלי לכבות. בלי בחירה - על השעון הקרוב. מחזיר `id`, `skipped_at`, `skipped_when`, `label`, `next_at`, `when`.

**`snooze`** - `arg` או extra `minutes` (ברירת מחדל: לפי השעון). רק לשעון שמצלצל עכשיו, אחרת `error="אין שעון מצלצל עכשיו."`. מחזיר `minutes`.

**`dismiss`** - מכבה שעון (או טיימר) שמצלצל עכשיו.

**`timer_set`** - `seconds` (או `arg`), `label`. מחזיר `id`, `seconds`, `end_at`, `text`.

**`timer_list`** - `json` = `[{id, label, length, left, state, end_at?}]` (שניות; `state` = running/paused/fired) + `count`.

**`timer_cancel`** - `id` / `all=true`; בלי בחירה - היחיד, או הקרוב להסתיים. מחזיר `count`.

**`backup`** - כותב `Ozer/clock-backup.json`. מחזיר `path`, `alarms`.

## דוגמה
```java
Bundle e = new Bundle();
e.putInt("hour", 6); e.putInt("minute", 30); e.putBoolean("weekdays_only", true);
Bundle r = getContentResolver().call(Uri.parse("content://il.ozerishi.clock.link"), "set", null, e);
if (r.getBoolean("ok")) speak("השעון נקבע " + r.getString("when"));
else speak(r.getString("error"));
```
