package il.ozerishi.clock;

import android.app.Activity;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Calendar;

/**
 * מסך הצלצול: עולה גם על מסך נעול ומדליק את המסך. שעה גדולה, תווית, תאריך עברי, ושני כפתורים.
 * מקשים: ✱, ספרות ומקשי עוצמה = נודניק (בטיימר: עוד דקה); # ומקש ימני עליון (חזור) = כיבוי, כמו בשעון
 * המקורי של ה-Qin; אישור = הכפתור הממוקד. המיקוד ההתחלתי על כיבוי.
 */
public final class RingActivity extends Activity implements RingService.Listener {

    private Ui ui;
    private TextView clock, title, sub, date;
    private TextView snoozeBtn, dismissBtn, keys;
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
        dismissBtn.requestFocus();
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
        sub.setText(it.text);
        boolean canSnooze = it.timer || it.snooze > 0;
        if (it.timer) {
            snoozeBtn.setText("עוד דקה");
            dismissBtn.setText("עצירה");
            keys.setText("✱ / ספרה / עוצמה = עוד דקה   ·   # / ימני = עצירה");
        } else {
            snoozeBtn.setText(it.snooze > 0 ? "נודניק " + it.snooze + " דקות" : "אין נודניק");
            dismissBtn.setText("כיבוי");
            keys.setText(it.snooze > 0 ? "✱ / ספרה / עוצמה = נודניק   ·   # / ימני = כיבוי" : "# / ימני = כיבוי");
        }
        // גם כשבא בתור טיימר אחרי שעון בלי נודניק - הכפתור חוזר לפעול
        snoozeBtn.setEnabled(canSnooze);
        snoozeBtn.setFocusable(canSnooze);
        // המיקוד על כיבוי, אלא אם המשתמש עבר בעצמו לנודניק
        if (!canSnooze || !snoozeBtn.isFocused()) dismissBtn.requestFocus();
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

    @Override public boolean onKeyDown(int code, KeyEvent e) {
        switch (code) {
            case KeyEvent.KEYCODE_STAR:
            case KeyEvent.KEYCODE_VOLUME_UP:
            case KeyEvent.KEYCODE_VOLUME_DOWN:
            case KeyEvent.KEYCODE_CAMERA:
                snooze();
                return true;
            case KeyEvent.KEYCODE_POUND:
                dismiss();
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

    @Override public boolean onKeyUp(int code, KeyEvent e) {
        // לא לתת למקשי העוצמה לשנות עוצמה אחרי שהשתמשנו בהם לנודניק
        if (code == KeyEvent.KEYCODE_VOLUME_UP || code == KeyEvent.KEYCODE_VOLUME_DOWN) return true;
        return super.onKeyUp(code, e);
    }
}
