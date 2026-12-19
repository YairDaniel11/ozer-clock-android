package il.ozerishi.clock;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import java.util.List;

/**
 * כל ההתראות: צלצול (מסך מלא), נודניק, שעון שפוספס, "השעון יצלצל בעוד שעה" וטיימרים פעילים.
 * ערוצים (אנדרואיד 8+) נוצרים פעם אחת. באנדרואיד 13+ בלי הרשאת התראות - ההתראות פשוט לא מוצגות,
 * אבל הצלצול עצמו (שירות קדמי + מסך) ממשיך לעבוד.
 */
final class Notifier {
    private Notifier() { }

    static final String CH_RING = "ring", CH_TIMERS = "timers", CH_UPCOMING = "upcoming", CH_MISSED = "missed",
            CH_SNOOZE = "snooze";
    static final int ID_RING = 1000, ID_UPCOMING = 1001, ID_TIMERS = 1002;
    private static final int ID_SNOOZE = 2000, ID_MISSED = 3000;

    private static boolean channels;

    static NotificationManager nm(Context c) {
        return (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
    }

    static void channels(Context c) {
        if (channels || Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm = nm(c);
        NotificationChannel ring = new NotificationChannel(CH_RING, "שעון מצלצל", NotificationManager.IMPORTANCE_HIGH);
        ring.setSound(null, null); // הצליל מושמע בשירות, לפי הגדרות השעון
        ring.enableVibration(false);
        ring.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        ring.setBypassDnd(true);
        nm.createNotificationChannel(ring);
        NotificationChannel timers = new NotificationChannel(CH_TIMERS, "טיימרים פעילים", NotificationManager.IMPORTANCE_LOW);
        timers.setShowBadge(false);
        nm.createNotificationChannel(timers);
        NotificationChannel up = new NotificationChannel(CH_UPCOMING, "לפני השעון", NotificationManager.IMPORTANCE_LOW);
        nm.createNotificationChannel(up);
        NotificationChannel snooze = new NotificationChannel(CH_SNOOZE, "נודניק", NotificationManager.IMPORTANCE_LOW);
        nm.createNotificationChannel(snooze);
        NotificationChannel missed = new NotificationChannel(CH_MISSED, "שעון שלא צלצל", NotificationManager.IMPORTANCE_DEFAULT);
        nm.createNotificationChannel(missed);
        channels = true;
    }

    @SuppressWarnings("deprecation")
    static Notification.Builder builder(Context c, String channel) {
        channels(c);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(c, channel) : new Notification.Builder(c);
        b.setSmallIcon(R.drawable.ic_notify);
        if (Build.VERSION.SDK_INT >= 21) b.setVisibility(Notification.VISIBILITY_PUBLIC);
        if (Build.VERSION.SDK_INT >= 24) b.setShowWhen(false);
        return b;
    }

    static PendingIntent action(Context c, String action, int id, int code) {
        Intent i = new Intent(c, AlarmReceiver.class).setAction(action).putExtra("id", id);
        return PendingIntent.getBroadcast(c, code, i, Scheduler.piFlags());
    }

    static PendingIntent openMain(Context c, int tab) {
        Intent i = new Intent(c, MainActivity.class).putExtra(MainActivity.EXTRA_TAB, tab)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(c, 10 + tab, i, Scheduler.piFlags());
    }

    private static void post(Context c, int id, Notification n) {
        try {
            nm(c).notify(id, n);
        } catch (Throwable t) {
            Files.log("התראה: " + t);
        }
    }

    // ---------- צלצול ----------

    @SuppressWarnings("deprecation")
    static Notification ringing(Context c, String title, String text, boolean timer) {
        Intent full = new Intent(c, RingActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_USER_ACTION);
        PendingIntent fullPi = PendingIntent.getActivity(c, 20, full, Scheduler.piFlags());
        Notification.Builder b = builder(c, CH_RING)
                .setContentTitle(title)
                .setContentText(text)
                .setOngoing(true)
                .setAutoCancel(false)
                .setPriority(Notification.PRIORITY_MAX)
                .setContentIntent(fullPi)
                .setFullScreenIntent(fullPi, true);
        if (Build.VERSION.SDK_INT >= 21) b.setCategory(timer ? Notification.CATEGORY_ALARM : Notification.CATEGORY_ALARM);
        b.addAction(0, timer ? "עוד דקה" : "נודניק", action(c, AlarmReceiver.ACTION_RING_SNOOZE, 0, 21));
        b.addAction(0, timer ? "עצירה" : "כיבוי", action(c, AlarmReceiver.ACTION_RING_DISMISS, 0, 22));
        return b.build();
    }

    // ---------- שעון שפוספס ----------

    /**
     * התראה אחת לכל השעונים שפוספסו (ולא אייקון לכל שעון בשורת ההתראות). השורות נשמרות עד שהמשתמש
     * סוגר את ההתראה או לוחץ עליה, וכל שעון שפוספס נוסף כשורה.
     */
    static void missed(Context c, Alarm a, String why) {
        String line = Schedule.hm(a.hour, a.minute) + (a.label.length() > 0 ? " (" + a.label + ")" : "") + " - " + why;
        android.content.SharedPreferences sp = c.getSharedPreferences("missed", Context.MODE_PRIVATE);
        java.util.List<String> lines = new java.util.ArrayList<>();
        String old = sp.getString("lines", "");
        if (old.length() > 0) lines.addAll(java.util.Arrays.asList(old.split("\n")));
        lines.add(line);
        while (lines.size() > MISSED_MAX) lines.remove(0);
        sp.edit().putString("lines", join(lines)).apply();
        // ההתראות הישנות (אחת לכל שעון) מגרסאות קודמות
        try { nm(c).cancel(ID_MISSED + a.id); } catch (Throwable ignored) { }

        int n = lines.size();
        String title = n == 1 ? "השעון של " + Schedule.hm(a.hour, a.minute) + " פוספס" : n + " שעונים פוספסו";
        Intent open = new Intent(c, MainActivity.class).putExtra(MainActivity.EXTRA_TAB, 0)
                .putExtra(MainActivity.EXTRA_MISSED_SEEN, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        Notification.Builder b = builder(c, CH_MISSED)
                .setContentTitle(title)
                .setContentText(n == 1 ? why : line)
                .setNumber(n)
                .setAutoCancel(true)
                .setContentIntent(PendingIntent.getActivity(c, 40, open, Scheduler.piFlags()))
                .setDeleteIntent(action(c, AlarmReceiver.ACTION_MISSED_SEEN, 0, 41));
        if (Build.VERSION.SDK_INT >= 16) {
            if (n == 1) {
                b.setStyle(new Notification.BigTextStyle().bigText(why));
            } else {
                Notification.InboxStyle in = new Notification.InboxStyle();
                for (int i = n - 1; i >= 0; i--) in.addLine(lines.get(i));
                b.setStyle(in);
            }
        }
        post(c, ID_MISSED, b.build());
    }

    /** המשתמש ראה את השעונים שפוספסו (סגר את ההתראה או לחץ עליה): מתחילים רשימה חדשה. */
    static void missedSeen(Context c) {
        c.getSharedPreferences("missed", Context.MODE_PRIVATE).edit().remove("lines").apply();
        try { nm(c).cancel(ID_MISSED); } catch (Throwable ignored) { }
    }

    private static final int MISSED_MAX = 10;

    private static String join(java.util.List<String> l) {
        StringBuilder sb = new StringBuilder();
        for (String x : l) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(x.replace('\n', ' '));
        }
        return sb.toString();
    }

    // ---------- לפני השעון ----------

    private static long upcomingShown;

    static void upcoming(Context c, int id, long at) {
        if (upcomingShown == at) return; // לא להציג שוב אחרי שהמשתמש סגר
        upcomingShown = at;
        Alarm a = Store.get(c).alarm(id);
        if (a == null) return;
        long now = System.currentTimeMillis();
        String title = "השעון יצלצל " + Schedule.when(at, now);
        String text = (a.label.length() > 0 ? a.label + " · " : "") + Schedule.until(at, now);
        Notification.Builder b = builder(c, CH_UPCOMING)
                .setContentTitle(title)
                .setContentText(text)
                .setAutoCancel(true)
                .setContentIntent(openMain(c, 0));
        b.addAction(0, a.once() ? "בטל את השעון" : "דלג הפעם", action(c, AlarmReceiver.ACTION_SKIP, id, 30));
        post(c, ID_UPCOMING, b.build());
    }

    static void cancelUpcoming(Context c) {
        upcomingShown = 0;
        try {
            nm(c).cancel(ID_UPCOMING);
        } catch (Throwable ignored) {
        }
    }

    // ---------- נודניק וטיימרים פעילים (מתעדכן בכל שינוי, מ-Scheduler) ----------

    @SuppressWarnings("deprecation")
    static void timers(Context c) {
        NotificationManager nm = nm(c);
        long now = System.currentTimeMillis();
        // נודניק: התראה לכל שעון בנודניק, עם כפתור כיבוי
        for (Alarm a : Store.get(c).alarms()) {
            int nid = ID_SNOOZE + a.id;
            if (a.snoozeUntil > now && !RingService.isRinging(a.id)) {
                Notification.Builder b = builder(c, CH_SNOOZE)
                        .setContentTitle("נודניק עד " + Schedule.hm(a.snoozeUntil))
                        .setContentText(a.label.length() > 0 ? a.label : "שעון של " + Schedule.hm(a.hour, a.minute))
                        .setOngoing(true)
                        .setContentIntent(openMain(c, 0));
                b.addAction(0, "כיבוי", action(c, AlarmReceiver.ACTION_DISMISS, a.id, 1000 + a.id));
                post(c, nid, b.build());
            } else {
                try { nm.cancel(nid); } catch (Throwable ignored) { }
            }
        }
        // טיימרים פעילים: התראה אחת עם הקרוב
        List<Timer> list = Store.get(c).timers();
        Timer first = null;
        int running = 0;
        for (Timer t : list) {
            if (t.state != Timer.RUNNING) continue;
            running++;
            if (first == null || t.endAt < first.endAt) first = t;
        }
        if (first == null) {
            try { nm.cancel(ID_TIMERS); } catch (Throwable ignored) { }
            return;
        }
        String title = (first.label.length() > 0 ? first.label : "טיימר") + " · מסתיים ב-" + Schedule.hm(first.endAt);
        Notification.Builder b = builder(c, CH_TIMERS)
                .setContentTitle(title)
                .setContentText(running > 1 ? running + " טיימרים פעילים" : "טיימר פעיל")
                .setOngoing(true)
                .setContentIntent(openMain(c, 1));
        b.setSmallIcon(R.drawable.ic_timer);
        if (Build.VERSION.SDK_INT >= 24) {
            b.setShowWhen(true);
            b.setWhen(first.endAt);
            b.setUsesChronometer(true);
            b.setChronometerCountDown(true);
        }
        b.addAction(0, "ביטול", action(c, AlarmReceiver.ACTION_TIMER_CANCEL, first.id, 2000 + first.id));
        post(c, ID_TIMERS, b.build());
    }
}
