package il.ozerishi.clock;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;

/**
 * שלב אופציונלי למכשירים עם root: גיבוי נתוני השעון המקורי של הטלפון, ייבוא השעונים שלו, והשבתתו
 * (pm disable-user) כדי שלא יצלצל בכפל - ושחזור. בלי root האפליקציה עובדת מלאה, והמשתמש מכבה ידנית.
 * כל פעולת su רצה בתהליכון נפרד ומוגבלת בזמן; הבקשה להרשאת root מופיעה רק אחרי לחיצה של המשתמש.
 */
final class Root {
    private Root() {}

    /** חבילות שעון מקוריות מוכרות. */
    static final String[] STOCK = {"com.android.deskclock", "com.google.android.deskclock",
            "com.sec.android.app.clockpackage", "com.htc.android.worldclock", "com.android.alarmclock",
            "com.motorola.blur.alarmclock", "com.lge.clock", "com.sonyericsson.alarm"};

    private static final Handler main = new Handler(Looper.getMainLooper());
    /** null = עוד לא נבדק. */
    private static Boolean rooted;

    static final class Result {
        int code = -1;
        String out = "";
    }

    /** מריץ פקודה כ-root; חוסם - לא לקרוא מתהליכון הממשק. */
    static Result su(String cmd, long timeoutMs) {
        final Result r = new Result();
        try {
            ProcessBuilder pb = new ProcessBuilder("su", "-c", cmd);
            pb.redirectErrorStream(true);
            final Process p = pb.start();
            final StringBuilder sb = new StringBuilder();
            Thread reader = new Thread(new Runnable() {
                @Override public void run() {
                    try {
                        BufferedReader br = new BufferedReader(new InputStreamReader(p.getInputStream(), "UTF-8"));
                        String line;
                        while ((line = br.readLine()) != null) sb.append(line).append('\n');
                    } catch (Throwable ignored) {
                    }
                }
            });
            reader.start();
            reader.join(timeoutMs);
            if (reader.isAlive()) {
                p.destroy();
                r.out = sb.toString();
                return r;
            }
            r.code = p.waitFor();
            r.out = sb.toString();
        } catch (Throwable t) {
            r.out = String.valueOf(t.getMessage());
        }
        return r;
    }

    static String q(String s) {
        return "'" + s.replace("'", "'\\''") + "'";
    }

    static List<String> installedStock(Context c) {
        List<String> out = new ArrayList<>();
        PackageManager pm = c.getPackageManager();
        for (String p : STOCK) {
            try {
                if (pm.getApplicationInfo(p, 0) != null) out.add(p);
            } catch (PackageManager.NameNotFoundException ignored) {
            }
        }
        return out;
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("clock", Context.MODE_PRIVATE);
    }

    /** חבילות שהשבתנו (מופרדות בפסיק) - כדי שאפשר יהיה להחזיר. */
    static String disabled(Context c) {
        return prefs(c).getString("root_disabled", "");
    }

    interface Done {
        void done(boolean ok, String message);
    }

    private static void post(final Done d, final boolean ok, final String msg) {
        main.post(new Runnable() {
            @Override public void run() { d.done(ok, msg); }
        });
    }

    // ---------- בדיקה ----------

    static void detect(final Done d) {
        new Thread(new Runnable() {
            @Override public void run() {
                Result r = su("id", 20000);
                boolean ok = r.code == 0 && r.out.contains("uid=0");
                rooted = ok;
                post(d, ok, ok ? "נמצאה גישת root" : "אין גישת root");
            }
        }).start();
    }

    // ---------- גיבוי ----------

    /** מעתיק את databases ו-shared_prefs של החבילה ל-Ozer/originals/חבילה/. */
    static void backupStock(final Context c, final String pkg, final Done d) {
        final File dest = new File(new File(Files.dataDir(c), "originals"), pkg);
        new Thread(new Runnable() {
            @Override public void run() {
                String dst = q(dest.getAbsolutePath());
                String cmd = "mkdir -p " + dst + " && for sub in databases shared_prefs; do "
                        + "mkdir -p " + dst + "/$sub; "
                        + "for f in /data/data/" + pkg + "/$sub/*; do "
                        + "[ -f \"$f\" ] && cat \"$f\" > " + dst + "/$sub/$(basename \"$f\"); done; done; "
                        + PrivateCopy.shell(dst, c.getApplicationInfo().uid) + "; echo done";
                Result r = su(cmd, 60000);
                boolean ok = r.out.contains("done");
                Files.log("גיבוי " + pkg + " -> " + dest + ": " + (ok ? "הצליח" : r.out));
                post(d, ok, ok ? "נשמר ב-" + dest.getAbsolutePath() : "הגיבוי נכשל");
            }
        }).start();
    }

    // ---------- ייבוא ----------

    /** ממיר את daysofweek של AOSP (ביט 0 = שני ... ביט 6 = ראשון) לימים שלנו. */
    static int daysFromStock(int bits) {
        int[] map = {Alarm.MON, Alarm.TUE, Alarm.WED, Alarm.THU, Alarm.FRI, Alarm.SAT, Alarm.SUN};
        int out = 0;
        for (int i = 0; i < 7; i++) if ((bits & (1 << i)) != 0) out |= map[i];
        return out;
    }

    private static int col(Cursor c, String... names) {
        for (String n : names) {
            int i = c.getColumnIndex(n);
            if (i >= 0) return i;
        }
        return -1;
    }

    /** קורא שעונים מקובץ alarms.db שהועתק; ננסה את הטבלאות המוכרות. */
    static List<Alarm> readStock(Context c, File db) {
        List<Alarm> out = new ArrayList<>();
        SQLiteDatabase s = null;
        try {
            s = SQLiteDatabase.openDatabase(db.getAbsolutePath(), null, SQLiteDatabase.OPEN_READONLY);
            String[] tables = {"alarm_templates", "alarms"};
            for (String t : tables) {
                Cursor cur;
                try {
                    cur = s.rawQuery("SELECT * FROM " + t, null);
                } catch (Throwable e) {
                    continue;
                }
                try {
                    int h = col(cur, "hour"), m = col(cur, "minutes"), dd = col(cur, "daysofweek"),
                            en = col(cur, "enabled"), vb = col(cur, "vibrate"), lb = col(cur, "label", "message");
                    if (h < 0 || m < 0) continue;
                    while (cur.moveToNext()) {
                        Alarm a = Clock.newAlarm(c, cur.getInt(h), cur.getInt(m));
                        a.days = dd >= 0 ? daysFromStock(cur.getInt(dd)) : 0;
                        a.enabled = en < 0 || cur.getInt(en) != 0;
                        if (vb >= 0) a.vibrate = cur.getInt(vb) != 0;
                        if (lb >= 0 && !cur.isNull(lb)) a.label = cur.getString(lb);
                        out.add(a);
                    }
                    if (!out.isEmpty()) break;
                } finally {
                    cur.close();
                }
            }
        } catch (Throwable e) {
            Files.log("קריאת alarms.db נכשלה: " + e);
        } finally {
            if (s != null) s.close();
        }
        return out;
    }

    static void importStock(final Context c, final String pkg, final Done d) {
        final File tmp = new File(c.getCacheDir(), "stock-alarms.db");
        new Thread(new Runnable() {
            @Override public void run() {
                String dst = q(tmp.getAbsolutePath());
                Result r = su("cat /data/data/" + pkg + "/databases/alarms.db > " + dst + " && chmod 666 " + dst + "; echo done", 30000);
                if (!r.out.contains("done") || !tmp.isFile() || tmp.length() == 0) {
                    post(d, false, "לא נמצא קובץ השעונים של " + pkg);
                    return;
                }
                List<Alarm> found = readStock(c, tmp);
                tmp.delete();
                if (found.isEmpty()) {
                    post(d, false, "לא נמצאו שעונים לייבוא");
                    return;
                }
                for (Alarm a : found) Clock.save(c, a);
                post(d, true, "יובאו " + found.size() + " שעונים");
            }
        }).start();
    }

    // ---------- השבתה והחזרה ----------

    static void setStockEnabled(final Context c, final List<String> pkgs, final boolean enable, final Done d) {
        new Thread(new Runnable() {
            @Override public void run() {
                StringBuilder names = new StringBuilder();
                int bad = 0;
                for (String p : pkgs) {
                    Result r;
                    if (enable) {
                        r = su("pm enable " + p, 30000);
                    } else {
                        r = su("pm disable-user --user 0 " + p, 30000);
                        if (r.code != 0) r = su("pm disable " + p, 30000);
                    }
                    if (r.code == 0) {
                        if (names.length() > 0) names.append(',');
                        names.append(p);
                    } else {
                        bad++;
                        Files.log("pm " + (enable ? "enable " : "disable ") + p + " נכשל: " + r.out);
                    }
                }
                if (enable) {
                    prefs(c).edit().remove("root_disabled").commit();
                } else if (names.length() > 0) {
                    String old = disabled(c);
                    prefs(c).edit().putString("root_disabled", old.length() > 0 ? old + "," + names : names.toString()).commit();
                }
                post(d, bad == 0, bad == 0 ? (enable ? "השעון המקורי הוחזר לפעולה" : "השעון המקורי הושבת")
                        : "חלק מהפעולות נכשלו (ראו לוג)");
            }
        }).start();
    }

    // ---------- שורות בהגדרות ----------

    static void settingsRows(final Activity a, final Ui ui, LinearLayout list, final Runnable refresh) {
        final Done toast = new Done() {
            @Override public void done(boolean ok, String message) {
                Toast.makeText(a, message, Toast.LENGTH_LONG).show();
                refresh.run();
            }
        };
        final List<String> stock = installedStock(a);
        if (rooted == null) {
            Dialogs.row(ui, list, "גישת root", "לא נבדק. אפשר לבדוק (יופיע אישור מהמערכת) כדי לייבא ולהשבית את השעון המקורי",
                    new View.OnClickListener() {
                        @Override public void onClick(View v) { detect(toast); }
                    });
        }
        if (rooted == null || !rooted) {
            String where = stock.isEmpty() ? "" : "\nשעון מקורי שנמצא: " + stock.get(0);
            Dialogs.row(ui, list, "כיבוי ידני של השעון המקורי",
                    "כדי שלא יצלצל בכפל: כבו את כל השעונים באפליקציית השעון של הטלפון, או השביתו אותה בהגדרות > אפליקציות."
                            + where,
                    new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            ui.message("השעון המקורי", "שעון מעורר אחד מספיק. אם נשארו שעונים פעילים באפליקציית השעון של "
                                    + "הטלפון, הם יצלצלו בנוסף לשעון הזה. כבו אותם שם, או השביתו את האפליקציה בהגדרות "
                                    + "המכשיר. (בלי root אי אפשר לעשות זאת עבורכם.)");
                        }
                    });
            return;
        }
        if (stock.isEmpty()) {
            Dialogs.row(ui, list, "השעון המקורי", "לא נמצאה אפליקציית שעון מקורית מוכרת", new View.OnClickListener() {
                @Override public void onClick(View v) { }
            });
            return;
        }
        final String pkg = stock.get(0);
        Dialogs.row(ui, list, "גיבוי נתוני השעון המקורי", pkg + " -> Ozer/originals", new View.OnClickListener() {
            @Override public void onClick(View v) { backupStock(a, pkg, toast); }
        });
        Dialogs.row(ui, list, "ייבוא השעונים מהשעון המקורי", "מוסיף את השעונים שלו לרשימה כאן", new View.OnClickListener() {
            @Override public void onClick(View v) {
                ui.confirm("ייבוא שעונים", "לייבא את השעונים מ-" + pkg + "? מומלץ לגבות קודם.", "ייבוא", "ביטול",
                        new Runnable() {
                            @Override public void run() { importStock(a, pkg, toast); }
                        }, null);
            }
        });
        final String dis = disabled(a);
        if (dis.length() == 0) {
            Dialogs.row(ui, list, "השבתת השעון המקורי", "כדי שלא יצלצל בכפל. אפשר להחזיר בכל עת", new View.OnClickListener() {
                @Override public void onClick(View v) {
                    ui.confirm("השבתת השעון המקורי", "להשבית את " + pkg + "? מומלץ לגבות ולייבא קודם. אפשר להחזיר מכאן.",
                            "השבתה", "ביטול", new Runnable() {
                                @Override public void run() { setStockEnabled(a, installedStock(a), false, toast); }
                            }, null);
                }
            });
        } else {
            Dialogs.row(ui, list, "החזרת השעון המקורי", "מושבת כרגע: " + dis, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    List<String> l = new ArrayList<>();
                    for (String p : dis.split(",")) if (p.length() > 0) l.add(p);
                    setStockEnabled(a, l, true, toast);
                }
            });
        }
    }
}
