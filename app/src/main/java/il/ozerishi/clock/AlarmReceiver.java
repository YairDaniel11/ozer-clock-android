package il.ozerishi.clock;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.widget.Toast;

/**
 * ההתראה המתוזמנת (FIRE), התראה לפני השעון, כפתורים בהתראות, ואירועי מערכת שמחייבים תזמון מחדש:
 * הפעלת הטלפון, שינוי שעה/אזור זמן, עדכון האפליקציה ושינוי הרשאת השעון המדויק.
 */
public final class AlarmReceiver extends BroadcastReceiver {
    static final String ACTION_DISMISS = "il.ozerishi.clock.DISMISS";
    static final String ACTION_SKIP = "il.ozerishi.clock.SKIP";
    static final String ACTION_TIMER_CANCEL = "il.ozerishi.clock.TIMER_CANCEL";
    static final String ACTION_RING_SNOOZE = "il.ozerishi.clock.RING_SNOOZE";
    static final String ACTION_RING_DISMISS = "il.ozerishi.clock.RING_DISMISS";
    /** כיבוי השעון שמצלצל וגם של כל השעונים שעוד נשארו היום. */
    static final String ACTION_RING_DAY = "il.ozerishi.clock.RING_DAY";
    static final String ACTION_MISSED_SEEN = "il.ozerishi.clock.MISSED_SEEN";

    @Override public void onReceive(Context c, Intent intent) {
        Files.initLog(c);
        String a = intent.getAction();
        if (a == null) return;
        int id = intent.getIntExtra("id", 0);
        try {
            if (Scheduler.ACTION_FIRE.equals(a)) {
                Wake.acquire(c, 60 * 1000L);
                Clock.fire(c, "התראה");
            } else if (Scheduler.ACTION_UPCOMING.equals(a)) {
                long[] n = Clock.next(c);
                if (n != null) Notifier.upcoming(c, (int) n[1], n[0]);
                Scheduler.update(c);
            } else if (ACTION_DISMISS.equals(a)) {
                Clock.dismiss(c, id);
            } else if (ACTION_SKIP.equals(a)) {
                long t = Clock.skipNext(c, id);
                Notifier.cancelUpcoming(c);
                if (t > 0) Toast.makeText(c, "השעון של " + Schedule.hm(t) + " לא יצלצל הפעם", Toast.LENGTH_LONG).show();
            } else if (ACTION_TIMER_CANCEL.equals(a)) {
                Clock.cancelTimer(c, id);
            } else if (ACTION_RING_SNOOZE.equals(a)) {
                RingService.snoozeCurrent(c);
            } else if (ACTION_RING_DISMISS.equals(a)) {
                RingService.dismissCurrent(c);
            } else if (ACTION_RING_DAY.equals(a)) {
                RingService.dismissDay(c);
            } else if (ACTION_MISSED_SEEN.equals(a)) {
                Notifier.missedSeen(c);
            } else {
                // BOOT_COMPLETED, TIME_SET, TIMEZONE_CHANGED, MY_PACKAGE_REPLACED, LOCALE_CHANGED,
                // SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED: מה שהגיע זמנו (או פוספס) ותזמון מחדש
                Files.log("אירוע מערכת: " + a);
                Clock.fire(c, a.substring(a.lastIndexOf('.') + 1));
            }
        } catch (Throwable t) {
            Files.log("AlarmReceiver " + a + ": " + t);
        }
    }
}
