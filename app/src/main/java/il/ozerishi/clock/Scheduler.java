package il.ozerishi.clock;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import java.util.Calendar;
import java.util.List;
import java.util.TimeZone;

/**
 * תזמון ב-AlarmManager: תמיד התראה אחת בלבד - לאירוע הקרוב ביותר (שעון, סוף נודניק או טיימר).
 * כשהיא מגיעה, AlarmReceiver מצלצל ומתזמן את הבאה. כך אין רישומים ישנים שנשארים (הבאג של המקור:
 * ביטול חלקי של התזמון), ואחרי כל שינוי פשוט מחשבים מחדש.
 *
 * 4.4: setExact. 5+: setAlarmClock (לא נדחה ב-Doze, ומוצג במערכת כ"השעון הבא").
 * טיימרים מתוזמנים בנפרד (PendingIntent משלהם) ב-setExactAndAllowWhileIdle, כדי שהמערכת לא תציג סוף
 * טיימר כ"השעון המעורר הבא" (במסך הנעילה, בשורת המצב ובאפליקציות שקוראות getNextAlarmClock).
 * 12+: נדרשת הרשאת שעון מדויק (USE_EXACT_ALARM מ-13, SCHEDULE_EXACT_ALARM ב-12); בלעדיה - setAndAllowWhileIdle.
 * טלפון כבוי: אם המכשיר תומך בהתראה שמדליקה אותו (powerOffAlarm), גם היא מתוזמנת לשעון הקרוב.
 * התראה נפרדת (UPCOMING) לפני השעון ("השעון יצלצל בעוד שעה"), אם הוגדרה.
 */
final class Scheduler {
    private Scheduler() { }

    static final String ACTION_FIRE = "il.ozerishi.clock.FIRE";
    static final String ACTION_UPCOMING = "il.ozerishi.clock.UPCOMING";

    static int piFlags() {
        int f = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) f |= PendingIntent.FLAG_IMMUTABLE;
        return f;
    }

    private static PendingIntent fireIntent(Context c) {
        Intent i = new Intent(c, AlarmReceiver.class).setAction(ACTION_FIRE);
        return PendingIntent.getBroadcast(c, 1, i, piFlags());
    }

    /** סוף טיימר: אותה פעולה (Clock.fire אוסף את כל מה שהגיע זמנו), request code נפרד. */
    private static PendingIntent timerIntent(Context c) {
        Intent i = new Intent(c, AlarmReceiver.class).setAction(ACTION_FIRE);
        return PendingIntent.getBroadcast(c, 4, i, piFlags());
    }

    /** סוף הטיימר הקרוב שרץ, או 0 אם אין. */
    static long nextTimerEnd(List<Timer> timers) {
        long first = 0;
        for (Timer t : timers) {
            if (t.state == Timer.RUNNING && (first == 0 || t.endAt < first)) first = t.endAt;
        }
        return first;
    }

    private static PendingIntent upcomingIntent(Context c, int id) {
        Intent i = new Intent(c, AlarmReceiver.class).setAction(ACTION_UPCOMING).putExtra("id", id);
        return PendingIntent.getBroadcast(c, 2, i, piFlags());
    }

    /** האם מותר לתזמן התראה מדויקת (אנדרואיד 12+ דורש הרשאה). */
    static boolean canExact(Context c) {
        if (Build.VERSION.SDK_INT < 31) return true;
        try {
            AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            return am.canScheduleExactAlarms();
        } catch (Throwable t) {
            return true;
        }
    }

    /** מחשב את המופע הבא של כל שעון ומתזמן את האירוע הקרוב. */
    static synchronized void update(Context c) {
        final long now = System.currentTimeMillis();
        final TimeZone tz = TimeZone.getDefault();
        final Zmanim.City city = Clock.city(c);
        // {אירוע השעונים הקרוב (כולל נודניק), השעון הקרוב (בלי נודניק), המזהה שלו, סוף הטיימר הקרוב}
        long[] ev = Store.get(c).edit(new Store.Edit<long[]>() {
            @Override public long[] apply(List<Alarm> alarms, List<Timer> timers) {
                long first = 0, firstAlarm = 0, firstId = 0;
                for (Alarm a : alarms) {
                    if (a.skip > 0 && a.skip < now - Clock.LATE) a.skip = 0;
                    if (a.enabled) {
                        // מופע שהגיע זמנו ועוד לא הופעל (ההתראה בדרך) - לא מדלגים עליו
                        boolean pending = a.nextAt > 0 && a.nextAt > a.lastFired && a.nextAt <= now;
                        if (!pending) a.nextAt = Schedule.next(a, Math.max(now, a.lastFired), tz, city);
                        if (a.nextAt > 0 && a.zman >= 0) {
                            Calendar k = Calendar.getInstance(tz);
                            k.setTimeInMillis(a.nextAt);
                            a.hour = k.get(Calendar.HOUR_OF_DAY);
                            a.minute = k.get(Calendar.MINUTE);
                        }
                        if (a.nextAt > 0 && a.snoozeUntil == 0 && (firstAlarm == 0 || a.nextAt < firstAlarm)) {
                            firstAlarm = a.nextAt;
                            firstId = a.id;
                        }
                    } else {
                        a.nextAt = 0;
                    }
                    long e = Clock.event(a);
                    if (e > 0 && (first == 0 || e < first)) first = e;
                }
                return new long[]{first, firstAlarm, firstId, nextTimerEnd(timers)};
            }
        });
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        PendingIntent fire = fireIntent(c);
        if (ev[0] == 0) {
            am.cancel(fire);
        } else {
            setExact(c, am, Math.max(ev[0], now + 500), fire, true);
        }
        PendingIntent timer = timerIntent(c);
        if (ev[3] == 0) {
            am.cancel(timer);
        } else {
            setExact(c, am, Math.max(ev[3], now + 500), timer, false);
        }
        powerOffAlarm(c, am, ev[1] > now ? ev[1] : 0);
        // התראה לפני השעון
        int before = Prefs.UPCOMING[Json.clamp(Prefs.upcoming(c), 0, Prefs.UPCOMING.length - 1)];
        PendingIntent up = upcomingIntent(c, (int) ev[2]);
        if (before > 0 && ev[1] > 0) {
            long at = ev[1] - before * 60000L;
            if (at > now) {
                Notifier.cancelUpcoming(c);
                setExact(c, am, at, up, false);
            } else {
                am.cancel(up);
                Notifier.upcoming(c, (int) ev[2], ev[1]);
            }
        } else {
            am.cancel(up);
            Notifier.cancelUpcoming(c);
        }
        Notifier.timers(c);
        legacyNextAlarm(c, ev[1]);
    }

    /**
     * שעון כשהטלפון כבוי: אנדרואיד הרגיל לא מעיר טלפון כבוי. בחלק מהמכשירים (שבבי Spreadtrum, MediaTek,
     * Qualcomm) יש סוג התראה מוסתר שמדליק את המכשיר לפני השעון. מחפשים אותו בהשתקפות לפי השם, ואם
     * הוא קיים - מתזמנים בו גם את השעון הקרוב (PendingIntent נפרד). אם לא - אין מה לעשות, והשעון
     * יצלצל רק אם הטלפון יודלק עד רבע שעה אחרי הזמן (אחרת "פוספס").
     */
    private static void powerOffAlarm(Context c, AlarmManager am, long at) {
        Integer type = powerOffType();
        if (type == null) return;
        PendingIntent pi = PendingIntent.getBroadcast(c, 5,
                new Intent(c, AlarmReceiver.class).setAction(ACTION_FIRE), piFlags());
        try {
            if (at <= 0) {
                am.cancel(pi);
            } else if (Build.VERSION.SDK_INT >= 19) {
                am.setExact(type, at, pi);
            } else {
                am.set(type, at, pi);
            }
        } catch (Throwable t) {
            Files.log("שעון בטלפון כבוי: " + t);
        }
    }

    private static Integer powerType;
    private static boolean powerTypeChecked;

    /** סוג ההתראה שמדליק טלפון כבוי, אם המערכת מגדירה כזה (שמות שונים אצל יצרני שבבים שונים). */
    static synchronized Integer powerOffType() {
        if (powerTypeChecked) return powerType;
        powerTypeChecked = true;
        for (String name : new String[]{"POWER_OFF_WAKEUP", "RTC_POWEROFF_WAKEUP", "POWER_OFF_ALARM", "RTC_POWEROFF"}) {
            try {
                java.lang.reflect.Field f = AlarmManager.class.getDeclaredField(name);
                if (f.getType() == int.class && java.lang.reflect.Modifier.isStatic(f.getModifiers())) {
                    f.setAccessible(true);
                    powerType = f.getInt(null);
                    Files.log("סוג התראה לטלפון כבוי: " + name + "=" + powerType);
                    return powerType;
                }
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    private static void setExact(Context c, AlarmManager am, long at, PendingIntent pi, boolean clock) {
        try {
            if (Build.VERSION.SDK_INT >= 21 && clock && canExact(c)) {
                PendingIntent show = PendingIntent.getActivity(c, 3,
                        new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), piFlags());
                am.setAlarmClock(new AlarmManager.AlarmClockInfo(at, show), pi);
            } else if (Build.VERSION.SDK_INT >= 23) {
                if (canExact(c)) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
                else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
            } else {
                am.setExact(AlarmManager.RTC_WAKEUP, at, pi);
            }
        } catch (SecurityException e) {
            // אין הרשאת שעון מדויק (אנדרואיד 12+) - התראה לא מדויקת עדיף על כלום
            Files.log("תזמון מדויק נדחה: " + e);
            if (Build.VERSION.SDK_INT >= 23) am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
            else am.set(AlarmManager.RTC_WAKEUP, at, pi);
        }
    }

    /**
     * אנדרואיד 4.4: סמל השעון בשורת המצב ו"השעון הבא" במסך הנעילה (next_alarm_formatted - גם העוזר קורא
     * אותו כשהשעון לא מותקן). מ-5 המערכת יודעת לבד, דרך setAlarmClock.
     */
    private static void legacyNextAlarm(Context c, long at) {
        if (Build.VERSION.SDK_INT >= 21) return;
        String text = "";
        if (at > 0) {
            Calendar k = Calendar.getInstance();
            k.setTimeInMillis(at);
            text = Schedule.DAY_LETTERS[k.get(Calendar.DAY_OF_WEEK) - 1] + " " + Schedule.hm(at);
        }
        try {
            android.provider.Settings.System.putString(c.getContentResolver(), "next_alarm_formatted", text);
        } catch (Throwable ignored) {
        }
        try {
            Intent i = new Intent("android.intent.action.ALARM_CHANGED");
            i.putExtra("alarmSet", at > 0);
            c.sendBroadcast(i);
        } catch (Throwable ignored) {
        }
    }
}
