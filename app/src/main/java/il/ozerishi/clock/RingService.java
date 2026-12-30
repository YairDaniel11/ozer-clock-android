package il.ozerishi.clock;

import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.RingtoneManager;
import android.media.ToneGenerator;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.Vibrator;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * שירות קדמי שמצלצל: צליל (בערוץ ההשכמה), רטט, התראה במסך מלא ומסך הצלצול (RingActivity).
 * כמה שעונים/טיימרים בבת אחת - בתור, אחד אחרי השני. כל הפעולות בתהליכון הראשי.
 * השתקה אוטומטית אחרי X דקות בלי תגובה -> התראת "לא נענה".
 */
public final class RingService extends Service {

    static final class Item {
        boolean timer;
        int id;
        String title, text;
        int flags;
        String sound;
        int silence, snooze;
        /** נודניקים אוטומטיים שנשארו (0 = אם לא עונים - מושתק ונרשם כפוספס). */
        int repeatsLeft;
        long started;
    }

    interface Listener {
        void onRingChanged();
    }

    private static final Handler main = new Handler(Looper.getMainLooper());
    private static RingService self;
    private static final List<Item> queue = new ArrayList<>();
    private static Item current;
    private static Listener listener;

    private MediaPlayer player;
    private ToneGenerator tone;
    private Vibrator vibrator;
    private boolean focus;
    private final Runnable timeout = new Runnable() {
        @Override public void run() { onTimeout(); }
    };
    private final Runnable beep = new Runnable() {
        @Override public void run() { beepLoop(); }
    };
    private float volume;
    private final Runnable ramp = new Runnable() {
        @Override public void run() { rampStep(); }
    };

    // ---------- ממשק סטטי ----------

    static void start(Context c, List<Integer> alarms, List<Integer> timers) {
        Intent i = new Intent(c, RingService.class);
        i.putExtra("alarms", toArray(alarms));
        i.putExtra("timers", toArray(timers));
        try {
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i);
            else c.startService(i);
        } catch (Throwable t) {
            // אנדרואיד 12+ חוסם לפעמים שירות קדמי מהרקע (למשל אחרי שינוי שעה) - לפחות להודיע
            Files.log("הפעלת הצלצול נכשלה: " + t);
            for (int id : alarms) {
                Alarm a = Store.get(c).alarm(id);
                if (a != null) Notifier.missed(c, a, "המערכת חסמה את הצלצול. פתח את האפליקציה פעם אחת.");
            }
            Wake.release();
        }
    }

    private static int[] toArray(List<Integer> l) {
        int[] a = new int[l.size()];
        for (int k = 0; k < a.length; k++) a[k] = l.get(k);
        return a;
    }

    static void setListener(Listener l) {
        listener = l;
    }

    static Item current() {
        return current;
    }

    static boolean isRinging(int alarmId) {
        if (current != null && !current.timer && current.id == alarmId) return true;
        for (Item x : queue) if (!x.timer && x.id == alarmId) return true;
        return false;
    }

    static boolean ringing() {
        return current != null;
    }

    /** נודניק לשעון שמצלצל עכשיו (בטיימר: עוד דקה). minutes <= 0 = לפי השעון. */
    static boolean snoozeCurrent(Context c) {
        return snoozeCurrent(c, 0);
    }

    static boolean snoozeCurrent(final Context c, final int minutes) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            main.post(new Runnable() {
                @Override public void run() { snoozeCurrent(c, minutes); }
            });
            return current != null;
        }
        Item it = current;
        if (it == null) return false;
        // קודם עוצרים (כדי שהתראת הנודניק תוצג), ואז מעדכנים את השעון
        finishCurrent(c);
        if (it.timer) {
            Clock.addMinute(c, it.id);
        } else {
            int m = minutes > 0 ? minutes : it.snooze;
            if (m <= 0) {
                Clock.dismiss(c, it.id);
            } else {
                Clock.snooze(c, it.id, m);
            }
        }
        return true;
    }

    static boolean dismissCurrent(final Context c) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            main.post(new Runnable() {
                @Override public void run() { dismissCurrent(c); }
            });
            return current != null;
        }
        Item it = current;
        if (it == null) return false;
        finishCurrent(c);
        if (it.timer) {
            Store.get(c).deleteTimer(it.id);
            Files.log("טיימר " + it.id + " נעצר");
            Clock.changed(c);
        } else {
            Clock.dismiss(c, it.id);
        }
        return true;
    }

    /**
     * "כיבוי לכל היום": מכבה את השעון שמצלצל ואת השעונים שמחכים בתור (טיימרים נשארים), ומדלג על כל
     * השעונים שעוד היו מצלצלים היום. מחר הכל חוזר כרגיל.
     */
    static void dismissDay(final Context c) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            main.post(new Runnable() {
                @Override public void run() { dismissDay(c); }
            });
            return;
        }
        for (int k = queue.size() - 1; k >= 0; k--) {
            if (!queue.get(k).timer) queue.remove(k);
        }
        Item it = current;
        if (it != null && !it.timer) finishCurrent(c);
        Clock.skipToday(c);
    }

    /** שעונים שנמחקו: מוציאים מהתור, ואם אחד מהם מצלצל - עוצרים. */
    static void forget(final Context c, final Collection<Integer> ids) {
        main.post(new Runnable() {
            @Override public void run() {
                for (int k = queue.size() - 1; k >= 0; k--) {
                    if (!queue.get(k).timer && ids.contains(queue.get(k).id)) queue.remove(k);
                }
                if (current != null && !current.timer && ids.contains(current.id)) finishCurrent(c);
            }
        });
    }

    static void forgetTimer(final Context c, final int id) {
        main.post(new Runnable() {
            @Override public void run() {
                for (int k = queue.size() - 1; k >= 0; k--) {
                    if (queue.get(k).timer && queue.get(k).id == id) queue.remove(k);
                }
                if (current != null && current.timer && current.id == id) finishCurrent(c);
            }
        });
    }

    private static void finishCurrent(Context c) {
        if (self != null) self.stopRinging();
        current = null;
        if (!queue.isEmpty() && self != null) {
            self.play(queue.remove(0));
        } else {
            queue.clear();
            if (self != null) self.stopAll();
            Wake.release();
        }
        notifyListener();
    }

    private static void notifyListener() {
        if (listener != null) {
            try {
                listener.onRingChanged();
            } catch (Throwable t) {
                Files.log("מסך הצלצול: " + t);
            }
        }
    }

    // ---------- השירות ----------

    @Override public IBinder onBind(Intent intent) {
        return null;
    }

    @Override public void onCreate() {
        super.onCreate();
        self = this;
        Files.initLog(this);
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        List<Item> items = new ArrayList<>();
        if (intent != null) {
            int[] a = intent.getIntArrayExtra("alarms");
            int[] t = intent.getIntArrayExtra("timers");
            if (a != null) for (int id : a) {
                Item it = alarmItem(id);
                if (it != null) items.add(it);
            }
            if (t != null) for (int id : t) {
                Item it = timerItem(id);
                if (it != null) items.add(it);
            }
        }
        // startForeground חייב לבוא מיד (תוך 5 שניות) - גם אם אין מה לצלצל
        Item show = current != null ? current : !items.isEmpty() ? items.get(0) : null;
        startForeground(Notifier.ID_RING, show != null
                ? Notifier.ringing(this, show.title, show.text, show.timer)
                : Notifier.ringing(this, "שעון", "", false));
        queue.addAll(items);
        if (current == null) {
            if (queue.isEmpty()) {
                stopAll();
                Wake.release();
            } else {
                play(queue.remove(0));
            }
        }
        notifyListener();
        return START_NOT_STICKY;
    }

    @Override public void onDestroy() {
        stopRinging();
        if (self == this) self = null;
        current = null;
        queue.clear();
        notifyListener();
        super.onDestroy();
    }

    private Item alarmItem(int id) {
        Alarm a = Store.get(this).alarm(id);
        if (a == null) return null;
        Item it = new Item();
        it.id = id;
        it.title = a.label.length() > 0 ? a.label : "שעון מעורר";
        it.text = "שעון של " + Schedule.hm(a.hour, a.minute);
        it.flags = Ring.decide(a.ringMode, a.vibrate, ringer(), Prefs.vibrateProfile(this), Prefs.silentProfile(this));
        if ("-".equals(a.sound)) it.flags &= ~Ring.SOUND;
        it.sound = a.sound;
        it.silence = a.silence;
        it.snooze = a.snooze;
        it.repeatsLeft = Ring.autoSnooze(a.repeatsLeft, a.snooze, a.silence) ? a.repeatsLeft : 0;
        return it;
    }

    private Item timerItem(int id) {
        Timer t = Store.get(this).timer(id);
        if (t == null) return null;
        Item it = new Item();
        it.timer = true;
        it.id = id;
        it.title = t.label.length() > 0 ? t.label : "הטיימר הסתיים";
        it.text = "טיימר של " + Schedule.clock(t.length);
        it.flags = Ring.decide(Ring.M_PROFILE, Prefs.timerVibrate(this), ringer(),
                Prefs.vibrateProfile(this), Prefs.silentProfile(this));
        it.sound = Prefs.timerSound(this);
        if ("-".equals(it.sound)) it.flags &= ~Ring.SOUND;
        it.silence = 10;
        return it;
    }

    private int ringer() {
        try {
            return ((AudioManager) getSystemService(AUDIO_SERVICE)).getRingerMode();
        } catch (Throwable t) {
            return Ring.RINGER_NORMAL;
        }
    }

    private void play(Item it) {
        current = it;
        it.started = System.currentTimeMillis();
        Files.log("מצלצל: " + (it.timer ? "טיימר " : "שעון ") + it.id + " צליל=" + ((it.flags & Ring.SOUND) != 0)
                + " רטט=" + ((it.flags & Ring.VIBRATE) != 0));
        try {
            Notifier.nm(this).notify(Notifier.ID_RING, Notifier.ringing(this, it.title, it.text, it.timer));
        } catch (Throwable ignored) {
        }
        long hold = it.silence > 0 ? it.silence * 60000L + 30000L : 60 * 60000L;
        Wake.acquire(this, hold);
        if ((it.flags & Ring.SOUND) != 0) startSound(it.sound);
        if ((it.flags & Ring.VIBRATE) != 0) startVibrate();
        main.removeCallbacks(timeout);
        if (it.silence > 0) main.postDelayed(timeout, it.silence * 60000L);
        try {
            startActivity(new Intent(this, RingActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_USER_ACTION));
        } catch (Throwable t) {
            Files.log("פתיחת מסך הצלצול: " + t);
        }
    }

    private void onTimeout() {
        Item it = current;
        if (it == null) return;
        Files.log("הושתק אחרי " + it.silence + " דקות: " + (it.timer ? "טיימר " : "שעון ") + it.id);
        Context c = getApplicationContext();
        finishCurrent(c);
        if (it.timer) {
            Store.get(c).deleteTimer(it.id);
            Clock.changed(c);
        } else if (!Clock.autoSnooze(c, it.id)) {
            Alarm a = Store.get(c).alarm(it.id);
            if (a != null) Notifier.missed(c, a, "הושתק אחרי " + Schedule.duration(it.silence) + " בלי תגובה");
            Clock.dismiss(c, it.id);
        }
    }

    // ---------- צליל ----------

    @SuppressWarnings("deprecation")
    private void startSound(String sound) {
        AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
        try {
            focus = am.requestAudioFocus(null, AudioManager.STREAM_ALARM, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                    == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
        } catch (Throwable ignored) {
        }
        List<Uri> tries = new ArrayList<>();
        if (sound != null && sound.length() > 0 && !"-".equals(sound)) tries.add(Uri.parse(sound));
        for (int type : new int[]{RingtoneManager.TYPE_ALARM, RingtoneManager.TYPE_RINGTONE, RingtoneManager.TYPE_NOTIFICATION}) {
            try {
                Uri u = RingtoneManager.getActualDefaultRingtoneUri(this, type);
                if (u == null) u = RingtoneManager.getDefaultUri(type);
                if (u != null) tries.add(u);
            } catch (Throwable ignored) {
            }
        }
        for (Uri u : tries) {
            MediaPlayer mp = new MediaPlayer();
            try {
                if (Build.VERSION.SDK_INT >= 21) {
                    mp.setAudioAttributes(new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ALARM)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build());
                } else {
                    mp.setAudioStreamType(AudioManager.STREAM_ALARM);
                }
                mp.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK);
                mp.setDataSource(this, u);
                mp.setLooping(true);
                mp.prepare();
                volume = Prefs.gradual(this) ? 0.1f : 1f;
                mp.setVolume(volume, volume);
                mp.start();
                player = mp;
                if (volume < 1f) main.postDelayed(ramp, 1500);
                return;
            } catch (Throwable t) {
                Files.log("צליל " + u + " נכשל: " + t);
                try { mp.release(); } catch (Throwable ignored) { }
            }
        }
        // אין שום צליל שעובד - צפצוף
        try {
            tone = new ToneGenerator(AudioManager.STREAM_ALARM, 100);
            beepLoop();
        } catch (Throwable t) {
            Files.log("צפצוף נכשל: " + t);
        }
    }

    private void rampStep() {
        if (player == null) return;
        volume = Math.min(1f, volume + 0.05f);
        try {
            player.setVolume(volume, volume);
        } catch (Throwable ignored) {
        }
        if (volume < 1f) main.postDelayed(ramp, 1500);
    }

    private void beepLoop() {
        if (tone == null) return;
        try {
            tone.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 1200);
        } catch (Throwable ignored) {
        }
        main.postDelayed(beep, 2000);
    }

    @SuppressWarnings("deprecation")
    private void startVibrate() {
        try {
            vibrator = (Vibrator) getSystemService(VIBRATOR_SERVICE);
            if (vibrator == null || !vibrator.hasVibrator()) return;
            long[] pattern = {0, 700, 600};
            if (Build.VERSION.SDK_INT >= 26) {
                AudioAttributes attrs = new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build();
                vibrator.vibrate(android.os.VibrationEffect.createWaveform(pattern, 0), attrs);
            } else if (Build.VERSION.SDK_INT >= 21) {
                AudioAttributes attrs = new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build();
                vibrator.vibrate(pattern, 0, attrs);
            } else {
                vibrator.vibrate(pattern, 0);
            }
        } catch (Throwable t) {
            Files.log("רטט נכשל: " + t);
        }
    }

    @SuppressWarnings("deprecation")
    private void stopRinging() {
        main.removeCallbacks(timeout);
        main.removeCallbacks(beep);
        main.removeCallbacks(ramp);
        if (player != null) {
            try {
                player.stop();
            } catch (Throwable ignored) {
            }
            try {
                player.release();
            } catch (Throwable ignored) {
            }
            player = null;
        }
        if (tone != null) {
            try {
                tone.release();
            } catch (Throwable ignored) {
            }
            tone = null;
        }
        if (vibrator != null) {
            try {
                vibrator.cancel();
            } catch (Throwable ignored) {
            }
            vibrator = null;
        }
        if (focus) {
            try {
                ((AudioManager) getSystemService(AUDIO_SERVICE)).abandonAudioFocus(null);
            } catch (Throwable ignored) {
            }
            focus = false;
        }
    }

    @SuppressWarnings("deprecation")
    private void stopAll() {
        stopRinging();
        if (Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_REMOVE);
        else stopForeground(true);
        stopSelf();
    }
}
