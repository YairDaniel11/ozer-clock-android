package il.ozerishi.clock;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.Arrays;
import java.util.Calendar;
import java.util.List;

public class MissedTest {
    private static long t(int y, int mo, int d, int h, int m) {
        Calendar c = Calendar.getInstance();
        c.clear();
        c.set(y, mo - 1, d, h, m);
        return c.getTimeInMillis();
    }

    @Test public void roundTrip() {
        Missed a = new Missed(5, "8:50", "שחרית\tב\nג", "הושתק");
        Missed b = new Missed(6, "9:00", "", "כבוי");
        List<Missed> l = Missed.parse(Missed.format(Arrays.asList(a, b)));
        assertEquals(2, l.size());
        assertEquals(5, l.get(0).at);
        assertEquals("8:50 · שחרית ב ג", l.get(0).title());
        assertEquals("9:00", l.get(1).title());
        assertEquals("כבוי", l.get(1).why);
        assertEquals(0, Missed.parse("").size());
    }

    @Test public void linesFromOldVersions() {
        List<Missed> l = Missed.parse("8:40 - השעון הושתק\n9:00 (שיעור - ערב (ב)) - השעון הושתק אחרי 10 דקות בלי תגובה");
        assertEquals("8:40", l.get(0).title());
        assertEquals("השעון הושתק", l.get(0).details(1));
        assertEquals("9:00 · שיעור - ערב (ב)", l.get(1).title());
        assertEquals("השעון הושתק אחרי 10 דקות בלי תגובה", l.get(1).details(1));
    }

    @Test public void days() {
        long now = t(2026, 12, 27, 0, 10); // יום ראשון
        assertEquals("היום", Missed.day(t(2026, 12, 27, 0, 5), now));
        assertEquals("אתמול", Missed.day(t(2026, 12, 26, 23, 55), now));
        assertEquals("יום שישי", Missed.day(t(2026, 12, 25, 9, 0), now));
        assertEquals("יום שני", Missed.day(t(2026, 12, 21, 9, 0), now));
        assertEquals("20.12", Missed.day(t(2026, 12, 20, 9, 0), now));
        assertEquals("אתמול · כבוי", new Missed(t(2026, 12, 26, 9, 0), "9:00", "", "כבוי").details(now));
    }

    @Test public void dueTime() {
        long now = t(2026, 12, 27, 9, 10), at = t(2026, 12, 27, 9, 0);
        Alarm a = new Alarm();
        a.lastFired = at;
        a.nextAt = at + 86400000L; // הושתק: המופע הבא כבר חושב
        assertEquals(at, Missed.due(a, now));
        a.nextAt = at;
        a.lastFired = at - 86400000L; // הטלפון היה כבוי: עוד לא הופעל
        assertEquals(at, Missed.due(a, now));
    }

    @Test public void newestFirst() {
        Missed old1 = new Missed(0, "8:00", "", ""), old2 = new Missed(0, "9:00", "", "");
        Missed today = new Missed(200, "7:00", "", ""), yesterday = new Missed(100, "7:30", "", "");
        List<Missed> l = Missed.latest(Arrays.asList(old1, old2, today, yesterday), 20);
        assertEquals(Arrays.asList(today, yesterday, old2, old1), l);
        assertEquals(Arrays.asList(today, yesterday), Missed.latest(Arrays.asList(old1, old2, today, yesterday), 2));
    }

    @Test public void notificationLine() {
        Missed a = new Missed(1, "8:50", "שחרית", ""), b = new Missed(1, "8:40", "", "");
        assertEquals("לחץ לפירוט: 8:50, 8:40", Missed.summary(Arrays.asList(a, b)));
        assertEquals("לחץ לפירוט. האחרון: 8:50", Missed.summary(Arrays.asList(a, b, b, b)));
    }
}
