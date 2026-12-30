package il.ozerishi.clock;

import java.util.Calendar;
import java.util.Locale;
import java.util.TimeZone;

/**
 * חישוב המופע הבא של שעון, וטקסטים לתצוגה. בלי Context - נבדק ב-ScheduleTest.
 * כל החישובים לפי שעון הקיר באזור הזמן הנתון, כך שמעבר שעון קיץ לא מזיז שעון של 6:00.
 */
final class Schedule {
    private Schedule() { }

    /** כמה ימים קדימה לחפש (שעון לפי זמני היום בקו רוחב קיצוני עלול לא להתקיים בכל יום). */
    private static final int MAX_DAYS = 800;

    /**
     * המופע הבא של השעון אחרי after (מילישניות; אחרי ממש), או 0 אם אין.
     * מתחשב בימים, ב"לא בשבת ובחג", בזמני היום (city) ובדילוג (skip).
     */
    static long next(Alarm a, long after, TimeZone tz, Zmanim.City city) {
        Calendar day = Calendar.getInstance(tz);
        day.setTimeInMillis(after);
        // מתחילים יום אחד אחורה: שעון לפי זמן עם היסט חיובי גדול יכול ליפול אחרי חצות
        day.add(Calendar.DAY_OF_MONTH, -1);
        midnight(day);
        for (int i = 0; i < MAX_DAYS; i++) {
            if (dayAllowed(a, day)) {
                int mins = minutesOf(a, day, city);
                if (mins != Integer.MIN_VALUE) {
                    long t = at(day, mins);
                    if (t > after && t > a.skip) return t;
                }
            }
            day.add(Calendar.DAY_OF_MONTH, 1);
        }
        return 0;
    }

    /** תחילת היום הבא (חצות) לפי שעון הקיר. */
    static long endOfDay(long now, TimeZone tz) {
        Calendar day = Calendar.getInstance(tz);
        day.setTimeInMillis(now);
        midnight(day);
        day.add(Calendar.DAY_OF_MONTH, 1);
        return day.getTimeInMillis();
    }

    /**
     * "כיבוי לכל היום": המופע האחרון של השעון אחרי after ולפני end (בדרך כלל יש רק אחד ביום), או 0 אם
     * אין לו מופע עד אז. שמים אותו ב-skip, וכל המופעים עד אליו לא יצלצלו.
     */
    static long lastBefore(Alarm a, long after, long end, TimeZone tz, Zmanim.City city) {
        long last = 0, t = after;
        for (int i = 0; i < 1440; i++) {
            long n = next(a, t, tz, city);
            if (n == 0 || n >= end) break;
            last = n;
            t = n;
        }
        return last;
    }

    /** האם השעון יכול לצלצל ביום הזה (לפי הימים בשבוע ולפי שבת/חג). */
    static boolean dayAllowed(Alarm a, Calendar day) {
        int dow = day.get(Calendar.DAY_OF_WEEK);
        if (a.days != 0 && (a.days & (1 << (dow - 1))) == 0) return false;
        return !(a.noRest && RestDays.skipped(HebDate.rdOf(day), a.cholHamoed));
    }

    /** דקות מחצות שבהן השעון מצלצל ביום הזה (יכול להיות שלילי או מעבר ל-1440 בשעון לפי זמן), או MIN_VALUE. */
    static int minutesOf(Alarm a, Calendar day, Zmanim.City city) {
        if (a.zman < 0) return a.hour * 60 + a.minute;
        if (city == null || a.zman >= Zmanim.NAMES.length) return Integer.MIN_VALUE;
        int[] z = Zmanim.of(day, city);
        if (z == null) return Integer.MIN_VALUE;
        return z[a.zman] + a.offset;
    }

    static void midnight(Calendar c) {
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
    }

    /** הרגע שבו שעון הקיר מראה mins (דקות מחצות של day; מחוץ ל-0..1439 -> יום קודם/הבא). */
    static long at(Calendar day, int mins) {
        Calendar c = (Calendar) day.clone();
        // בלי Math.floorDiv (API 24)
        int m = ((mins % 1440) + 1440) % 1440;
        int shift = (mins - m) / 1440;
        if (shift != 0) c.add(Calendar.DAY_OF_MONTH, shift);
        c.set(Calendar.HOUR_OF_DAY, m / 60);
        c.set(Calendar.MINUTE, m % 60);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    // ---------- טקסטים ----------

    static final String[] DAY_LETTERS = {"א'", "ב'", "ג'", "ד'", "ה'", "ו'", "ש'"};
    static final String[] DAY_NAMES = {"ראשון", "שני", "שלישי", "רביעי", "חמישי", "שישי", "שבת"};

    /** "פעם אחת" / "כל יום" / "ימי חול בלבד" / "א'-ה'" / "א' ג' ה'". */
    static String daysText(Alarm a) {
        String s;
        if (a.days == 0) s = "פעם אחת";
        else if (a.days == Alarm.EVERY_DAY && a.noRest) return a.cholHamoed ? "ימי חול בלבד" : "ימי חול בלבד, בלי חול המועד";
        else if (a.days == Alarm.EVERY_DAY) s = "כל יום";
        else if (a.days == Alarm.SUN_THU) s = "א'-ה'";
        else if (a.days == Alarm.SUN_FRI) s = "א'-ו'";
        else {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 7; i++) {
                if ((a.days & (1 << i)) == 0) continue;
                if (sb.length() > 0) sb.append(' ');
                sb.append(DAY_LETTERS[i]);
            }
            s = sb.toString();
        }
        if (a.noRest) s += a.cholHamoed ? " · בלי שבת וחג" : " · בלי שבת, חג וחול המועד";
        return s;
    }

    static String hm(int h, int m) {
        return String.format(Locale.ROOT, "%d:%02d", h, m);
    }

    static String hm(long t) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(t);
        return hm(c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE));
    }

    /** "הנץ החמה" / "30 דקות לפני הנץ החמה" / "שעה אחרי השקיעה". */
    static String zmanText(int zman, int offset) {
        String name = zman >= 0 && zman < Zmanim.NAMES.length ? Zmanim.NAMES[zman] : "?";
        if (offset == 0) return "ב" + name;
        return duration(Math.abs(offset)) + (offset < 0 ? " לפני " : " אחרי ") + name;
    }

    /** "דקה" / "5 דקות" / "שעה" / "שעה ו-10 דקות" / "שעתיים". */
    static String duration(int minutes) {
        int h = minutes / 60, m = minutes % 60;
        String hs = h == 0 ? "" : h == 1 ? "שעה" : h == 2 ? "שעתיים" : h + " שעות";
        String ms = m == 0 ? "" : m == 1 ? "דקה" : m == 30 && h > 0 ? "חצי" : m + " דקות";
        if (hs.length() == 0) return ms.length() == 0 ? "0 דקות" : ms.equals("חצי") ? "30 דקות" : ms;
        if (ms.length() == 0) return hs;
        return hs + " ו" + (ms.equals("חצי") ? "חצי" : "-" + ms);
    }

    /** "בעוד 8 שעות ו-12 דקות" (מעוגל למעלה לדקה). */
    static String until(long t, long now) {
        long mins = (t - now + 59999) / 60000;
        if (mins <= 0) return "עכשיו";
        if (mins < 60 * 48) return "בעוד " + duration((int) mins);
        return "בעוד " + (mins / 1440) + " ימים";
    }

    /** "היום 6:00" / "מחר 6:00" / "יום שלישי 6:00" / "12.3 6:00". */
    static String when(long t, long now) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(t);
        Calendar n = Calendar.getInstance();
        n.setTimeInMillis(now);
        long dt = HebDate.rdOf(c) - HebDate.rdOf(n);
        String time = hm(c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE));
        if (dt == 0) return "היום " + time;
        if (dt == 1) return "מחר " + time;
        if (dt > 1 && dt < 7) {
            int dow = c.get(Calendar.DAY_OF_WEEK);
            return (dow == Calendar.SATURDAY ? "שבת " : "יום " + DAY_NAMES[dow - 1] + " ") + time;
        }
        return c.get(Calendar.DAY_OF_MONTH) + "." + (c.get(Calendar.MONTH) + 1) + " " + time;
    }

    /** משך טיימר: "9:05" / "1:02:03". */
    static String clock(long ms) {
        long s = (ms + 999) / 1000;
        long h = s / 3600, m = (s / 60) % 60, sec = s % 60;
        if (h > 0) return String.format(Locale.ROOT, "%d:%02d:%02d", h, m, sec);
        return String.format(Locale.ROOT, "%d:%02d", m, sec);
    }

    /**
     * משך טיימר מטקסט: "10" = 10 דקות, "1:30" = שעה וחצי, "90s"/"90ש" = 90 שניות, "1:02:03" = שעות:דקות:שניות.
     * מחזיר שניות, או -1.
     */
    static int parseDuration(String s) {
        String t = s.trim().replace('.', ':').replace('*', ':').replace(' ', ':');
        try {
            if (t.endsWith("s") || t.endsWith("ש")) {
                int v = Integer.parseInt(t.substring(0, t.length() - 1).replace(":", ""));
                return v > 0 && v <= 24 * 3600 ? v : -1;
            }
            String[] p = t.split(":+");
            int v;
            if (p.length == 1) v = Integer.parseInt(p[0]) * 60;
            else if (p.length == 2) v = Integer.parseInt(p[0]) * 3600 + Integer.parseInt(p[1]) * 60;
            else if (p.length == 3) v = Integer.parseInt(p[0]) * 3600 + Integer.parseInt(p[1]) * 60 + Integer.parseInt(p[2]);
            else return -1;
            return v > 0 && v <= 24 * 3600 ? v : -1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }
}
