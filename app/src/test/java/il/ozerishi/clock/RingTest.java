package il.ozerishi.clock;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class RingTest {
    @Test public void okKeyStartsOnSnoozeOnlyWhenChosen() {
        assertFalse(Ring.startOnSnooze(Ring.KEY_DISMISS, false, 10));
        assertTrue(Ring.startOnSnooze(Ring.KEY_SNOOZE, false, 7));
        assertFalse("שעון בלי נודניק", Ring.startOnSnooze(Ring.KEY_SNOOZE, false, 0));
        assertFalse("טיימר", Ring.startOnSnooze(Ring.KEY_SNOOZE, true, 0));
        assertFalse("ערך לא מוכר מגיבוי", Ring.startOnSnooze(9, false, 10));
    }

    @Test public void autoSnoozeNeedsSnoozeAndSilence() {
        assertTrue(Ring.autoSnooze(2, 10, 5));
        assertFalse("לא נשארו חזרות", Ring.autoSnooze(0, 10, 5));
        assertFalse("בלי נודניק אין מרווח", Ring.autoSnooze(2, 0, 5));
        assertFalse("בלי השתקה הצלצול לא נגמר", Ring.autoSnooze(2, 10, 0));
    }

    @Test public void repeatsNames() {
        assertEquals("בלי", Prefs.timesName(0));
        assertEquals("פעם אחת", Prefs.timesName(1));
        assertEquals("פעמיים", Prefs.timesName(2));
        assertEquals("3 פעמים", Prefs.timesName(3));
        assertEquals("3 פעמים, כל 10 דקות", Prefs.repeatsName(3, 10, 5));
        assertEquals("בלי", Prefs.repeatsName(0, 10, 5));
        assertTrue(Prefs.repeatsName(3, 0, 5).contains("צריך נודניק"));
        assertTrue(Prefs.repeatsName(3, 10, 0).contains("צריך השתקה"));
        assertEquals(Prefs.REPEATS_MAX, Prefs.REPEATS[Prefs.REPEATS.length - 1]);
    }

    @Test public void snoozeNames() {
        assertEquals("בלי נודניק", Prefs.snoozeName(0));
        assertEquals("דקה", Prefs.snoozeName(1));
        assertEquals("7 דקות", Prefs.snoozeName(7));
        assertEquals("שעה", Prefs.snoozeName(60));
        for (int i = 0; i < Prefs.SNOOZES.length; i++) assertEquals(Prefs.SNOOZE_NAMES[i], Prefs.snoozeName(Prefs.SNOOZES[i]));
    }
}
