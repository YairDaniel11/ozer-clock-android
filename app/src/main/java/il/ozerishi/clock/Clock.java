package il.ozerishi.clock;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import java.util.ArrayList;
import java.util.List;
import java.util.TimeZone;

/**
 * הפעולות על השעונים והטיימרים - משותפות למסכים, ל-AlarmReceiver ולממשק החיבור (Link).
 * כל פעולה משנה את Store ואז changed(): תזמון מחדש, גיבוי אוטומטי ורענון המסכים הפתוחים.
 */
final class Clock {
    private Clock() { }

    /** שעון שמגיע עד שנייה וחצי מוקדם נחשב "הגיע" (AlarmManager לפעמים מקדים מעט). */
    static final long EARLY = 1500;
    /** שעון שהזמן שלו עבר לפני יותר מזה (טלפון כבוי, שינוי שעה) - לא מצלצל, אלא "פוספס". */
    static final long LATE = 15 * 60 * 1000L;

    interface Listener {
        void onClockChanged();
    }

    private static final List<Listener> listeners = new ArrayList<>();
    private static final Handler main = new Handler(Looper.getMainLooper());

    static void listen(Listener l) {
        synchronized (listeners) {
            if (!listeners.contains(l)) listeners.add(l);
        }
    }

    static void unlisten(Listener l) {
        synchronized (listeners) {
            listeners.remove(l);
        }
    }

    /** אחרי כל שינוי: תזמון, גיבוי אוטומטי, ורענון מסכים (בתהליכון הראשי). */
    static void changed(Context c) {
        Scheduler.update(c);
        Backup.auto(c);
        main.post(new Runnable() {
            @Override public void run() {
                List<Listener> copy;
                synchronized (listeners) {
                    copy = new ArrayList<>(listeners);
                }
                for (Listener l : copy) {
                    try {
                        l.onClockChanged();
                    } catch (Throwable t) {
                        Files.log("רענון מסך: " + t);
                    }
                }
            }
        });
    }

    static Zmanim.City city(Context c) {
        return Zmanim.city(Prefs.city(c));
    }

    // ---------- שעונים ----------

    /** שעון חדש עם ברירות המחדל מההגדרות (עדיין לא נשמר). */
    static Alarm newAlarm(Context c, int hour, int minute) {
        Alarm a = new Alarm();
        a.hour = hour;
        a.minute = minute;
        a.days = Prefs.defDays(c);
        a.noRest = Prefs.defNoRest(c);
        a.cholHamoed = Prefs.defCholHamoed(c);
        a.sound = Prefs.defSound(c);
        a.soundTitle = Prefs.defSoundTitle(c);
        a.vibrate = Prefs.defVibrate(c);
        a.snooze = Prefs.defSnooze(c);
        a.silence = Prefs.defSilence(c);
        a.ringMode = Prefs.defRingMode(c);
        a.enabled = true;
        return a;
    }

    /** שמירת שעון חדש או ערוך (מאפס את התזמון שלו). מחזיר את המזהה. */
    static int save(Context c, Alarm a) {
        Alarm x = a.copy();
        x.resetSchedule();
        int id = Store.get(c).putAlarm(x);
        Files.log("שעון " + id + " נשמר: " + Schedule.hm(x.hour, x.minute) + " " + Schedule.daysText(x)
                + (x.zman >= 0 ? " " + Schedule.zmanText(x.zman, x.offset) : "") + (x.enabled ? "" : " (כבוי)"));
        changed(c);
        return id;
    }

    static boolean setEnabled(Context c, final int id, final boolean on) {
        Boolean ok = Store.get(c).edit(new Store.Edit<Boolean>() {
            @Override public Boolean apply(List<Alarm> alarms, List<Timer> timers) {
                for (Alarm a : alarms) {
                    if (a.id != id) continue;
                    a.enabled = on;
                    a.resetSchedule();
                    return true;
                }
                return false;
            }
        });
        if (ok) {
            Files.log("שעון " + id + (on ? " הופעל" : " כובה"));
            changed(c);
        }
        return ok;
    }

    static int delete(Context c, java.util.Collection<Integer> ids) {
        int n = Store.get(c).deleteAlarms(ids);
        if (n > 0) {
            Files.log("נמחקו " + n + " שעונים: " + ids);
            RingService.forget(c, ids);
            changed(c);
        }
        return n;
    }

    /**
     * דילוג על המופע הבא ("אל תעיר אותי מחר"), בלי לכבות. מחזיר את זמן המופע שדולג, או 0 אם אין מופע
     * (שעון כבוי). שעון חד-פעמי - פשוט נכבה.
     */
    static long skipNext(Context c, final int id) {
        final long now = System.currentTimeMillis();
        final TimeZone tz = TimeZone.getDefault();
        final Zmanim.City city = city(c);
        Long r = Store.get(c).edit(new Store.Edit<Long>() {
            @Override public Long apply(List<Alarm> alarms, List<Timer> timers) {
                for (Alarm a : alarms) {
                    if (a.id != id) continue;
                    if (!a.enabled) return 0L;
                    long n = Schedule.next(a, Math.max(now, a.lastFired), tz, city);
                    if (n == 0) return 0L;
                    if (a.once()) {
                        a.enabled = false;
                        a.resetSchedule();
                    } else {
                        a.skip = n;
                        a.nextAt = 0;
                        a.snoozeUntil = 0;
                    }
                    return n;
                }
                return 0L;
            }
        });
        if (r > 0) {
            Files.log("שעון " + id + ": דילוג על " + Schedule.when(r, now));
            changed(c);
        }
        return r;
    }

    static boolean unskip(Context c, final int id) {
        Boolean ok = Store.get(c).edit(new Store.Edit<Boolean>() {
            @Override public Boolean apply(List<Alarm> alarms, List<Timer> timers) {
                for (Alarm a : alarms) {
                    if (a.id != id || a.skip == 0) continue;
                    a.skip = 0;
                    a.nextAt = 0;
                    return true;
                }
                return false;
            }
        });
        if (ok) changed(c);
        return ok;
    }

    /** נודניק לשעון: יצלצל שוב בעוד minutes דקות. */
    static void snooze(Context c, final int id, final int minutes) {
        final long until = System.currentTimeMillis() + minutes * 60000L;
        Store.get(c).edit(new Store.Edit<Void>() {
            @Override public Void apply(List<Alarm> alarms, List<Timer> timers) {
                for (Alarm a : alarms) if (a.id == id) a.snoozeUntil = until;
                return null;
            }
        });
        Files.log("שעון " + id + ": נודניק " + minutes + " דקות");
        changed(c);
    }

    /** כיבוי שעון שצלצל (או ביטול נודניק). */
    static void dismiss(Context c, final int id) {
        Store.get(c).edit(new Store.Edit<Void>() {
            @Override public Void apply(List<Alarm> alarms, List<Timer> timers) {
                for (Alarm a : alarms) if (a.id == id) a.snoozeUntil = 0;
                return null;
            }
        });
        Files.log("שעון " + id + ": כובה");
        changed(c);
    }

    /** השעון הקרוב (כולל נודניק): {זמן, מזהה}, או null. */
    static long[] next(Context c) {
        long best = 0, id = 0;
        for (Alarm a : Store.get(c).alarms()) {
            long e = event(a);
            if (e > 0 && (best == 0 || e < best)) {
                best = e;
                id = a.id;
            }
        }
        return best == 0 ? null : new long[]{best, id};
    }

    /** הרגע הבא שבו השעון יצלצל: סוף הנודניק או המופע הבא. 0 = לא יצלצל. */
    static long event(Alarm a) {
        long e = a.enabled ? a.nextAt : 0;
        if (a.snoozeUntil > 0 && (e == 0 || a.snoozeUntil < e)) e = a.snoozeUntil;
        return e;
    }

    // ---------- צלצול ----------

    static final class Due {
        final List<Integer> alarms = new ArrayList<>();
        final List<Integer> timers = new ArrayList<>();
        final List<Alarm> missed = new ArrayList<>();

        boolean ringing() {
            return !alarms.isEmpty() || !timers.isEmpty();
        }
    }

    /**
     * מה הגיע זמנו עכשיו: שעונים (מופע או סוף נודניק) וטיימרים. מסמן אותם כהופעלו (lastFired, שעון
     * חד-פעמי נכבה) - כך שאותו מופע לא יצלצל פעמיים. שעון שאיחר ביותר מ-LATE - "פוספס" ולא מצלצל.
     */
    static Due collectDue(Context c, final long now) {
        final Due d = new Due();
        Store.get(c).edit(new Store.Edit<Void>() {
            @Override public Void apply(List<Alarm> alarms, List<Timer> timers) {
                for (Alarm a : alarms) {
                    if (a.snoozeUntil > 0 && a.snoozeUntil <= now + EARLY) {
                        long late = now - a.snoozeUntil;
                        a.snoozeUntil = 0;
                        if (late < LATE) d.alarms.add(a.id);
                        else d.missed.add(a.copy());
                        continue;
                    }
                    if (a.enabled && a.nextAt > 0 && a.nextAt > a.lastFired && a.nextAt <= now + EARLY) {
                        long late = now - a.nextAt;
                        Alarm before = a.copy();
                        a.lastFired = a.nextAt;
                        a.nextAt = 0;
                        if (a.once()) a.enabled = false;
                        if (late < LATE) d.alarms.add(a.id);
                        else d.missed.add(before);
                    }
                }
                for (Timer t : timers) {
                    if (t.state == Timer.RUNNING && t.endAt <= now + EARLY) {
                        t.state = Timer.FIRED;
                        d.timers.add(t.id);
                    }
                }
                return null;
            }
        });
        return d;
    }

    /** מההתראה המתוזמנת, מהפעלת הטלפון ומשינוי שעה: מצלצל במה שהגיע זמנו, מודיע על מה שפוספס, ומתזמן. */
    static void fire(Context c, String why) {
        long now = System.currentTimeMillis();
        Due d = collectDue(c, now);
        for (Alarm a : d.missed) {
            Files.log("שעון " + a.id + " פוספס (" + why + ")");
            Notifier.missed(c, a, "השעון לא צלצל בזמן (הטלפון היה כבוי, או שהשעה שונתה)");
        }
        if (d.ringing()) {
            Files.log("מצלצל (" + why + "): שעונים " + d.alarms + ", טיימרים " + d.timers);
            RingService.start(c, d.alarms, d.timers);
        }
        changed(c);
    }

    // ---------- טיימרים ----------

    static int startTimer(Context c, int seconds, String label) {
        Timer t = new Timer();
        t.label = label == null ? "" : label.trim();
        t.length = seconds * 1000L;
        t.endAt = System.currentTimeMillis() + t.length;
        t.state = Timer.RUNNING;
        int id = Store.get(c).putTimer(t);
        Prefs.setLastTimer(c, seconds);
        Files.log("טיימר " + id + ": " + Schedule.clock(t.length) + (t.label.length() > 0 ? " " + t.label : ""));
        changed(c);
        return id;
    }

    static boolean pauseTimer(Context c, int id) {
        Timer t = Store.get(c).timer(id);
        if (t == null || t.state != Timer.RUNNING) return false;
        t.remaining = t.left(System.currentTimeMillis());
        t.state = Timer.PAUSED;
        Store.get(c).putTimer(t);
        changed(c);
        return true;
    }

    static boolean resumeTimer(Context c, int id) {
        Timer t = Store.get(c).timer(id);
        if (t == null || t.state != Timer.PAUSED) return false;
        t.endAt = System.currentTimeMillis() + t.remaining;
        t.state = Timer.RUNNING;
        Store.get(c).putTimer(t);
        changed(c);
        return true;
    }

    /** עוד דקה (גם לטיימר שהסתיים - מתחיל שוב לדקה). */
    static boolean addMinute(Context c, int id) {
        Timer t = Store.get(c).timer(id);
        if (t == null) return false;
        long now = System.currentTimeMillis();
        if (t.state == Timer.PAUSED) t.remaining += 60000L;
        else if (t.state == Timer.RUNNING) t.endAt += 60000L;
        else {
            t.endAt = now + 60000L;
            t.state = Timer.RUNNING;
        }
        Store.get(c).putTimer(t);
        changed(c);
        return true;
    }

    static boolean cancelTimer(Context c, int id) {
        boolean ok = Store.get(c).deleteTimer(id);
        if (ok) {
            Files.log("טיימר " + id + " בוטל");
            RingService.forgetTimer(c, id);
            changed(c);
        }
        return ok;
    }
}
