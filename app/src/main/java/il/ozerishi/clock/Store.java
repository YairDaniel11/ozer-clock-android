package il.ozerishi.clock;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * כל הנתונים (שעונים וטיימרים) בקובץ JSON אחד בתיקייה הפרטית (files/clock.json), בזיכרון ובכתיבה בטוחה.
 * הגישה מכמה תהליכונים (ממשק, Receiver, ה-binder של Link) - כל פעולה מסונכרנת. קוראים מקבלים עותקים;
 * שינוי - דרך edit(), שמבצע ושומר בפעולה אחת. אחרי שינוי קוראים ל-Clock.changed (תזמון, גיבוי, מסך).
 */
final class Store {
    private static Store inst;

    private final File file;
    private final List<Alarm> alarms = new ArrayList<>();
    private final List<Timer> timers = new ArrayList<>();
    private int nextId = 1;
    /** האם הקובץ היה קיים בטעינה (התקנה חדשה -> אפשר להציע שחזור מגיבוי). */
    final boolean existed;

    interface Edit<T> {
        T apply(List<Alarm> alarms, List<Timer> timers);
    }

    static synchronized Store get(Context c) {
        if (inst == null) inst = new Store(c.getApplicationContext());
        return inst;
    }

    private Store(Context c) {
        file = new File(c.getFilesDir(), "clock.json");
        existed = file.isFile();
        if (existed) {
            try {
                JSONObject o = new JSONObject(Files.readUtf8(file));
                nextId = o.optInt("next_id", 1);
                JSONArray a = o.optJSONArray("alarms");
                if (a != null) for (int i = 0; i < a.length(); i++) alarms.add(Json.alarm(a.getJSONObject(i)));
                JSONArray t = o.optJSONArray("timers");
                if (t != null) for (int i = 0; i < t.length(); i++) timers.add(Json.timer(t.getJSONObject(i)));
                for (Alarm x : alarms) nextId = Math.max(nextId, x.id + 1);
                for (Timer x : timers) nextId = Math.max(nextId, x.id + 1);
            } catch (Throwable e) {
                Files.log("קריאת clock.json נכשלה: " + e);
            }
        }
    }

    private void save() {
        try {
            JSONObject o = new JSONObject();
            o.put("format", 1);
            o.put("next_id", nextId);
            o.put("alarms", Json.alarms(alarms, true));
            JSONArray t = new JSONArray();
            for (Timer x : timers) t.put(Json.timer(x));
            o.put("timers", t);
            Files.writeAtomic(file, o.toString());
        } catch (Throwable e) {
            Files.log("שמירת clock.json נכשלה: " + e);
        }
    }

    /** מבצע שינוי על הרשימות החיות ושומר. */
    synchronized <T> T edit(Edit<T> e) {
        T r = e.apply(alarms, timers);
        save();
        return r;
    }

    synchronized int newId() {
        return nextId++;
    }

    /** כל השעונים (עותקים), לפי שעה. */
    synchronized List<Alarm> alarms() {
        List<Alarm> out = new ArrayList<>();
        for (Alarm a : alarms) out.add(a.copy());
        Collections.sort(out, new Comparator<Alarm>() {
            @Override public int compare(Alarm x, Alarm y) {
                int dx = x.hour * 60 + x.minute, dy = y.hour * 60 + y.minute;
                return dx != dy ? dx - dy : x.id - y.id;
            }
        });
        return out;
    }

    synchronized Alarm alarm(int id) {
        for (Alarm a : alarms) if (a.id == id) return a.copy();
        return null;
    }

    synchronized List<Timer> timers() {
        List<Timer> out = new ArrayList<>();
        for (Timer t : timers) out.add(t.copy());
        return out;
    }

    synchronized Timer timer(int id) {
        for (Timer t : timers) if (t.id == id) return t.copy();
        return null;
    }

    /** שעון חדש (מקבל מזהה) או עדכון של קיים לפי id. מחזיר את המזהה. */
    synchronized int putAlarm(Alarm a) {
        Alarm c = a.copy();
        if (c.id <= 0) {
            c.id = nextId++;
            if (c.created == 0) c.created = System.currentTimeMillis();
            alarms.add(c);
        } else {
            boolean found = false;
            for (int i = 0; i < alarms.size(); i++) {
                if (alarms.get(i).id == c.id) {
                    alarms.set(i, c);
                    found = true;
                    break;
                }
            }
            if (!found) alarms.add(c);
        }
        save();
        return c.id;
    }

    synchronized int deleteAlarms(java.util.Collection<Integer> ids) {
        int n = 0;
        for (int i = alarms.size() - 1; i >= 0; i--) {
            if (ids.contains(alarms.get(i).id)) {
                alarms.remove(i);
                n++;
            }
        }
        if (n > 0) save();
        return n;
    }

    synchronized int putTimer(Timer t) {
        Timer c = t.copy();
        if (c.id <= 0) {
            c.id = nextId++;
            if (c.created == 0) c.created = System.currentTimeMillis();
            timers.add(c);
        } else {
            boolean found = false;
            for (int i = 0; i < timers.size(); i++) {
                if (timers.get(i).id == c.id) {
                    timers.set(i, c);
                    found = true;
                    break;
                }
            }
            if (!found) timers.add(c);
        }
        save();
        return c.id;
    }

    synchronized boolean deleteTimer(int id) {
        for (int i = 0; i < timers.size(); i++) {
            if (timers.get(i).id == id) {
                timers.remove(i);
                save();
                return true;
            }
        }
        return false;
    }
}
