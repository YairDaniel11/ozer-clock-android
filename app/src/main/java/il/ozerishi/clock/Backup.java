package il.ozerishi.clock;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * גיבוי ושחזור: כל השעונים וההגדרות ל-Ozer/clock-backup.json (בדפוס של Backup בעוזר: כל הגדרה עם הסוג שלה).
 * גיבוי אוטומטי כמה שניות אחרי כל שינוי, ובהתקנה חדשה עם רשימה ריקה - הצעה לשחזר.
 * בשחזור השעונים מקבלים מזהים חדשים, והתזמון מחושב מחדש.
 * הכותרת, הגיבוי הקודם (clock-backup.prev.json) ודחיית גרסה חדשה - לפי BackupFormat, כמו בשאר האפליקציות.
 * כשהגיבוי בתיקייה הפרטית (אנדרואיד 10+) נשמר גם עותק ב-Documents/Ozer (SharedBackup), ששורד הסרה.
 */
final class Backup {
    private Backup() { }

    static final String APP = "il.ozerishi.clock";
    static final int FORMAT = 1;
    static final String FILE = "clock-backup.json";

    /** מפתחות ב-Prefs שאינם הגדרות (מצב של המכשיר הזה) - לא נכנסים לגיבוי. */
    static final String[] EXCLUDED = {"asked_perm", "offered_restore", "update_check", "update_later_tag",
            "update_later_at", "last_timer", "root_disabled"};

    private static final Handler main = new Handler(Looper.getMainLooper());
    private static Context appCtx;
    private static final Runnable write = new Runnable() {
        @Override public void run() {
            final Context c = appCtx;
            new Thread(new Runnable() {
                @Override public void run() {
                    try {
                        if (Store.get(c).alarms().isEmpty()) return; // לא דורסים גיבוי קודם ברשימה ריקה
                        save(c);
                    } catch (Throwable t) {
                        Files.log("גיבוי אוטומטי נכשל: " + t);
                    }
                }
            }, "backup").start();
        }
    };

    static boolean excluded(String key) {
        for (String e : EXCLUDED) if (e.equals(key)) return true;
        return false;
    }

    static File file(Context c) {
        return new File(Files.dataDir(c), FILE);
    }

    static File prevFile(Context c) {
        return new File(Files.dataDir(c), BackupFormat.prevName(FILE));
    }

    /** כמה שעונים בקובץ גיבוי, או -1 אם אין/לא קריא. */
    static int count(File f) {
        try {
            if (!f.isFile()) return -1;
            JSONArray a = parse(Files.readUtf8(f)).optJSONArray("alarms");
            return a == null ? 0 : a.length();
        } catch (Throwable t) {
            return -1;
        }
    }

    /** גיבוי אוטומטי 5 שניות אחרי השינוי האחרון. */
    static void auto(Context c) {
        if (!Prefs.autoBackup(c)) return;
        appCtx = c.getApplicationContext();
        main.removeCallbacks(write);
        main.postDelayed(write, 5000);
    }

    /** כותב את הגיבוי ומחזיר את הקובץ. */
    static synchronized File save(Context c) throws Exception {
        JSONObject o = new JSONObject();
        o.put("app", APP);
        o.put("format", FORMAT);
        o.put("version", Updater.current(c));
        long now = System.currentTimeMillis();
        o.put("date", BackupFormat.dateText(now));
        o.put("time", now);
        o.put("alarms", Json.alarms(Store.get(c).alarms(), false));
        JSONObject settings = new JSONObject();
        for (Map.Entry<String, ?> e : Prefs.store(c).getAll().entrySet()) {
            if (e.getKey() == null || excluded(e.getKey())) continue;
            Object v = e.getValue();
            String type = v instanceof Boolean ? "boolean" : v instanceof Integer ? "int" : v instanceof Long ? "long"
                    : v instanceof Float ? "float" : v instanceof String ? "string" : null;
            if (type == null) continue;
            JSONObject x = new JSONObject();
            x.put("type", type);
            x.put("value", v);
            settings.put(e.getKey(), x);
        }
        o.put("settings", settings);
        String text = o.toString(2);
        File f = file(c);
        File prev = prevFile(c);
        if (BackupFormat.rotate(count(f), count(prev))) {
            prev.delete();
            f.renameTo(prev);
        }
        Files.writeAtomic(f, text);
        SharedBackup.saveCopy(c, FILE, text);
        return f;
    }

    /** כמה שעונים בגיבוי ומתי נעשה, או null אם אין גיבוי תקין. */
    static String[] info(Context c) {
        try {
            JSONObject o = read(c);
            if (o == null) return null;
            JSONArray a = o.optJSONArray("alarms");
            return new String[]{String.valueOf(a == null ? 0 : a.length()), o.optString("date", "")};
        } catch (Throwable t) {
            return null;
        }
    }

    /** טקסט קובץ גיבוי -> JSON, אחרי בדיקת הכותרת. IllegalArgumentException עם הודעה בעברית. */
    static JSONObject parse(String text) throws Exception {
        JSONObject o;
        try {
            o = new JSONObject(text);
        } catch (org.json.JSONException e) {
            throw new IllegalArgumentException("זה לא קובץ גיבוי תקין.");
        }
        BackupFormat.check(o.opt("app"), o.opt("format"), APP, FORMAT, "השעון", false);
        return o;
    }

    private static JSONObject read(Context c) throws Exception {
        File f = file(c);
        if (!f.isFile()) return null;
        return parse(Files.readUtf8(f));
    }

    /**
     * שחזור. replace = מחיקת השעונים הקיימים; אחרת מיזוג (שעון זהה - אותה שעה, ימים ותווית - לא נוסף פעמיים).
     * withSettings = גם ההגדרות. מחזיר כמה שעונים נוספו, או -1 אם אין גיבוי.
     */
    static int restore(Context c, boolean replace, boolean withSettings) throws Exception {
        return restore(c, read(c), replace, withSettings);
    }

    /** שחזור מקובץ כלשהו (הגיבוי הקודם, או קובץ שנבחר בבוחר הקבצים). */
    static int restoreText(Context c, String text, boolean replace, boolean withSettings) throws Exception {
        return restore(c, parse(text), replace, withSettings);
    }

    private static int restore(Context c, JSONObject o, boolean replace, boolean withSettings) throws Exception {
        if (o == null) return -1;
        if (withSettings) {
            JSONObject s = o.optJSONObject("settings");
            if (s != null) {
                SharedPreferences.Editor ed = Prefs.store(c).edit();
                Iterator<String> it = s.keys();
                while (it.hasNext()) {
                    String k = it.next();
                    if (excluded(k)) continue;
                    JSONObject x = s.optJSONObject(k);
                    if (x == null) continue;
                    String type = x.optString("type");
                    if ("boolean".equals(type)) ed.putBoolean(k, x.optBoolean("value"));
                    else if ("int".equals(type)) ed.putInt(k, x.optInt("value"));
                    else if ("long".equals(type)) ed.putLong(k, x.optLong("value"));
                    else if ("float".equals(type)) ed.putFloat(k, (float) x.optDouble("value"));
                    else if ("string".equals(type)) ed.putString(k, x.optString("value"));
                }
                ed.apply();
            }
        }
        JSONArray arr = o.optJSONArray("alarms");
        int added = 0;
        Store st = Store.get(c);
        if (replace) {
            List<Alarm> old = st.alarms();
            java.util.List<Integer> ids = new java.util.ArrayList<>();
            for (Alarm a : old) ids.add(a.id);
            st.deleteAlarms(ids);
            RingService.forget(c, ids);
        }
        if (arr != null) {
            List<Alarm> existing = st.alarms();
            for (int i = 0; i < arr.length(); i++) {
                Alarm a = Json.alarm(arr.getJSONObject(i));
                a.id = 0;
                a.resetSchedule();
                a.lastFired = 0;
                boolean dup = false;
                for (Alarm e : existing) if (same(e, a)) dup = true;
                if (dup) continue;
                st.putAlarm(a);
                existing.add(a);
                added++;
            }
        }
        Files.log("שחזור מגיבוי: " + added + " שעונים" + (replace ? " (החלפה)" : " (מיזוג)") + (withSettings ? " + הגדרות" : ""));
        Clock.changed(c);
        return added;
    }

    static boolean same(Alarm x, Alarm y) {
        return x.hour == y.hour && x.minute == y.minute && x.days == y.days && x.noRest == y.noRest
                && x.label.equals(y.label) && x.zman == y.zman && x.offset == y.offset;
    }

    /** התקנה חדשה (או נתונים שנמחקו) ויש גיבוי עם שעונים - הצעה חד-פעמית לשחזר. */
    static void offerRestore(final Activity a, final Ui ui) {
        if (Prefs.offeredRestore(a) || !Store.get(a).alarms().isEmpty()) return;
        final String[] info = info(a);
        if (info == null || "0".equals(info[0])) return;
        Prefs.setOfferedRestore(a);
        ui.confirm("נמצא גיבוי", "בתיקייה Ozer יש גיבוי של " + info[0] + " שעונים (" + info[1] + "). לשחזר אותם ואת ההגדרות?",
                "שחזור", "לא עכשיו", new Runnable() {
                    @Override public void run() {
                        try {
                            int n = restore(a, false, true);
                            android.widget.Toast.makeText(a, "שוחזרו " + n + " שעונים", android.widget.Toast.LENGTH_LONG).show();
                            a.recreate();
                        } catch (Throwable t) {
                            ui.message("השחזור נכשל", String.valueOf(t.getMessage()));
                        }
                    }
                }, null);
    }
}
