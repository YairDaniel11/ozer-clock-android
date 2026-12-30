package il.ozerishi.clock;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * העדפות המשתמש (SharedPreferences "clock"). מפתח חדש כאן - להוסיף ל-Backup.KEYS או ל-Backup.EXCLUDED
 * (BackupTest נכשל אם שכחו).
 */
final class Prefs {
    private Prefs() {}

    static final int MODE_SYSTEM = 0, MODE_LIGHT = 1, MODE_DARK = 2;
    static final String[] MODE_NAMES = {"לפי המערכת", "בהיר", "כהה"};
    static final String[] SIZE_NAMES = {"רגיל", "גדול", "גדול מאוד"};
    static final float[] SIZES = {1.0f, 1.18f, 1.36f};

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences("clock", Context.MODE_PRIVATE);
    }

    static SharedPreferences store(Context c) {
        return sp(c);
    }

    // ---------- מראה (Ui) ----------

    static int palette(Context c) { return sp(c).getInt("palette", 0); }
    static void setPalette(Context c, int v) { sp(c).edit().putInt("palette", v).apply(); }

    static int mode(Context c) { return sp(c).getInt("mode", MODE_SYSTEM); }
    static void setMode(Context c, int v) { sp(c).edit().putInt("mode", v).apply(); }

    static int textSize(Context c) { return sp(c).getInt("size", 0); }
    static void setTextSize(Context c, int v) { sp(c).edit().putInt("size", v).apply(); }

    /** להסתיר את שורת המקשים בתחתית המסך. */
    static boolean hideKeyHints(Context c) { return sp(c).getBoolean("hide_keys", false); }
    static void setHideKeyHints(Context c, boolean v) { sp(c).edit().putBoolean("hide_keys", v).apply(); }

    /** מפתח שמשתנה כשמשהו שמשפיע על המראה משתנה - כדי לבנות את המסך מחדש. */
    static String looksKey(Context c) {
        return palette(c) + "/" + mode(c) + "/" + textSize(c) + "/" + Ui.systemDark(c) + "/" + hideKeyHints(c);
    }

    // ---------- ברירות מחדל לשעון חדש ----------

    static final int[] SNOOZES = {0, 3, 5, 9, 10, 15, 20, 30};
    static final String[] SNOOZE_NAMES = {"בלי נודניק", "3 דקות", "5 דקות", "9 דקות", "10 דקות", "15 דקות", "20 דקות", "30 דקות"};
    /** גבולות לנודניק שנבחר במספר (המקסימום זהה ל-Json ול-Link). */
    static final int SNOOZE_MIN = 1, SNOOZE_MAX = 120;

    /** "10 דקות" / "בלי נודניק" - גם לערך שלא ברשימה (נבחר במספר, או הגיע מהעוזר). */
    static String snoozeName(int minutes) {
        return minutes <= 0 ? SNOOZE_NAMES[0] : Schedule.duration(minutes);
    }

    static final int[] SILENCES = {1, 3, 5, 10, 15, 20, 30, 0};
    static final String[] SILENCE_NAMES = {"אחרי דקה", "אחרי 3 דקות", "אחרי 5 דקות", "אחרי 10 דקות", "אחרי 15 דקות",
            "אחרי 20 דקות", "אחרי 30 דקות", "אף פעם"};

    static int defSnooze(Context c) { return sp(c).getInt("def_snooze", 10); }
    static void setDefSnooze(Context c, int v) { sp(c).edit().putInt("def_snooze", v).apply(); }

    /** נודניק אוטומטי: כמה פעמים לחזור לבד כשלא עונים. המקסימום זהה ל-Json ול-Link. */
    static final int[] REPEATS = {0, 1, 2, 3, 4, 5, 10};
    static final int REPEATS_MAX = 10;

    /** "בלי" / "פעם אחת" / "3 פעמים". */
    static String timesName(int n) {
        return n <= 0 ? "בלי" : n == 1 ? "פעם אחת" : n == 2 ? "פעמיים" : n + " פעמים";
    }

    /** מה שמוצג בשורה: "3 פעמים, כל 10 דקות", או למה זה לא יפעל בשעון הזה. */
    static String repeatsName(int repeats, int snooze, int silence) {
        if (repeats <= 0) return timesName(0);
        if (snooze <= 0) return timesName(repeats) + " (צריך נודניק)";
        if (silence <= 0) return timesName(repeats) + " (צריך השתקה אוטומטית)";
        return timesName(repeats) + ", כל " + snoozeName(snooze);
    }

    static String[] repeatsNames() {
        String[] s = new String[REPEATS.length];
        for (int i = 0; i < s.length; i++) s[i] = timesName(REPEATS[i]);
        return s;
    }

    static int defRepeats(Context c) { return sp(c).getInt("def_repeats", 0); }
    static void setDefRepeats(Context c, int v) { sp(c).edit().putInt("def_repeats", v).apply(); }

    static int defSilence(Context c) { return sp(c).getInt("def_silence", 10); }
    static void setDefSilence(Context c, int v) { sp(c).edit().putInt("def_silence", v).apply(); }

    static boolean defVibrate(Context c) { return sp(c).getBoolean("def_vibrate", true); }
    static void setDefVibrate(Context c, boolean v) { sp(c).edit().putBoolean("def_vibrate", v).apply(); }

    /** צליל: "" = צליל ההשכמה של המערכת, "-" = בלי צליל, אחרת URI. */
    static String defSound(Context c) { return sp(c).getString("def_sound", ""); }
    static String defSoundTitle(Context c) { return sp(c).getString("def_sound_title", ""); }
    static void setDefSound(Context c, String uri, String title) {
        sp(c).edit().putString("def_sound", uri).putString("def_sound_title", title).apply();
    }

    static int defDays(Context c) { return sp(c).getInt("def_days", 0); }
    static void setDefDays(Context c, int v) { sp(c).edit().putInt("def_days", v).apply(); }

    static boolean defNoRest(Context c) { return sp(c).getBoolean("def_no_rest", false); }
    static void setDefNoRest(Context c, boolean v) { sp(c).edit().putBoolean("def_no_rest", v).apply(); }

    static boolean defCholHamoed(Context c) { return sp(c).getBoolean("def_chol", true); }
    static void setDefCholHamoed(Context c, boolean v) { sp(c).edit().putBoolean("def_chol", v).apply(); }

    static int defRingMode(Context c) { return sp(c).getInt("def_ring_mode", 0); }
    static void setDefRingMode(Context c, int v) { sp(c).edit().putInt("def_ring_mode", v).apply(); }

    // ---------- התנהגות לפי פרופיל הצלצול (Ring.decide) ----------

    static int vibrateProfile(Context c) { return sp(c).getInt("profile_vibrate", Ring.P_NORMAL); }
    static void setVibrateProfile(Context c, int v) { sp(c).edit().putInt("profile_vibrate", v).apply(); }

    static int silentProfile(Context c) { return sp(c).getInt("profile_silent", Ring.P_NORMAL); }
    static void setSilentProfile(Context c, int v) { sp(c).edit().putInt("profile_silent", v).apply(); }

    /** הגברה הדרגתית של הצליל (בחצי הדקה הראשונה). */
    static boolean gradual(Context c) { return sp(c).getBoolean("gradual", false); }
    static void setGradual(Context c, boolean v) { sp(c).edit().putBoolean("gradual", v).apply(); }

    /** הכפתור המסומן כשהשעון מתחיל לצלצל (מקש אישור לוחץ עליו): Ring.KEY_DISMISS / KEY_SNOOZE. */
    static int ringKey(Context c) {
        return sp(c).getInt("ring_key", Ring.KEY_DISMISS) == Ring.KEY_SNOOZE ? Ring.KEY_SNOOZE : Ring.KEY_DISMISS;
    }
    static void setRingKey(Context c, int v) { sp(c).edit().putInt("ring_key", v).apply(); }

    // ---------- טיימר ----------

    static String timerSound(Context c) { return sp(c).getString("timer_sound", ""); }
    static String timerSoundTitle(Context c) { return sp(c).getString("timer_sound_title", ""); }
    static void setTimerSound(Context c, String uri, String title) {
        sp(c).edit().putString("timer_sound", uri).putString("timer_sound_title", title).apply();
    }

    static boolean timerVibrate(Context c) { return sp(c).getBoolean("timer_vibrate", true); }
    static void setTimerVibrate(Context c, boolean v) { sp(c).edit().putBoolean("timer_vibrate", v).apply(); }

    /** משך הטיימר האחרון (שניות) - מוצע בפעם הבאה. */
    static int lastTimer(Context c) { return sp(c).getInt("last_timer", 600); }
    static void setLastTimer(Context c, int v) { sp(c).edit().putInt("last_timer", v).apply(); }

    // ---------- זמני היום ----------

    /** עיר לזמני היום (אינדקס ב-Zmanim.CITIES). ברירת מחדל: בני ברק (כמו בעוזר). */
    static int city(Context c) { return sp(c).getInt("city", 0); }
    static void setCity(Context c, int v) { sp(c).edit().putInt("city", v).apply(); }

    // ---------- התראה לפני השעון ----------

    static final int[] UPCOMING = {0, 30, 60, 120};
    static final String[] UPCOMING_NAMES = {"בלי", "חצי שעה לפני", "שעה לפני", "שעתיים לפני"};
    static int upcoming(Context c) { return sp(c).getInt("upcoming", 0); }
    static void setUpcoming(Context c, int v) { sp(c).edit().putInt("upcoming", v).apply(); }

    // ---------- גיבוי ועדכון ----------

    /** גיבוי אוטומטי ל-Ozer/clock-backup.json אחרי כל שינוי. */
    static boolean autoBackup(Context c) { return sp(c).getBoolean("auto_backup", true); }
    static void setAutoBackup(Context c, boolean v) { sp(c).edit().putBoolean("auto_backup", v).apply(); }

    static boolean autoUpdate(Context c) { return sp(c).getBoolean("auto_update", true); }
    static void setAutoUpdate(Context c, boolean v) { sp(c).edit().putBoolean("auto_update", v).apply(); }
    static long lastUpdateCheck(Context c) { return sp(c).getLong("update_check", 0); }
    static void setLastUpdateCheck(Context c, long t) { sp(c).edit().putLong("update_check", t).apply(); }
    static String postponedTag(Context c) { return sp(c).getString("update_later_tag", ""); }
    static long postponedAt(Context c) { return sp(c).getLong("update_later_at", 0); }
    static void setPostponed(Context c, String tag, long t) {
        sp(c).edit().putString("update_later_tag", tag).putLong("update_later_at", t).apply();
    }

    /** שאלה חד-פעמית על הרשאות בפתיחה הראשונה. */
    static boolean askedPermissions(Context c) { return sp(c).getBoolean("asked_perm", false); }
    static void setAskedPermissions(Context c) { sp(c).edit().putBoolean("asked_perm", true).apply(); }

    /** הוצעה כבר שחזור אוטומטי מהגיבוי (פעם אחת, כשהרשימה ריקה). */
    static boolean offeredRestore(Context c) { return sp(c).getBoolean("offered_restore", false); }
    static void setOfferedRestore(Context c) { sp(c).edit().putBoolean("offered_restore", true).apply(); }

    // ---------- עזרים ----------

    static String hm(int mins) {
        return String.format(java.util.Locale.ROOT, "%02d:%02d", mins / 60, mins % 60);
    }

    /** "23:30" / "23.30" / "2330" / "7" -> דקות מחצות, או -1 אם לא תקין. (מועתק מ-Prefs של העוזר.) */
    static int parseTime(String s) {
        String t = s.trim().replace('.', ':').replace(' ', ':').replace('*', ':');
        int h, m = 0;
        try {
            if (t.contains(":")) {
                String[] p = t.split(":+");
                h = Integer.parseInt(p[0]);
                if (p.length > 1 && p[1].length() > 0) m = Integer.parseInt(p[1]);
            } else if (t.matches("\\d{3,4}")) {
                int v = Integer.parseInt(t);
                h = v / 100;
                m = v % 100;
            } else {
                h = Integer.parseInt(t);
            }
        } catch (NumberFormatException e) {
            return -1;
        }
        if (h == 24 && m == 0) h = 0;
        if (h < 0 || h > 23 || m < 0 || m > 59) return -1;
        return h * 60 + m;
    }

    static int indexOf(int[] arr, int v, int def) {
        for (int i = 0; i < arr.length; i++) if (arr[i] == v) return i;
        return def;
    }
}
