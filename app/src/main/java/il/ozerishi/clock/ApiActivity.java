package il.ozerishi.clock;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

import java.util.ArrayList;

/**
 * הכוונים הסטנדרטיים של אנדרואיד לשעון (AlarmClock): קביעת שעון/טיימר, הצגה, דחייה וביטול.
 * כך אפליקציות אחרות (וקוליות) יכולות לקבוע שעון גם בלי עוזר אישי. ללא ממשק - מבצע וסוגר.
 * הקבועים כמחרוזות כדי לא להיתלות ב-API גבוה מ-19.
 */
public class ApiActivity extends Activity {
    private static final String P = "android.intent.extra.alarm.";

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Files.initLog(this);
        try {
            handle(getIntent());
        } catch (Throwable t) {
            Files.log("ApiActivity: " + t);
        }
        finish();
    }

    private void handle(Intent i) {
        if (i == null || i.getAction() == null) return;
        String a = i.getAction();
        boolean skipUi = i.getBooleanExtra(P + "SKIP_UI", false);
        if ("android.intent.action.SET_ALARM".equals(a)) {
            if (!i.hasExtra(P + "HOUR")) {
                open(0);
                return;
            }
            int h = Json.clamp(i.getIntExtra(P + "HOUR", 6), 0, 23);
            int m = Json.clamp(i.getIntExtra(P + "MINUTES", 0), 0, 59);
            Alarm al = Clock.newAlarm(this, h, m);
            al.days = 0;
            ArrayList<Integer> days = i.getIntegerArrayListExtra(P + "DAYS");
            if (days != null) {
                for (Integer d : days) {
                    if (d != null && d >= 1 && d <= 7) al.days |= 1 << (d - 1);
                }
            }
            String msg = i.getStringExtra(P + "MESSAGE");
            if (msg != null) al.label = msg;
            if (i.hasExtra(P + "VIBRATE")) al.vibrate = i.getBooleanExtra(P + "VIBRATE", true);
            String ring = i.getStringExtra(P + "RINGTONE");
            if (ring != null && ring.length() > 0) al.sound = "silent".equals(ring) ? "-" : ring;
            int id = Clock.save(this, al);
            Alarm saved = Store.get(this).alarm(id);
            if (saved != null && saved.nextAt > 0) {
                Toast.makeText(this, "שעון נקבע: " + Schedule.when(saved.nextAt, System.currentTimeMillis()), Toast.LENGTH_LONG).show();
            }
            if (!skipUi) open(0);
        } else if ("android.intent.action.SET_TIMER".equals(a)) {
            int len = i.getIntExtra(P + "LENGTH", 0);
            if (len <= 0) {
                open(1);
                return;
            }
            Clock.startTimer(this, Math.min(len, 99 * 3600), i.getStringExtra(P + "MESSAGE"));
            if (!skipUi) open(1);
        } else if ("android.intent.action.SHOW_ALARMS".equals(a)) {
            open(0);
        } else if ("android.intent.action.SHOW_TIMERS".equals(a)) {
            open(1);
        } else if ("android.intent.action.SNOOZE_ALARM".equals(a)) {
            int min = i.getIntExtra(P + "ALARM_SNOOZE_DURATION", 10);
            if (!RingService.snoozeCurrent(this, Json.clamp(min, 1, 60))) {
                Toast.makeText(this, "אין שעון מצלצל כרגע", Toast.LENGTH_SHORT).show();
            }
        } else if ("android.intent.action.DISMISS_ALARM".equals(a)) {
            if (!RingService.dismissCurrent(this)) {
                // ביטול של השעון הבא (כמו "בטל את השעון")
                long[] nx = Clock.next(this);
                if (nx != null) {
                    Clock.setEnabled(this, (int) nx[1], false);
                    Toast.makeText(this, "השעון הבא כובה", Toast.LENGTH_SHORT).show();
                }
            }
        }
    }

    private void open(int tab) {
        Intent m = new Intent(this, MainActivity.class).putExtra(MainActivity.EXTRA_TAB, tab);
        m.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(m);
    }
}
