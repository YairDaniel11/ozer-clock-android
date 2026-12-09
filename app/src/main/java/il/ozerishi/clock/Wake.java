package il.ozerishi.clock;

import android.content.Context;
import android.os.PowerManager;

/** wakelock מהרגע שההתראה מגיעה ועד שהצלצול מתחיל (אחרי onReceive ה-CPU יכול להירדם לפני שהשירות עולה). */
final class Wake {
    private Wake() { }

    private static PowerManager.WakeLock lock;

    static synchronized void acquire(Context c, long ms) {
        try {
            if (lock == null) {
                PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
                lock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ozerclock:ring");
                lock.setReferenceCounted(false);
            }
            lock.acquire(ms);
        } catch (Throwable t) {
            Files.log("wakelock: " + t);
        }
    }

    static synchronized void release() {
        try {
            if (lock != null && lock.isHeld()) lock.release();
        } catch (Throwable ignored) {
        }
    }
}
