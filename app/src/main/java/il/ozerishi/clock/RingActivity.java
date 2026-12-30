package il.ozerishi.clock;

import android.app.Activity;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Calendar;

/**
 * מסך הצלצול: עולה גם על מסך נעול ומדליק את המסך. שעה גדולה, תווית, תאריך עברי, ושני כפתורים.
 * מקשים: ✱, ספרות ומקשי עוצמה = נודניק (בטיימר: עוד דקה); # ומקש ימני עליון (חזור) = כיבוי, כמו בשעון
 * המקורי של ה-Qin; לחיצה ארוכה על # = כיבוי לכל היום (בשעון); אישור = הכפתור הממוקד. המיקוד ההתחלתי על כיבוי או על נודניק, לפי ההגדרה (Prefs.ringKey).
 */
public final class RingActivity extends Activity implements RingService.Listener {

    private Ui ui;
    private TextView clock, title, sub, date;
    private TextView snoozeBtn, dismissBtn, dayBtn, keys;
    /** לחיצה ארוכה על # כבר טופלה - לא לכבות שוב כשהמקש משתחרר. */
    private boolean poundLong;
    /** הצלצול שכבר מוצג - כדי לא להחזיר את המיקוד לברירת המחדל אחרי שהמשתמש עבר לכפתור אחר. */
    private RingService.Item shown;
    /** יש בטלפון מקש אישור. */
    private boolean okKey;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            updateClock();
            main.postDelayed(this, 1000);
        }
    };

    @SuppressWarnings("deprecation")
    @Override protected void onCreate(Bundle b) {
        Ui.applyTheme(this);
        super.onCreate(b);
        Files.initLog(this);
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true);
            setTurnScreenOn(true);
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
                | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                | WindowManager.LayoutParams.FLAG_ALLOW_LOCK_WHILE_SCREEN_ON
                | WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD);
        build();
    }

    private void build() {
        ui = new Ui(this);
        ui.styleWindow(this);
        LinearLayout root = ui.column();
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(ui.dp(20), ui.dp(24), ui.dp(20), ui.dp(16));

        clock = ui.text("", 64, ui.onSurface, true);
        clock.setGravity(Gravity.CENTER);
        clock.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        root.addView(clock, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        date = ui.text("", 15, ui.onSurfaceVariant, false);
        date.setGravity(Gravity.CENTER);
        root.addView(date, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        title = ui.text("", 26, ui.primary, true);
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, ui.dp(24), 0, ui.dp(4));
        root.addView(title, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        sub = ui.text("", 16, ui.onSurfaceVariant, false);
        sub.setGravity(Gravity.CENTER);
        root.addView(sub, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        View spacer = new View(this);
        root.addView(spacer, Ui.lp(1, 0, 1f));

        snoozeBtn = ui.tonal("נודניק");
        snoozeBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20 * ui.scale);
        snoozeBtn.setMinHeight(ui.dp(64));
        snoozeBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { snooze(); }
        });
        root.addView(snoozeBtn, ui.margins(Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT), 0, 0, 0, 12));

        dismissBtn = ui.filled("כיבוי");
        dismissBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20 * ui.scale);
        dismissBtn.setMinHeight(ui.dp(64));
        dismissBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { dismiss(); }
        });
        root.addView(dismissBtn, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // כיבוי של השעון הזה ושל כל השעונים שעוד נשארו היום (קמתי - לא צריך את השאר). מחר כרגיל.
        dayBtn = ui.tonal("כיבוי לכל היום");
        dayBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16 * ui.scale);
        dayBtn.setMinHeight(ui.dp(48));
        dayBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { dismissDay(); }
        });
        root.addView(dayBtn, ui.margins(Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT), 0, 12, 0, 0));

        keys = ui.text("✱ / ספרה / עוצמה = נודניק   ·   # / ימני = כיבוי", 13, ui.onSurfaceVariant, false);
        keys.setGravity(Gravity.CENTER);
        keys.setPadding(0, ui.dp(12), 0, 0);
        root.addView(keys, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // במסך קטן או בטקסט גדול - גלילה, כדי שהכפתורים לא ייחתכו
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.setFillViewport(true);
        if (Build.VERSION.SDK_INT >= 35) sv.setFitsSystemWindows(true);
        sv.addView(root);
        setContentView(sv);
        okKey = KeyCharacterMap.deviceHasKey(KeyEvent.KEYCODE_DPAD_CENTER) || KeyCharacterMap.deviceHasKey(KeyEvent.KEYCODE_ENTER);
    }

    /** מסמן את כפתור ברירת המחדל: צבע מלא, ואליו נכנס המיקוד. */
    private void setDefault(TextView def, TextView other) {
        paint(def, ui.filled(""));
        paint(other, ui.tonal(""));
        focusInTouchMode(other, false);
        // בטלפון עם מקשים וגם מסך מגע: אחרי נגיעה במסך אין מיקוד, והלחיצה הראשונה על אישור רק מחזירה אותו
        // (לכפתור העליון). כאן המיקוד נשאר על ברירת המחדל גם אז, והלחיצה הראשונה כבר פועלת.
        focusInTouchMode(def, okKey);
        def.requestFocus();
    }

    private static void paint(TextView b, TextView like) {
        b.setBackgroundDrawable(like.getBackground());
        b.setTextColor(like.getTextColors());
    }

    private static void focusInTouchMode(TextView b, boolean on) {
        if (!on) {
            b.setFocusableInTouchMode(false);
            b.setOnTouchListener(null);
            return;
        }
        b.setFocusableInTouchMode(true);
        // בלי זה נגיעה בכפתור שאינו ממוקד רק ממקדת אותו, וצריך לגעת פעמיים
        b.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View v, MotionEvent e) {
                if (e.getAction() == MotionEvent.ACTION_DOWN) v.requestFocus();
                return false;
            }
        });
    }

    @Override protected void onResume() {
        super.onResume();
        RingService.setListener(this);
        onRingChanged();
        main.post(tick);
    }

    @Override protected void onPause() {
        super.onPause();
        main.removeCallbacks(tick);
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        if (!isChangingConfigurations()) RingService.setListener(null);
    }

    @Override public void onRingChanged() {
        RingService.Item it = RingService.current();
        if (it == null) {
            finish();
            return;
        }
        title.setText(it.title);
        sub.setText(!it.timer && it.repeatsLeft > 0
                ? it.text + "\nאם לא תענה, יחזור עוד " + Prefs.timesName(it.repeatsLeft) : it.text);
        dayBtn.setVisibility(it.timer ? View.GONE : View.VISIBLE);
        boolean canSnooze = it.timer || it.snooze > 0;
        if (it.timer) {
            snoozeBtn.setText("עוד דקה");
            dismissBtn.setText("עצירה");
            keys.setText("✱ / ספרה / עוצמה = עוד דקה   ·   # / ימני = עצירה");
        } else {
            snoozeBtn.setText(it.snooze > 0 ? "נודניק " + Prefs.snoozeName(it.snooze) : "אין נודניק");
            dismissBtn.setText("כיבוי");
            keys.setText((it.snooze > 0 ? "✱ / ספרה / עוצמה = נודניק   ·   " : "") + "# / ימני = כיבוי   ·   # ארוך = לכל היום");
        }
        // גם כשבא בתור טיימר אחרי שעון בלי נודניק - הכפתור חוזר לפעול
        snoozeBtn.setEnabled(canSnooze);
        snoozeBtn.setFocusable(canSnooze);
        // אותו צלצול: המיקוד נשאר איפה שהמשתמש שם אותו. צלצול חדש: על ברירת המחדל שבהגדרות, אלא אם
        // ברירת המחדל היא כיבוי והמשתמש עבר בעצמו לנודניק (כמה שעונים בתור)
        boolean onSnooze = Ring.startOnSnooze(Prefs.ringKey(this), it.timer, it.snooze);
        boolean keep = it == shown ? snoozeBtn.isFocused() || dismissBtn.isFocused()
                : Prefs.ringKey(this) == Ring.KEY_DISMISS && canSnooze && snoozeBtn.isFocused();
        TextView focused = snoozeBtn.isFocused() ? snoozeBtn : dismissBtn;
        if (it != shown) setDefault(onSnooze ? snoozeBtn : dismissBtn, onSnooze ? dismissBtn : snoozeBtn);
        shown = it;
        if (keep) focused.requestFocus();
        else (onSnooze ? snoozeBtn : dismissBtn).requestFocus();
        updateClock();
    }

    private void updateClock() {
        Calendar c = Calendar.getInstance();
        clock.setText(Schedule.hm(c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE)));
        int dow = c.get(Calendar.DAY_OF_WEEK);
        date.setText((dow == Calendar.SATURDAY ? "שבת" : "יום " + Schedule.DAY_NAMES[dow - 1]) + ", " + HebDate.of(c));
    }

    private void snooze() {
        RingService.Item it = RingService.current();
        if (it == null) {
            finish();
            return;
        }
        if (!it.timer && it.snooze <= 0) return;
        RingService.snoozeCurrent(getApplicationContext());
    }

    private void dismiss() {
        RingService.dismissCurrent(getApplicationContext());
    }

    /** כיבוי לכל היום. בטיימר - עצירה רגילה. */
    private void dismissDay() {
        RingService.Item it = RingService.current();
        if (it == null || it.timer) {
            dismiss();
            return;
        }
        Toast.makeText(this, "השעונים של היום כובו. מחר כרגיל.", Toast.LENGTH_LONG).show();
        RingService.dismissDay(getApplicationContext());
    }

    @Override public boolean onKeyDown(int code, KeyEvent e) {
        switch (code) {
            case KeyEvent.KEYCODE_STAR:
            case KeyEvent.KEYCODE_VOLUME_UP:
            case KeyEvent.KEYCODE_VOLUME_DOWN:
            case KeyEvent.KEYCODE_CAMERA:
                snooze();
                return true;
            case KeyEvent.KEYCODE_POUND:
                // הכיבוי בשחרור המקש, כדי להבחין בלחיצה ארוכה (כיבוי לכל היום)
                if (e.getRepeatCount() == 0) {
                    poundLong = false;
                    e.startTracking();
                }
                return true;
            case KeyEvent.KEYCODE_BACK:
                // מקש ימני עליון ב-Qin = חזור: מכבה, כמו בשעון המקורי של שיאומי
                dismiss();
                return true;
            default:
                if (code >= KeyEvent.KEYCODE_0 && code <= KeyEvent.KEYCODE_9) {
                    snooze();
                    return true;
                }
                return super.onKeyDown(code, e);
        }
    }

    @Override public boolean onKeyLongPress(int code, KeyEvent e) {
        if (code == KeyEvent.KEYCODE_POUND) {
            poundLong = true;
            dismissDay();
            return true;
        }
        return super.onKeyLongPress(code, e);
    }

    @Override public boolean onKeyUp(int code, KeyEvent e) {
        if (code == KeyEvent.KEYCODE_POUND) {
            if (!poundLong && !e.isCanceled()) dismiss();
            poundLong = false;
            return true;
        }
        // לא לתת למקשי העוצמה לשנות עוצמה אחרי שהשתמשנו בהם לנודניק
        if (code == KeyEvent.KEYCODE_VOLUME_UP || code == KeyEvent.KEYCODE_VOLUME_DOWN) return true;
        return super.onKeyUp(code, e);
    }
}
