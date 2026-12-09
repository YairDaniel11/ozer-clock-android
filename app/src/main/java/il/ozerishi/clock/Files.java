package il.ozerishi.clock;

// מועתק (חלקית) מ-ozer-ishi-android, commit 9f4977b: dataDir, readUtf8/writeUtf8 והלוג. בלי חיפוש קובצי ZIM.

import android.content.Context;
import android.os.Environment;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Locale;

/** תיקיות וקבצים: תיקיית העבודה Ozer (משותפת לעוזר ולאפליקציות הנלוות), לוג, וקריאה/כתיבה של טקסט. */
final class Files {
    private Files() {}

    /** תיקיית העבודה: /sdcard/Ozer אם אפשר לכתוב אליה, אחרת התיקייה הפרטית של האפליקציה (אנדרואיד חדש). */
    static File dataDir(Context c) {
        File d = new File(Environment.getExternalStorageDirectory(), "Ozer");
        if ((d.isDirectory() || d.mkdirs()) && d.canWrite()) return d;
        File ext = c.getExternalFilesDir(null);
        return ext != null ? ext : c.getFilesDir();
    }

    static String readUtf8(File f) throws IOException {
        InputStream in = new FileInputStream(f);
        try {
            return readUtf8(in);
        } finally {
            in.close();
        }
    }

    static String readUtf8(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        String s = out.toString("UTF-8");
        if (s.length() > 0 && s.charAt(0) == '﻿') s = s.substring(1);
        return s;
    }

    static void writeUtf8(File f, String s, boolean append) throws IOException {
        FileOutputStream out = new FileOutputStream(f, append);
        try {
            out.write(s.getBytes("UTF-8"));
        } finally {
            out.close();
        }
    }

    /** כתיבה בטוחה: לקובץ זמני ואז החלפה, כך שקריסה באמצע לא משאירה קובץ חצוי. */
    static void writeAtomic(File f, String s) throws IOException {
        File tmp = new File(f.getPath() + ".tmp");
        FileOutputStream out = new FileOutputStream(tmp, false);
        try {
            out.write(s.getBytes("UTF-8"));
            try {
                out.getFD().sync();
            } catch (Throwable ignored) {
            }
        } finally {
            out.close();
        }
        if (!tmp.renameTo(f)) {
            f.delete();
            if (!tmp.renameTo(f)) throw new IOException("לא הצלחתי לשמור את " + f.getName());
        }
    }

    // ---------- לוג ----------
    // לוג אבחון (כל צלצול, נודניק, כיבוי ותזמון) - הכלי הכי טוב להבין למה שעון צלצל או לא צלצל.

    private static File logFile;

    static synchronized void initLog(Context c) {
        if (logFile != null) return;
        try {
            logFile = new File(dataDir(c), "clock-log.txt");
            // שומרים רק את הסוף כדי שהקובץ לא יגדל בלי סוף
            if (logFile.length() > 512 * 1024) {
                String s = readUtf8(logFile);
                writeUtf8(logFile, s.substring(s.length() - 128 * 1024), false);
            }
        } catch (Throwable ignored) {
        }
    }

    static synchronized void log(String s) {
        android.util.Log.i("OzerClock", s);
        if (logFile == null) return;
        try {
            String line = new java.text.SimpleDateFormat("MM-dd HH:mm:ss", Locale.ROOT).format(new java.util.Date())
                    + " " + s + "\n";
            writeUtf8(logFile, line, true);
        } catch (Throwable ignored) {
        }
    }

    static synchronized File logFile() {
        return logFile;
    }
}
