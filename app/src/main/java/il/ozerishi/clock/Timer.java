package il.ozerishi.clock;

/** טיימר. מחלקה טהורה; השמירה ב-Store. */
final class Timer {
    static final int RUNNING = 1, PAUSED = 2, FIRED = 3;

    int id;
    String label = "";
    /** משך מלא (מילישניות). */
    long length;
    /** RUNNING: מתי מסתיים (זמן קיר). */
    long endAt;
    /** PAUSED: כמה נשאר. */
    long remaining;
    int state = RUNNING;
    long created;

    Timer copy() {
        Timer t = new Timer();
        t.id = id;
        t.label = label;
        t.length = length;
        t.endAt = endAt;
        t.remaining = remaining;
        t.state = state;
        t.created = created;
        return t;
    }

    /** כמה נשאר עכשיו (מילישניות, לא שלילי). */
    long left(long now) {
        if (state == RUNNING) return Math.max(0, endAt - now);
        if (state == PAUSED) return remaining;
        return 0;
    }
}
