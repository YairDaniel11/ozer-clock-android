package il.ozerishi.clock;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** המרה בין שעונים/טיימרים ל-JSON - לקובץ הנתונים, לגיבוי ולממשק החיבור (Link). */
final class Json {
    private Json() { }

    static JSONObject alarm(Alarm a, boolean withState) throws JSONException {
        JSONObject o = new JSONObject();
        o.put("id", a.id);
        o.put("hour", a.hour);
        o.put("minute", a.minute);
        o.put("days", a.days);
        o.put("no_rest", a.noRest);
        o.put("chol_hamoed", a.cholHamoed);
        o.put("label", a.label);
        o.put("sound", a.sound);
        o.put("sound_title", a.soundTitle);
        o.put("vibrate", a.vibrate);
        o.put("snooze", a.snooze);
        o.put("silence", a.silence);
        o.put("repeats", a.repeats);
        o.put("ring_mode", a.ringMode);
        o.put("enabled", a.enabled);
        o.put("zman", a.zman);
        o.put("offset", a.offset);
        o.put("created", a.created);
        if (withState) {
            o.put("skip", a.skip);
            o.put("snooze_until", a.snoozeUntil);
            o.put("repeats_left", a.repeatsLeft);
            o.put("last_fired", a.lastFired);
            o.put("next_at", a.nextAt);
        }
        return o;
    }

    static Alarm alarm(JSONObject o) {
        Alarm a = new Alarm();
        a.id = o.optInt("id", 0);
        a.hour = clamp(o.optInt("hour", 6), 0, 23);
        a.minute = clamp(o.optInt("minute", 0), 0, 59);
        a.days = o.optInt("days", 0) & Alarm.EVERY_DAY;
        a.noRest = o.optBoolean("no_rest", false);
        a.cholHamoed = o.optBoolean("chol_hamoed", true);
        a.label = o.optString("label", "");
        a.sound = o.optString("sound", "");
        a.soundTitle = o.optString("sound_title", "");
        a.vibrate = o.optBoolean("vibrate", true);
        a.snooze = clamp(o.optInt("snooze", 10), 0, 120);
        a.silence = clamp(o.optInt("silence", 10), 0, 120);
        a.repeats = clamp(o.optInt("repeats", 0), 0, Prefs.REPEATS_MAX);
        a.ringMode = clamp(o.optInt("ring_mode", 0), 0, Ring.M_NAMES.length - 1);
        a.enabled = o.optBoolean("enabled", true);
        a.zman = o.optInt("zman", -1);
        if (a.zman < -1 || a.zman >= Zmanim.NAMES.length) a.zman = -1;
        a.offset = clamp(o.optInt("offset", 0), -720, 720);
        a.created = o.optLong("created", 0);
        a.skip = o.optLong("skip", 0);
        a.snoozeUntil = o.optLong("snooze_until", 0);
        a.repeatsLeft = clamp(o.optInt("repeats_left", 0), 0, Prefs.REPEATS_MAX);
        a.lastFired = o.optLong("last_fired", 0);
        a.nextAt = o.optLong("next_at", 0);
        return a;
    }

    static JSONObject timer(Timer t) throws JSONException {
        JSONObject o = new JSONObject();
        o.put("id", t.id);
        o.put("label", t.label);
        o.put("length", t.length);
        o.put("end_at", t.endAt);
        o.put("remaining", t.remaining);
        o.put("state", t.state);
        o.put("created", t.created);
        return o;
    }

    static Timer timer(JSONObject o) {
        Timer t = new Timer();
        t.id = o.optInt("id", 0);
        t.label = o.optString("label", "");
        t.length = o.optLong("length", 0);
        t.endAt = o.optLong("end_at", 0);
        t.remaining = o.optLong("remaining", 0);
        t.state = o.optInt("state", Timer.RUNNING);
        t.created = o.optLong("created", 0);
        return t;
    }

    static JSONArray alarms(java.util.List<Alarm> list, boolean withState) throws JSONException {
        JSONArray a = new JSONArray();
        for (Alarm x : list) a.put(alarm(x, withState));
        return a;
    }

    static int clamp(int v, int lo, int hi) {
        return v < lo ? lo : v > hi ? hi : v;
    }
}
