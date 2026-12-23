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

    @Test public void snoozeNames() {
        assertEquals("בלי נודניק", Prefs.snoozeName(0));
        assertEquals("דקה", Prefs.snoozeName(1));
        assertEquals("7 דקות", Prefs.snoozeName(7));
        assertEquals("שעה", Prefs.snoozeName(60));
        for (int i = 0; i < Prefs.SNOOZES.length; i++) assertEquals(Prefs.SNOOZE_NAMES[i], Prefs.snoozeName(Prefs.SNOOZES[i]));
    }
}
