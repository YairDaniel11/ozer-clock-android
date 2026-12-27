package il.ozerishi.clock;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/**
 * השעונים שפוספסו: מתי היו אמורים לצלצל, השם והסיבה. הרשימה נפתחת מההתראה ומהתפריט, ונשארת גם אחרי
 * שההתראה נסגרה (MAX האחרונים). unseen = כמה מהם נוספו מאז שהמשתמש ראה - רק הם נספרים בהתראה.
 */
final class Missed {
    static final int MAX = 20;

    /** 0 = לא ידוע (שורה שנשמרה עד גרסה 1.7: רק שעה, בלי יום). */
    final long at;
    final String time, label, why;

    Missed(long at, String time, String label, String why) {
        this.at = at;
        this.time = time;
        this.label = label;
        this.why = why;
    }

    // ---------- שמירה ----------

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences("missed", Context.MODE_PRIVATE);
    }

    static synchronized void add(Context c, Missed m) {
        List<Missed> l = parse(sp(c).getString("lines", ""));
        int unseen = unseen(c);
        l.add(m);
        while (l.size() > MAX) l.remove(0);
        sp(c).edit().putString("lines", format(l)).putInt("unseen", Math.min(unseen + 1, l.size())).apply();
    }

    /** מהחדש לישן. */
    static List<Missed> all(Context c) {
        return latest(parse(sp(c).getString("lines", "")), MAX);
    }

    /** השעונים שנוספו מאז שהמשתמש ראה, מהחדש לישן. */
    static List<Missed> fresh(Context c) {
        return latest(parse(sp(c).getString("lines", "")), unseen(c));
    }

    /** עד 1.7 נשמרו רק שעונים שעוד לא נראו, בלי מונה. */
    static int unseen(Context c) {
        int size = parse(sp(c).getString("lines", "")).size();
        return Math.min(sp(c).getInt("unseen", size), size);
    }

    static synchronized void seen(Context c) {
        sp(c).edit().putInt("unseen", 0).apply();
    }

    // ---------- טקסט (פונקציות טהורות) ----------

    /**
     * n האחרונים שנוספו, ממוינים מהחדש לישן לפי זמן הצלצול: כשהטלפון היה כבוי כמה שעונים נוספים יחד,
     * לפי סדרם ברשימת השעונים ולא לפי השעה. שורות ישנות בלי רגע ידוע - בסוף.
     */
    static List<Missed> latest(List<Missed> added, int n) {
        List<Missed> l = new ArrayList<>(added.subList(Math.max(0, added.size() - n), added.size()));
        java.util.Collections.reverse(l);
        java.util.Collections.sort(l, new java.util.Comparator<Missed>() {
            @Override public int compare(Missed a, Missed b) { return a.at == b.at ? 0 : a.at > b.at ? -1 : 1; }
        });
        return l;
    }

    /** שורה לכל שעון: רגע, שעה, שם וסיבה, מופרדים בטאב. */
    static String format(List<Missed> l) {
        StringBuilder sb = new StringBuilder();
        for (Missed m : l) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(m.at).append('\t').append(clean(m.time)).append('\t').append(clean(m.label)).append('\t').append(clean(m.why));
        }
        return sb.toString();
    }

    private static String clean(String s) {
        return s.replace('\n', ' ').replace('\r', ' ').replace('\t', ' ');
    }

    static List<Missed> parse(String text) {
        List<Missed> l = new ArrayList<>();
        for (String line : text.split("\n")) {
            if (line.trim().length() == 0) continue;
            String[] p = line.split("\t", -1);
            if (p.length == 4) {
                long at = 0;
                try { at = Long.parseLong(p[0]); } catch (NumberFormatException ignored) { }
                l.add(new Missed(at, p[1], p[2], p[3]));
            } else {
                l.add(old(line));
            }
        }
        return l;
    }

    /** שורה מגרסה 1.7 ומטה: "9:00 (שם) - סיבה". */
    private static Missed old(String line) {
        int dash = line.lastIndexOf(" - ");
        String head = dash < 0 ? line : line.substring(0, dash);
        String why = dash < 0 ? "" : line.substring(dash + 3);
        int open = head.indexOf(" (");
        if (open < 0 || !head.endsWith(")")) return new Missed(0, head, "", why);
        return new Missed(0, head.substring(0, open), head.substring(open + 2, head.length() - 1), why);
    }

    /** הרגע שבו השעון היה אמור לצלצל: מופע שהגיע זמנו ועוד לא הופעל, אחרת המופע האחרון שהופעל. */
    static long due(Alarm a, long now) {
        if (a.nextAt > a.lastFired && a.nextAt <= now + Clock.EARLY) return a.nextAt;
        return a.lastFired > 0 ? a.lastFired : now;
    }

    /** "8:50 · שחרית" */
    String title() {
        return label.length() > 0 ? time + " · " + label : time;
    }

    /** "אתמול · הושתק אחרי 10 דקות בלי תגובה" */
    String details(long now) {
        if (at == 0) return why;
        String d = day(at, now);
        return why.length() > 0 ? d + " · " + why : d;
    }

    /** "היום" / "אתמול" / "יום שלישי" / "שבת" / "12.3" */
    static String day(long t, long now) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(t);
        Calendar n = Calendar.getInstance();
        n.setTimeInMillis(now);
        long ago = HebDate.rdOf(n) - HebDate.rdOf(c);
        if (ago == 0) return "היום";
        if (ago == 1) return "אתמול";
        int dow = c.get(Calendar.DAY_OF_WEEK);
        if (ago > 1 && ago < 7) return dow == Calendar.SATURDAY ? "שבת" : "יום " + Schedule.DAY_NAMES[dow - 1];
        return c.get(Calendar.DAY_OF_MONTH) + "." + (c.get(Calendar.MONTH) + 1);
    }

    /**
     * השורה שבהתראה כשיש כמה שעונים. קצרה בכוונה: במסך 240x320 טקסט ארוך נחתך, ובמקשים אי אפשר
     * להרחיב התראה - הפירוט המלא ברשימה שנפתחת בלחיצה.
     */
    static String summary(List<Missed> newestFirst) {
        if (newestFirst.size() > 3) return "לחץ לפירוט. האחרון: " + newestFirst.get(0).time;
        StringBuilder sb = new StringBuilder("לחץ לפירוט: ");
        for (int i = 0; i < newestFirst.size(); i++) {
            if (i > 0) sb.append(", ");
            sb.append(newestFirst.get(i).time);
        }
        return sb.toString();
    }
}
