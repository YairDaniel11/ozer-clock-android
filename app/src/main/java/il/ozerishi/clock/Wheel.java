package il.ozerishi.clock;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;

/**
 * גלגל בחירת מספר (שעות/דקות), מצויר ידנית. מחליף את NumberPicker, שהתנהג רע במכשירי מקשים עם מסך מגע
 * (קפץ בין הגלגלים ואז הפסיק להגיב).
 * מגע: גוררים למעלה/למטה (עם המשכיות), נוגעים בשורה העליונה/התחתונה לצעד אחד.
 * מקשים: חץ למעלה/למטה = צעד, ספרות = הקלדה, אישור = Enter, חץ לצד = מעבר ליעד שהוגדר (או לשכן).
 * הגלגל לא מעביר מיקוד בעצמו אחרי גלילה - המיקוד נשאר עליו.
 */
final class Wheel extends View {
    private final Ui ui;
    private final int min, max, rowH, slop;
    private int value;
    private float drag; // פיקסלים; חיובי = התוכן זז למעלה (הערך הבא מתקרב למרכז)
    private float downY, lastY;
    private boolean moved;
    private VelocityTracker vt;
    private float flingV;
    private boolean flinging;
    private int typed = -1;
    private long typedAt;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();

    /** יעדי מיקוד לחצים שמאלה/ימינה (פיזי, לא תלוי בכיוון הטקסט). */
    View leftTarget, rightTarget;
    Runnable onEnter, onFilled;

    private final Runnable flingStep = new Runnable() {
        @Override public void run() {
            if (!flinging) return;
            scrollBy(flingV * 0.016f);
            flingV *= 0.93f;
            if (Math.abs(flingV) < 40) {
                flinging = false;
                snap();
                return;
            }
            postDelayed(this, 16);
        }
    };

    Wheel(Context c, Ui ui, int min, int max, int value) {
        super(c);
        this.ui = ui;
        this.min = min;
        this.max = max;
        this.value = Math.max(min, Math.min(max, value));
        rowH = ui.dp(40);
        slop = ViewConfiguration.get(c).getScaledTouchSlop();
        setFocusable(true);
        setFocusableInTouchMode(true);
        setClickable(true);
        setContentDescription(String.valueOf(this.value));
    }

    /** הערך השתנה: ציור מחדש, ותיאור מעודכן לקורא המסך (TalkBack). */
    private void changed() {
        setContentDescription(String.valueOf(value));
        invalidate();
    }

    int getValue() {
        return value;
    }

    void setValue(int v) {
        value = Math.max(min, Math.min(max, v));
        changed();
    }

    private int wrap(int v) {
        int n = max - min + 1;
        return min + (((v - min) % n) + n) % n;
    }

    private void step(int dir) {
        value = wrap(value + dir);
        changed();
    }

    @Override protected void onMeasure(int w, int h) {
        setMeasuredDimension(ui.dp(84), rowH * 3);
    }

    @Override protected void onFocusChanged(boolean gained, int dir, android.graphics.Rect prev) {
        super.onFocusChanged(gained, dir, prev);
        typed = -1;
        invalidate();
    }

    private static int withAlpha(int color, int a) {
        return (color & 0x00FFFFFF) | (Math.max(0, Math.min(255, a)) << 24);
    }

    @Override protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        float cy = h / 2f;
        boolean f = isFocused();
        // פס הבחירה באמצע
        rect.set(ui.dp(4), cy - rowH / 2f + ui.dp(2), w - ui.dp(4), cy + rowH / 2f - ui.dp(2));
        p.setStyle(Paint.Style.FILL);
        p.setColor(f ? ui.primaryContainer : withAlpha(ui.onSurface, 0x14));
        c.drawRoundRect(rect, ui.dp(12), ui.dp(12), p);
        if (f) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(ui.dp(3));
            p.setColor(ui.ring);
            c.drawRoundRect(rect, ui.dp(12), ui.dp(12), p);
        }
        p.setStyle(Paint.Style.FILL);
        p.setTextAlign(Paint.Align.CENTER);
        for (int k = -2; k <= 2; k++) {
            float y = cy + k * rowH - drag;
            float d = Math.min(2f, Math.abs(y - cy) / rowH);
            float sp = 27 - 7 * Math.min(1f, d);
            p.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp * ui.scale, getResources().getDisplayMetrics()));
            p.setTypeface(d < 0.5f ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            int col = d < 0.5f ? (f ? ui.onPrimaryContainer : ui.onSurface) : ui.onSurfaceVariant;
            p.setColor(withAlpha(col, (int) (255 * (1f - 0.4f * d))));
            Paint.FontMetrics fm = p.getFontMetrics();
            String s = String.format(java.util.Locale.ROOT, "%02d", wrap(value + k));
            c.drawText(s, w / 2f, y - (fm.ascent + fm.descent) / 2f, p);
        }
    }

    // ---------- מגע ----------

    private void scrollBy(float dy) {
        drag += dy;
        while (drag >= rowH) {
            value = wrap(value + 1);
            drag -= rowH;
        }
        while (drag <= -rowH) {
            value = wrap(value - 1);
            drag += rowH;
        }
        invalidate();
    }

    private void snap() {
        if (drag > rowH / 2f) value = wrap(value + 1);
        else if (drag < -rowH / 2f) value = wrap(value - 1);
        drag = 0;
        changed();
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        switch (e.getAction()) {
            case MotionEvent.ACTION_DOWN:
                flinging = false;
                removeCallbacks(flingStep);
                snap();
                requestFocus();
                downY = lastY = e.getY();
                moved = false;
                if (vt != null) vt.recycle();
                vt = VelocityTracker.obtain();
                vt.addMovement(e);
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                return true;
            case MotionEvent.ACTION_MOVE:
                if (vt != null) vt.addMovement(e);
                if (!moved && Math.abs(e.getY() - downY) > slop) {
                    moved = true;
                    lastY = e.getY();
                }
                if (moved) {
                    scrollBy(lastY - e.getY());
                    lastY = e.getY();
                }
                return true;
            case MotionEvent.ACTION_UP:
                if (vt != null) vt.addMovement(e);
                if (!moved) {
                    float y = e.getY(), cy = getHeight() / 2f;
                    if (y < cy - rowH / 2f) step(-1);
                    else if (y > cy + rowH / 2f) step(1);
                } else {
                    float v = 0;
                    if (vt != null) {
                        vt.computeCurrentVelocity(1000);
                        v = -vt.getYVelocity();
                    }
                    if (Math.abs(v) > ui.dp(300)) {
                        flingV = v;
                        flinging = true;
                        post(flingStep);
                    } else {
                        snap();
                    }
                }
                if (vt != null) {
                    vt.recycle();
                    vt = null;
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                if (vt != null) {
                    vt.recycle();
                    vt = null;
                }
                snap();
                return true;
            default:
                return true;
        }
    }

    // ---------- מקשים ----------

    @Override public boolean onKeyDown(int code, KeyEvent ev) {
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_UP:
                step(-1);
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                step(1);
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT:
                if (leftTarget != null) {
                    leftTarget.requestFocus();
                    return true;
                }
                return super.onKeyDown(code, ev);
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (rightTarget != null) {
                    rightTarget.requestFocus();
                    return true;
                }
                return super.onKeyDown(code, ev);
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_DPAD_CENTER:
                if (onEnter != null) onEnter.run();
                return true;
            default:
                break;
        }
        if (code >= KeyEvent.KEYCODE_0 && code <= KeyEvent.KEYCODE_9) {
            int d = code - KeyEvent.KEYCODE_0;
            long now = SystemClock.uptimeMillis();
            int cur = typed >= 0 && now - typedAt < 1500 ? typed : -1;
            int nv = cur >= 0 ? cur * 10 + d : d;
            if (nv > max) nv = d;
            if (nv > max) return true;
            typed = nv;
            typedAt = now;
            setValue(nv);
            if (nv * 10 > max) {
                typed = -1;
                if (onFilled != null) onFilled.run();
            }
            return true;
        }
        return super.onKeyDown(code, ev);
    }
}
