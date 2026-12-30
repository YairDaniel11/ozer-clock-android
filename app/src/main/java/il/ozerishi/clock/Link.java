package il.ozerishi.clock;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.TimeZone;

/**
 * ממשק החיבור ל"עוזר אישי" (Link): Provider `il.ozerishi.clock.link`, מוגן בהרשאת החתימה
 * `il.ozerishi.permission.LINK`. כל הפעולות דרך ContentResolver.call(uri, method, arg, extras).
 * התשובה: ok, error (בעברית, מוכן להקראה), api, ונתונים - ערך בודד כ-extra, רשימה כ-json.
 * החוזה המלא ב-docs/link.md. api עולה רק כשמשהו נשבר.
 */
public class Link extends ContentProvider {
    static final int API = 1;

    @Override public boolean onCreate() {
        return true;
    }

    @Override public Bundle call(String method, String arg, Bundle extras) {
        Context c = getContext();
        Bundle r = new Bundle();
        r.putInt("api", API);
        if (c == null || method == null) return fail(r, "unsupported");
        if (extras == null) extras = new Bundle();
        try {
            Files.initLog(c);
            switch (method) {
                case "info": return info(c, r);
                case "list": return list(c, r);
                case "next": return next(c, r);
                case "set": return set(c, r, arg, extras);
                case "enable": return enable(c, r, arg, extras, true);
                case "disable": return enable(c, r, arg, extras, false);
                case "delete": return delete(c, r, arg, extras);
                case "skip_next": return skipNext(c, r, arg, extras);
                case "snooze": return snooze(c, r, arg, extras);
                case "dismiss": return dismiss(c, r);
                case "timer_set": return timerSet(c, r, arg, extras);
                case "timer_list": return timerList(c, r);
                case "timer_cancel": return timerCancel(c, r, arg, extras);
                case "backup": return backup(c, r);
                default: return fail(r, "unsupported");
            }
        } catch (Throwable t) {
            Files.log("Link " + method + ": " + t);
            return fail(r, "לא הצלחתי לבצע את הפעולה בשעון.");
        }
    }

    // ---------- עזרים ----------

    private static Bundle fail(Bundle r, String error) {
        r.putBoolean("ok", false);
        r.putString("error", error);
        return r;
    }

    private static Bundle ok(Bundle r) {
        r.putBoolean("ok", true);
        return r;
    }

    /** ערך מספרי מ-extras (int/long/String) או ברירת מחדל. */
    private static int num(Bundle e, String key, int def) {
        Object v = e.get(key);
        if (v instanceof Number) return ((Number) v).intValue();
        if (v instanceof String) {
            try {
                return Integer.parseInt(((String) v).trim());
            } catch (NumberFormatException ignored) {
            }
        }
        return def;
    }

    private static boolean has(Bundle e, String key) {
        return e.containsKey(key) && e.get(key) != null;
    }

    private static boolean flag(Bundle e, String key, boolean def) {
        Object v = e.get(key);
        if (v instanceof Boolean) return (Boolean) v;
        if (v instanceof String) return "true".equalsIgnoreCase((String) v) || "1".equals(v);
        if (v instanceof Number) return ((Number) v).intValue() != 0;
        return def;
    }

    private static Integer parseId(String arg) {
        if (arg == null) return null;
        try {
            return Integer.valueOf(arg.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** שעונים שנבחרו: id (או arg מספרי), hour+minute, או all. */
    private static List<Alarm> select(Context c, String arg, Bundle e) {
        List<Alarm> all = Store.get(c).alarms();
        List<Alarm> out = new ArrayList<>();
        if (flag(e, "all", false) || "all".equals(arg)) return all;
        int id = num(e, "id", -1);
        if (id < 0) {
            Integer p = parseId(arg);
            if (p != null) id = p;
        }
        if (id >= 0) {
            for (Alarm a : all) if (a.id == id) out.add(a);
            return out;
        }
        if (has(e, "hour")) {
            int h = num(e, "hour", -1), m = num(e, "minute", 0);
            for (Alarm a : all) if (a.zman < 0 && a.hour == h && a.minute == m) out.add(a);
        }
        return out;
    }

    private static boolean hasSelector(String arg, Bundle e) {
        return flag(e, "all", false) || "all".equals(arg) || has(e, "id") || parseId(arg) != null || has(e, "hour");
    }

    private static JSONObject alarmJson(Alarm a, long now) throws Exception {
        JSONObject o = new JSONObject();
        o.put("id", a.id);
        o.put("hour", a.hour);
        o.put("minute", a.minute);
        o.put("days", a.days);
        o.put("days_text", Schedule.daysText(a));
        o.put("label", a.label);
        o.put("enabled", a.enabled);
        long at = Clock.event(a);
        o.put("next_at", at);
        if (at > 0) o.put("when", Schedule.when(at, now));
        if (a.zman >= 0) {
            o.put("zman", a.zman);
            o.put("zman_text", Schedule.zmanText(a.zman, a.offset));
            o.put("offset", a.offset);
        }
        if (a.skip > 0) o.put("skip", a.skip);
        if (a.noRest) o.put("no_rest", true);
        return o;
    }

    private static void alarmExtras(Bundle r, Alarm a, long now) {
        r.putInt("id", a.id);
        r.putInt("hour", a.hour);
        r.putInt("minute", a.minute);
        r.putString("label", a.label);
        long at = Clock.event(a);
        r.putLong("next_at", at);
        if (at > 0) {
            r.putString("when", Schedule.when(at, now));
            r.putString("until", Schedule.until(at, now));
        }
    }

    // ---------- פעולות ----------

    private Bundle info(Context c, Bundle r) {
        int active = 0, total = 0;
        for (Alarm a : Store.get(c).alarms()) {
            total++;
            if (a.enabled) active++;
        }
        int timers = Store.get(c).timers().size();
        StringBuilder s = new StringBuilder();
        s.append(active == 0 ? "אין שעונים פעילים" : active == 1 ? "שעון אחד פעיל" : active + " שעונים פעילים");
        if (timers > 0) s.append(timers == 1 ? ", טיימר אחד" : ", " + timers + " טיימרים");
        r.putString("version", Updater.current(c));
        r.putString("summary", s.toString());
        r.putInt("alarms", total);
        r.putInt("alarms_active", active);
        r.putInt("timers", timers);
        r.putBoolean("ringing", RingService.ringing());
        return ok(r);
    }

    private Bundle list(Context c, Bundle r) throws Exception {
        long now = System.currentTimeMillis();
        JSONArray arr = new JSONArray();
        for (Alarm a : Store.get(c).alarms()) arr.put(alarmJson(a, now));
        r.putString("json", arr.toString());
        r.putInt("count", arr.length());
        return ok(r);
    }

    private Bundle next(Context c, Bundle r) {
        long[] n = Clock.next(c);
        r.putBoolean("found", n != null);
        if (n == null) return ok(r);
        Alarm a = Store.get(c).alarm((int) n[1]);
        if (a == null) {
            r.putBoolean("found", false);
            return ok(r);
        }
        alarmExtras(r, a, System.currentTimeMillis());
        return ok(r);
    }

    /**
     * יצירה או עריכה. extras: id (עריכה), hour+minute, days (ביטים: ראשון=1 ... שבת=64; 0 או חסר = פעם אחת),
     * weekdays_only (כל יום בלי שבת וחג), label, zman (אינדקס) + offset (דקות, שלילי = לפני), vibrate,
     * snooze (דקות), repeats (נודניק אוטומטי: כמה פעמים), sound, enabled. שעון זהה שכבר קיים לא משוכפל - מופעל ומוחזר existing=true.
     */
    private Bundle set(Context c, Bundle r, String arg, Bundle e) {
        Alarm a;
        boolean editing = false;
        int id = num(e, "id", -1);
        if (id >= 0) {
            a = Store.get(c).alarm(id);
            if (a == null) return fail(r, "לא נמצא שעון כזה.");
            editing = true;
        } else {
            a = Clock.newAlarm(c, 6, 0);
            a.days = 0;
            a.noRest = false;
        }
        boolean zmanSet = has(e, "zman");
        if (zmanSet) {
            int z = num(e, "zman", -1);
            if (z < -1 || z >= Zmanim.NAMES.length) return fail(r, "זמן היום לא מוכר.");
            a.zman = z;
            a.offset = Json.clamp(num(e, "offset", 0), -720, 720);
        } else if (has(e, "offset") && a.zman >= 0) {
            a.offset = Json.clamp(num(e, "offset", 0), -720, 720);
        }
        if (has(e, "hour") || (!editing && a.zman < 0)) {
            int h = num(e, "hour", -1), m = num(e, "minute", 0);
            if (h < 0 || h > 23 || m < 0 || m > 59) return fail(r, "השעה לא תקינה.");
            a.hour = h;
            a.minute = m;
            if (!zmanSet) a.zman = -1;
        } else if (has(e, "minute")) {
            int m = num(e, "minute", 0);
            if (m < 0 || m > 59) return fail(r, "השעה לא תקינה.");
            a.minute = m;
        }
        if (has(e, "days")) a.days = num(e, "days", 0) & Alarm.EVERY_DAY;
        if (has(e, "weekdays_only")) {
            boolean w = flag(e, "weekdays_only", false);
            a.noRest = w;
            if (w && !has(e, "days")) a.days = Alarm.EVERY_DAY;
        }
        if (has(e, "label")) a.label = String.valueOf(e.get("label"));
        if (has(e, "vibrate")) a.vibrate = flag(e, "vibrate", true);
        if (has(e, "snooze")) a.snooze = Json.clamp(num(e, "snooze", 10), 0, 120);
        if (has(e, "repeats")) a.repeats = Json.clamp(num(e, "repeats", 0), 0, Prefs.REPEATS_MAX);
        if (has(e, "sound")) a.sound = String.valueOf(e.get("sound"));
        if (has(e, "enabled")) a.enabled = flag(e, "enabled", true);
        else if (!editing) a.enabled = true;

        if (!editing) {
            for (Alarm x : Store.get(c).alarms()) {
                if (Backup.same(x, a)) {
                    if (!x.enabled) Clock.setEnabled(c, x.id, true);
                    Alarm now = Store.get(c).alarm(x.id);
                    alarmExtras(r, now != null ? now : x, System.currentTimeMillis());
                    r.putBoolean("existing", true);
                    return ok(r);
                }
            }
        }
        int saved = Clock.save(c, a);
        Alarm s = Store.get(c).alarm(saved);
        if (s == null) return fail(r, "לא הצלחתי לשמור את השעון.");
        long now = System.currentTimeMillis();
        if (s.enabled && s.nextAt == 0) s.nextAt = Schedule.next(s, now, TimeZone.getDefault(), Clock.city(c));
        alarmExtras(r, s, now);
        r.putBoolean("existing", false);
        r.putBoolean("edited", editing);
        return ok(r);
    }

    private Bundle enable(Context c, Bundle r, String arg, Bundle e, boolean on) {
        if (!hasSelector(arg, e)) return fail(r, "לא צוין איזה שעון.");
        List<Alarm> sel = select(c, arg, e);
        if (sel.isEmpty()) return fail(r, "לא נמצא שעון כזה.");
        int n = 0;
        for (Alarm a : sel) if (Clock.setEnabled(c, a.id, on)) n++;
        r.putInt("count", n);
        if (n == 1) {
            Alarm a = Store.get(c).alarm(sel.get(0).id);
            if (a != null) alarmExtras(r, a, System.currentTimeMillis());
        }
        return ok(r);
    }

    private Bundle delete(Context c, Bundle r, String arg, Bundle e) {
        if (!hasSelector(arg, e)) return fail(r, "לא צוין איזה שעון.");
        List<Alarm> sel = select(c, arg, e);
        if (sel.isEmpty()) return fail(r, "לא נמצא שעון כזה.");
        List<Integer> ids = new ArrayList<>();
        for (Alarm a : sel) ids.add(a.id);
        r.putInt("count", Clock.delete(c, ids));
        return ok(r);
    }

    /** דילוג על הצלצול הבא: של שעון נתון, ובלי בחירה - של השעון הקרוב. */
    private Bundle skipNext(Context c, Bundle r, String arg, Bundle e) {
        int id;
        if (hasSelector(arg, e)) {
            List<Alarm> sel = select(c, arg, e);
            if (sel.isEmpty()) return fail(r, "לא נמצא שעון כזה.");
            id = sel.get(0).id;
        } else {
            long[] n = Clock.next(c);
            if (n == null) return fail(r, "אין שעון פעיל לדלג עליו.");
            id = (int) n[1];
        }
        long skipped = Clock.skipNext(c, id);
        if (skipped == 0) return fail(r, "אין צלצול קרוב לדלג עליו.");
        long now = System.currentTimeMillis();
        r.putInt("id", id);
        r.putLong("skipped_at", skipped);
        r.putString("skipped_when", Schedule.when(skipped, now));
        Alarm a = Store.get(c).alarm(id);
        if (a != null) {
            r.putString("label", a.label);
            long at = Clock.event(a);
            r.putLong("next_at", at);
            if (at > 0) r.putString("when", Schedule.when(at, now));
        }
        return ok(r);
    }

    private Bundle snooze(Context c, Bundle r, String arg, Bundle e) {
        int min = num(e, "minutes", 0);
        if (min <= 0) {
            Integer p = parseId(arg);
            if (p != null) min = p;
        }
        if (min < 0 || min > 120) return fail(r, "משך הנודניק לא תקין.");
        if (!RingService.snoozeCurrent(c, min)) return fail(r, "אין שעון מצלצל עכשיו.");
        r.putInt("minutes", min);
        return ok(r);
    }

    private Bundle dismiss(Context c, Bundle r) {
        if (!RingService.dismissCurrent(c)) return fail(r, "אין שעון מצלצל עכשיו.");
        return ok(r);
    }

    private Bundle timerSet(Context c, Bundle r, String arg, Bundle e) {
        int sec = num(e, "seconds", 0);
        if (sec <= 0) {
            Integer p = parseId(arg);
            if (p != null) sec = p;
        }
        if (sec <= 0 || sec > 99 * 3600) return fail(r, "משך הטיימר לא תקין.");
        String label = has(e, "label") ? String.valueOf(e.get("label")) : "";
        int id = Clock.startTimer(c, sec, label);
        r.putInt("id", id);
        r.putInt("seconds", sec);
        r.putLong("end_at", System.currentTimeMillis() + sec * 1000L);
        r.putString("text", Schedule.duration((sec + 59) / 60));
        return ok(r);
    }

    private Bundle timerList(Context c, Bundle r) throws Exception {
        long now = System.currentTimeMillis();
        JSONArray arr = new JSONArray();
        for (Timer t : Store.get(c).timers()) {
            JSONObject o = new JSONObject();
            o.put("id", t.id);
            o.put("label", t.label);
            o.put("length", t.length / 1000);
            o.put("left", (t.left(now) + 999) / 1000);
            o.put("state", t.state == Timer.RUNNING ? "running" : t.state == Timer.PAUSED ? "paused" : "fired");
            if (t.state == Timer.RUNNING) o.put("end_at", t.endAt);
            arr.put(o);
        }
        r.putString("json", arr.toString());
        r.putInt("count", arr.length());
        return ok(r);
    }

    private Bundle timerCancel(Context c, Bundle r, String arg, Bundle e) {
        List<Timer> all = Store.get(c).timers();
        if (all.isEmpty()) return fail(r, "אין טיימר פעיל.");
        List<Timer> sel = new ArrayList<>();
        int id = num(e, "id", -1);
        if (id < 0) {
            Integer p = parseId(arg);
            if (p != null) id = p;
        }
        if (flag(e, "all", false) || "all".equals(arg)) {
            sel.addAll(all);
        } else if (id >= 0) {
            for (Timer t : all) if (t.id == id) sel.add(t);
        } else if (all.size() == 1) {
            sel.add(all.get(0));
        } else {
            // כמה טיימרים ולא צוין איזה: הקרוב להסתיים
            long now = System.currentTimeMillis();
            Timer best = null;
            for (Timer t : all) if (best == null || t.left(now) < best.left(now)) best = t;
            sel.add(best);
        }
        if (sel.isEmpty()) return fail(r, "לא נמצא טיימר כזה.");
        int n = 0;
        for (Timer t : sel) if (Clock.cancelTimer(c, t.id)) n++;
        r.putInt("count", n);
        return ok(r);
    }

    private Bundle backup(Context c, Bundle r) throws Exception {
        File f = Backup.save(c);
        r.putString("path", f.getAbsolutePath());
        r.putInt("alarms", Store.get(c).alarms().size());
        return ok(r);
    }

    // ---------- אין גישה אחרת: רק call ----------

    @Override public Cursor query(Uri uri, String[] p, String s, String[] a, String o) { return null; }
    @Override public String getType(Uri uri) { return null; }
    @Override public Uri insert(Uri uri, ContentValues v) { return null; }
    @Override public int delete(Uri uri, String s, String[] a) { return 0; }
    @Override public int update(Uri uri, ContentValues v, String s, String[] a) { return 0; }
}
