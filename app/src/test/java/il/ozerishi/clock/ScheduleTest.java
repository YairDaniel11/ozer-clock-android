package il.ozerishi.clock;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Calendar;
import java.util.TimeZone;

/** בדיקות לחישוב המופע הבא של שעון (Schedule.next). */
public class ScheduleTest {
    private static final TimeZone TZ = TimeZone.getTimeZone("Asia/Jerusalem");

    private static long t(int y, int mo, int d, int h, int mi) {
        Calendar c = Calendar.getInstance(TZ);
        c.clear();
        c.set(y, mo - 1, d, h, mi, 0);
        return c.getTimeInMillis();
    }

    private static Alarm alarm(int h, int m, int days) {
        Alarm a = new Alarm();
        a.hour = h;
        a.minute = m;
        a.days = days;
        return a;
    }

    private static void assertAt(long actual, int y, int mo, int d, int h, int mi) {
        Calendar c = Calendar.getInstance(TZ);
        c.setTimeInMillis(actual);
        assertEquals("שנה", y, c.get(Calendar.YEAR));
        assertEquals("חודש", mo, c.get(Calendar.MONTH) + 1);
        assertEquals("יום", d, c.get(Calendar.DAY_OF_MONTH));
        assertEquals("שעה", h, c.get(Calendar.HOUR_OF_DAY));
        assertEquals("דקה", mi, c.get(Calendar.MINUTE));
    }

    @Test public void dailyAfterTimeGoesToTomorrow() {
        // יום חמישי 10.12.2026
        long n = Schedule.next(alarm(6, 0, Alarm.EVERY_DAY), t(2026, 12, 10, 7, 0), TZ, null);
        assertAt(n, 2026, 12, 11, 6, 0);
    }

    @Test public void dailyBeforeTimeIsToday() {
        long n = Schedule.next(alarm(6, 0, Alarm.EVERY_DAY), t(2026, 12, 10, 5, 0), TZ, null);
        assertAt(n, 2026, 12, 10, 6, 0);
    }

    @Test public void exactlyAtTimeIsNotRepeated() {
        long n = Schedule.next(alarm(6, 0, Alarm.EVERY_DAY), t(2026, 12, 10, 6, 0), TZ, null);
        assertAt(n, 2026, 12, 11, 6, 0);
    }

    @Test public void oneTimeAlarm() {
        long n = Schedule.next(alarm(6, 0, 0), t(2026, 12, 10, 5, 0), TZ, null);
        assertAt(n, 2026, 12, 10, 6, 0);
        n = Schedule.next(alarm(6, 0, 0), t(2026, 12, 10, 7, 0), TZ, null);
        assertAt(n, 2026, 12, 11, 6, 0);
    }

    @Test public void sundayToThursdaySkipsWeekend() {
        long n = Schedule.next(alarm(6, 30, Alarm.SUN_THU), t(2026, 12, 10, 7, 0), TZ, null);
        assertAt(n, 2026, 12, 13, 6, 30);
    }

    @Test public void weekdaysOnlySkipsShabbat() {
        Alarm a = alarm(6, 0, Alarm.EVERY_DAY);
        a.noRest = true;
        // יום שישי אחרי 6:00 -> ראשון (שבת מדולגת)
        assertAt(Schedule.next(a, t(2026, 12, 11, 7, 0), TZ, null), 2026, 12, 13, 6, 0);
        // יום חמישי -> שישי
        assertAt(Schedule.next(a, t(2026, 12, 10, 7, 0), TZ, null), 2026, 12, 11, 6, 0);
    }

    @Test public void weekdaysOnlySkipsYomKippur() {
        Alarm a = alarm(6, 0, Alarm.EVERY_DAY);
        a.noRest = true;
        // יום כיפור תשפ"ז: שני 21.9.2026
        assertAt(Schedule.next(a, t(2026, 9, 20, 7, 0), TZ, null), 2026, 9, 22, 6, 0);
    }

    @Test public void skipNextOccurrence() {
        Alarm a = alarm(6, 0, Alarm.EVERY_DAY);
        a.skip = t(2026, 12, 11, 6, 0);
        assertAt(Schedule.next(a, t(2026, 12, 10, 7, 0), TZ, null), 2026, 12, 12, 6, 0);
    }

    @Test public void dstEndKeepsWallClock() {
        // סוף שעון הקיץ בישראל: 25.10.2026. שעון של 6:00 נשאר 6:00 בשעון הקיר.
        long n = Schedule.next(alarm(6, 0, Alarm.EVERY_DAY), t(2026, 10, 24, 7, 0), TZ, null);
        assertAt(n, 2026, 10, 25, 6, 0);
    }

    @Test public void daysTextBasics() {
        assertEquals("פעם אחת", Schedule.daysText(alarm(6, 0, 0)));
        assertEquals("כל יום", Schedule.daysText(alarm(6, 0, Alarm.EVERY_DAY)));
        Alarm a = alarm(6, 0, Alarm.EVERY_DAY);
        a.noRest = true;
        assertEquals("ימי חול בלבד", Schedule.daysText(a));
    }

    @Test public void atHandlesOutOfRangeMinutes() {
        Calendar d = Calendar.getInstance(TZ);
        d.clear();
        d.set(2026, Calendar.DECEMBER, 10, 0, 0, 0);
        assertAt(Schedule.at(d, -30), 2026, 12, 9, 23, 30);
        assertAt(Schedule.at(d, 1440 + 15), 2026, 12, 11, 0, 15);
        assertTrue(Schedule.at(d, 60) > Schedule.at(d, 59));
    }

    // ---------- כיבוי לכל היום ----------

    @Test public void endOfDayIsNextMidnight() {
        assertAt(Schedule.endOfDay(t(2026, 12, 30, 7, 5), TZ), 2026, 12, 31, 0, 0);
        assertAt(Schedule.endOfDay(t(2026, 12, 30, 0, 0), TZ), 2026, 12, 31, 0, 0);
    }

    @Test public void lastBeforeFindsTodaysInstanceOnly() {
        long now = t(2026, 12, 30, 7, 5);
        long end = Schedule.endOfDay(now, TZ);
        assertAt(Schedule.lastBefore(alarm(8, 30, Alarm.EVERY_DAY), now, end, TZ, null), 2026, 12, 30, 8, 30);
        assertEquals("כבר צלצל היום", 0, Schedule.lastBefore(alarm(7, 0, Alarm.EVERY_DAY), now, end, TZ, null));
        assertEquals("לא ביום הזה (רביעי)", 0, Schedule.lastBefore(alarm(8, 30, Alarm.SUN), now, end, TZ, null));
    }

    @Test public void skipOnTodaysInstanceLeavesTomorrow() {
        long now = t(2026, 12, 30, 7, 5);
        Alarm a = alarm(8, 30, Alarm.EVERY_DAY);
        a.skip = Schedule.lastBefore(a, now, Schedule.endOfDay(now, TZ), TZ, null);
        assertAt(Schedule.next(a, now, TZ, null), 2026, 12, 31, 8, 30);
    }
}
