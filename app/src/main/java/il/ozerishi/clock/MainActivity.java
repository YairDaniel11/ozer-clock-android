package il.ozerishi.clock;

import android.Manifest;
import android.app.Activity;
import android.app.NotificationManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * המסך הראשי: לשונית שעונים ולשונית טיימרים. נבנה בקוד, RTL, עם מקשים:
 * ✱ = חדש, # = הגדרות, תפריט = פעולות, 0 = הפעלה/כיבוי (או השהיה של טיימר), 1/2 = לשוניות,
 * לחיצה ארוכה = בחירה מרובה (חזור יוצא ממנה).
 */
public final class MainActivity extends Activity implements Clock.Listener {

    static final String EXTRA_TAB = "tab";
    /** נפתח מהתראת "שעונים שפוספסו" - מציגים את הרשימה. */
    static final String EXTRA_MISSED = "missedSeen";
    private static final int REQ_PERMS = 1;

    private Ui ui;
    private String looks;
    private int tab;
    private LinearLayout content;
    private TextView tabAlarms, tabTimers, hints, addBtn;
    private boolean selecting;
    private final Set<Integer> selected = new HashSet<>();
    private final Map<Integer, TextView> timerViews = new HashMap<>();
    private int focusId = -1;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            tickTimers();
            main.postDelayed(this, 1000);
        }
    };

    @Override protected void onCreate(Bundle b) {
        Ui.applyTheme(this);
        super.onCreate(b);
        Files.initLog(this);
        tab = getIntent().getIntExtra(EXTRA_TAB, 0);
        if (b == null && tab == 0) focusId = openingFocus();
        build();
        firstRun();
        // לא בבנייה מחדש של המסך, ולא בחזרה מרשימת האפליקציות האחרונות (שם ה-Intent הישן נשלח שוב)
        if (b == null && getIntent().getBooleanExtra(EXTRA_MISSED, false)
                && (getIntent().getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) == 0) missed();
        Updater.autoCheck(this, ui);
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        if (i.hasExtra(EXTRA_TAB)) {
            tab = i.getIntExtra(EXTRA_TAB, 0);
            selecting = false;
            refresh();
        }
        if (i.getBooleanExtra(EXTRA_MISSED, false)) missed();
    }

    @Override protected void onResume() {
        super.onResume();
        if (!Prefs.looksKey(this).equals(looks)) {
            build();
        }
        Clock.listen(this);
        Scheduler.update(this);
        refresh();
        main.post(tick);
    }

    @Override protected void onPause() {
        super.onPause();
        Clock.unlisten(this);
        main.removeCallbacks(tick);
    }

    @Override public void onClockChanged() {
        refresh();
    }

    // ---------- בנייה ----------

    private void build() {
        looks = Prefs.looksKey(this);
        ui = new Ui(this);
        ui.styleWindow(this);
        LinearLayout root = ui.column();
        if (Build.VERSION.SDK_INT >= 35) root.setFitsSystemWindows(true);

        LinearLayout top = ui.row();
        top.setPadding(ui.dp(12), ui.dp(8), ui.dp(8), ui.dp(4));
        tabAlarms = ui.chip("שעונים");
        tabTimers = ui.chip("טיימרים");
        tabAlarms.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { setTab(0); }
        });
        tabTimers.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { setTab(1); }
        });
        top.addView(tabAlarms, ui.margins(Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f), 4, 0, 4, 0));
        top.addView(tabTimers, ui.margins(Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f), 4, 0, 4, 0));
        android.widget.ImageView more = ui.icon(R.drawable.ic_more, "תפריט", 0, ui.onSurfaceVariant, 44);
        more.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { menu(); }
        });
        top.addView(more);
        root.addView(top, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        content = ui.column();
        content.setPadding(ui.dp(12), ui.dp(4), ui.dp(12), ui.dp(12));
        sv.addView(content);
        root.addView(sv, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        addBtn = ui.filled("+ שעון חדש");
        addBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { add(); }
        });
        root.addView(addBtn, ui.margins(Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT), 12, 4, 12, 4));

        hints = ui.text("", 12, ui.onSurfaceVariant, false);
        hints.setGravity(Gravity.CENTER);
        hints.setPadding(ui.dp(8), ui.dp(2), ui.dp(8), ui.dp(6));
        root.addView(hints, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(root);
    }

    private void setTab(int t) {
        if (tab == t) return;
        tab = t;
        selecting = false;
        selected.clear();
        focusId = -1;
        refresh();
    }

    private void refresh() {
        if (content == null) return;
        View f = getCurrentFocus();
        if (f != null && f.getTag() instanceof Integer) focusId = (Integer) f.getTag();
        boolean tabFocused = f == tabAlarms || f == tabTimers;
        // מיקום השורה הממוקדת (לפני הבנייה מחדש): אם היא נמחקה - המיקוד עובר לשכנה ולא לכפתור ההוספה
        boolean onChip = false;
        int rowIndex = -1;
        if (f != null && f.getParent() == content) {
            rowIndex = content.indexOfChild(f);
        } else if (f != null && f.getParent() instanceof View && ((View) f.getParent()).getParent() == content) {
            onChip = true;
            rowIndex = content.indexOfChild((View) f.getParent());
        }
        tabAlarms.setSelected(tab == 0);
        tabTimers.setSelected(tab == 1);
        tabAlarms.setTextColor(tab == 0 ? ui.primary : ui.onSurfaceVariant);
        tabTimers.setTextColor(tab == 1 ? ui.primary : ui.onSurfaceVariant);
        content.removeAllViews();
        timerViews.clear();
        View restore;
        if (tab == 0) restore = alarmsView();
        else restore = timersView();
        if (selecting) {
            addBtn.setText("מחיקת הנבחרים (" + selected.size() + ")");
        } else {
            addBtn.setText(tab == 0 ? "+ שעון חדש" : "+ טיימר חדש");
        }
        if (Prefs.hideKeyHints(this)) {
            hints.setVisibility(View.GONE);
        } else {
            hints.setVisibility(View.VISIBLE);
            hints.setText(selecting ? "אישור = סימון · תפריט = פעולות · חזור = יציאה מבחירה"
                    : tab == 0 ? "✱ חדש · 0 הפעלה/כיבוי · תפריט = פעולות · # הגדרות · 1/2 לשוניות"
                    : "✱ חדש · אישור/0 השהיה/המשך · תפריט = פעולות · # הגדרות");
        }
        if (tabFocused) return;
        boolean same = restore != null;
        if (restore == null && rowIndex >= 0) restore = nearestRow(rowIndex);
        if (restore != null) {
            // אחרי לחיצה על "פעיל/כבוי" - המיקוד נשאר על הכפתור ולא קופץ לשורה. אם הפריט נמחק (למשל
            // טיימר שבוטל) - המיקוד על השורה השכנה עצמה, כדי שאישור נוסף לא יבטל גם אותה
            if (same && onChip && restore instanceof ViewGroup && ((ViewGroup) restore).getChildCount() > 1) {
                View chip = ((ViewGroup) restore).getChildAt(((ViewGroup) restore).getChildCount() - 1);
                if (chip.isFocusable()) restore = chip;
            }
            restore.requestFocus();
        } else if (f == null || f.getParent() == null) {
            addBtn.requestFocus();
        }
    }

    /** השורה הקרובה ביותר למקום שבו הייתה שורה (קודם הבאה במקומה, אחרת הקודמת), או null. */
    private View nearestRow(int index) {
        int n = content.getChildCount();
        for (int i = Math.max(0, Math.min(index, n - 1)); i < n; i++) {
            View v = content.getChildAt(i);
            if (v.getTag() instanceof Integer && v.isFocusable()) return v;
        }
        for (int i = Math.min(index, n) - 1; i >= 0; i--) {
            View v = content.getChildAt(i);
            if (v.getTag() instanceof Integer && v.isFocusable()) return v;
        }
        return null;
    }

    // ---------- שעונים ----------

    private View alarmsView() {
        permissionCards();
        long now = System.currentTimeMillis();
        long[] next = Clock.next(this);
        TextView head = ui.text(next == null ? "אין שעונים פעילים"
                : "השעון הבא: " + Schedule.when(next[0], now) + " · " + Schedule.until(next[0], now), 14, ui.onSurfaceVariant, false);
        head.setPadding(ui.dp(8), ui.dp(4), ui.dp(8), ui.dp(8));
        content.addView(head);
        List<Alarm> list = Store.get(this).alarms();
        if (list.isEmpty()) {
            TextView empty = ui.text("עדיין אין שעונים. לחץ ✱ או \"שעון חדש\".", 16, ui.onSurfaceVariant, false);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(ui.dp(16), ui.dp(32), ui.dp(16), ui.dp(16));
            content.addView(empty);
            return null;
        }
        View restore = null;
        for (final Alarm a : list) {
            View row = alarmRow(a, now);
            if (a.id == focusId) restore = row;
        }
        return restore;
    }

    private View alarmRow(final Alarm a, long now) {
        LinearLayout row = ui.row();
        row.setFocusable(true);
        row.setClickable(true);
        row.setLongClickable(true);
        row.setTag(a.id);
        boolean sel = selected.contains(a.id);
        row.setBackgroundDrawable(ui.states(sel ? ui.primaryContainer : ui.surfaceContainer, ui.onSurface, 20));
        row.setPadding(ui.dp(16), ui.dp(10), ui.dp(12), ui.dp(10));

        LinearLayout col = ui.column();
        int fg = a.enabled || a.snoozeUntil > now ? ui.onSurface : ui.onSurfaceVariant;
        String time = Schedule.hm(a.hour, a.minute);
        TextView t = ui.text(time, 30, fg, true);
        col.addView(t);
        StringBuilder info = new StringBuilder();
        if (a.label.length() > 0) info.append(a.label).append(" · ");
        if (a.zman >= 0) info.append(Schedule.zmanText(a.zman, a.offset)).append(" · ");
        info.append(Schedule.daysText(a));
        col.addView(ui.text(info.toString(), 14, ui.onSurfaceVariant, false));
        String status;
        if (a.snoozeUntil > now) {
            status = "נודניק עד " + Schedule.hm(a.snoozeUntil);
            if (Ring.autoSnooze(a.repeatsLeft, a.snooze, a.silence)) status += " · עוד " + Prefs.timesName(a.repeatsLeft) + " אם לא תענה";
        }
        else if (!a.enabled) status = "כבוי";
        else if (a.nextAt > 0) status = Schedule.when(a.nextAt, now) + " · " + Schedule.until(a.nextAt, now);
        else status = "לא יצלצל (אין יום מתאים)";
        if (a.enabled && a.skip > now) status += " · מדלג על " + Schedule.when(a.skip, now);
        col.addView(ui.text(status, 13, a.enabled ? ui.primary : ui.onSurfaceVariant, false));
        row.addView(col, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (selecting) {
            row.addView(selectMark(sel), Ui.lp(ui.dp(30), ui.dp(30)));
            row.setContentDescription(time + (sel ? ", נבחר" : ", לא נבחר"));
        } else {
            TextView sw = ui.chip(a.enabled ? "פעיל" : "כבוי");
            sw.setTag(a.id);
            sw.setTextColor(a.enabled ? ui.primary : ui.onSurfaceVariant);
            sw.setContentDescription(a.enabled ? "כבה את השעון" : "הפעל את השעון");
            sw.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { toggle(a.id); }
            });
            row.addView(sw, Ui.lp(ui.dp(72), ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        row.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (selecting) {
                    focusId = a.id;
                    if (!selected.remove(a.id)) selected.add(a.id);
                    // הסרת הסימון האחרון = יציאה ממצב בחירה (וכפתור "מחיקת הנבחרים" חוזר להיות "שעון חדש")
                    if (selected.isEmpty()) selecting = false;
                    refresh();
                } else {
                    edit(a.id);
                }
            }
        });
        row.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                focusId = a.id;
                if (!selecting) {
                    selecting = true;
                    selected.clear();
                }
                selected.add(a.id);
                refresh();
                return true;
            }
        });
        content.addView(row, ui.margins(Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT), 0, 0, 0, 8));
        return row;
    }

    /** סימון בחירה: עיגול ריק, או עיגול מלא בצבע הראשי עם ✓. */
    private View selectMark(boolean sel) {
        TextView m = new TextView(this);
        m.setGravity(Gravity.CENTER);
        m.setTextSize(17);
        m.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        g.setColor(sel ? ui.primary : 0);
        g.setStroke(ui.dp(2), sel ? ui.primary : ui.onSurfaceVariant);
        m.setBackgroundDrawable(g);
        if (sel) {
            m.setText("\u2713");
            m.setTextColor(ui.onPrimary);
        }
        m.setFocusable(false);
        m.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return m;
    }

    private void toggle(int id) {
        Alarm a = Store.get(this).alarm(id);
        if (a == null) return;
        focusId = id;
        Clock.setEnabled(this, id, !a.enabled);
        if (!a.enabled) toastNext(id);
    }

    private void toastNext(int id) {
        Alarm a = Store.get(this).alarm(id);
        if (a == null || a.nextAt == 0) return;
        Toast.makeText(this, "השעון יצלצל " + Schedule.until(a.nextAt, System.currentTimeMillis()), Toast.LENGTH_SHORT).show();
    }

    private void edit(int id) {
        startActivity(new Intent(this, EditActivity.class).putExtra(EditActivity.EXTRA_ID, id));
    }

    private void add() {
        if (selecting) {
            deleteSelected();
            return;
        }
        if (tab == 1) {
            newTimer();
            return;
        }
        Dialogs.time(ui, this, "שעון חדש - באיזו שעה?", nowMinutes(), new Dialogs.OnTime() {
            @Override public void onTime(int m) {
                startActivity(new Intent(MainActivity.this, EditActivity.class)
                        .putExtra(EditActivity.EXTRA_NEW, true).putExtra(EditActivity.EXTRA_MINUTES, m));
            }
        }, "לפי זמני היום", new Runnable() {
            @Override public void run() {
                startActivity(new Intent(MainActivity.this, EditActivity.class)
                        .putExtra(EditActivity.EXTRA_NEW, true).putExtra(EditActivity.EXTRA_ZMAN, true));
            }
        });
    }

    /** בפתיחת האפליקציה: השעון הקרוב שאמור לצלצל, ואם אין כזה - הראשון ברשימה (-1 = אין שעונים). */
    private int openingFocus() {
        long[] next = Clock.next(this);
        if (next != null) return (int) next[1];
        List<Alarm> list = Store.get(this).alarms();
        return list.isEmpty() ? -1 : list.get(0).id;
    }

    /** השעה עכשיו בדקות - נקודת ההתחלה של בחירת השעה בשעון חדש. */
    private static int nowMinutes() {
        java.util.Calendar c = java.util.Calendar.getInstance();
        return c.get(java.util.Calendar.HOUR_OF_DAY) * 60 + c.get(java.util.Calendar.MINUTE);
    }

    /** שעון מהיר: רק שעה, כל השאר לפי ברירות המחדל. */
    private void quickAdd() {
        Dialogs.time(ui, this, "שעון מהיר (ברירות המחדל)", nowMinutes(), new Dialogs.OnTime() {
            @Override public void onTime(int m) {
                int id = Clock.save(MainActivity.this, Clock.newAlarm(MainActivity.this, m / 60, m % 60));
                focusId = id;
                toastNext(id);
            }
        }, null, null);
    }

    private void deleteSelected() {
        if (selected.isEmpty()) {
            Toast.makeText(this, "לא נבחרו שעונים", Toast.LENGTH_SHORT).show();
            return;
        }
        final List<Integer> ids = new ArrayList<>(selected);
        ui.confirm("מחיקה", "למחוק " + (ids.size() == 1 ? "שעון אחד" : ids.size() + " שעונים") + "?", "מחיקה", "ביטול",
                new Runnable() {
                    @Override public void run() {
                        Clock.delete(MainActivity.this, ids);
                        selecting = false;
                        selected.clear();
                        refresh();
                    }
                }, null);
    }

    private void duplicate(int id) {
        Alarm a = Store.get(this).alarm(id);
        if (a == null) return;
        Alarm c = new Alarm();
        c.copySettings(a);
        c.enabled = a.enabled;
        focusId = Clock.save(this, c);
        Toast.makeText(this, "השעון שוכפל", Toast.LENGTH_SHORT).show();
    }

    private void confirmDelete(final int id) {
        Alarm a = Store.get(this).alarm(id);
        if (a == null) return;
        ui.confirm("מחיקה", "למחוק את השעון של " + Schedule.hm(a.hour, a.minute) + "?", "מחיקה", "ביטול",
                new Runnable() {
                    @Override public void run() {
                        List<Integer> ids = new ArrayList<>();
                        ids.add(id);
                        Clock.delete(MainActivity.this, ids);
                    }
                }, null);
    }

    // ---------- טיימרים ----------

    private View timersView() {
        List<Timer> list = Store.get(this).timers();
        long now = System.currentTimeMillis();
        if (list.isEmpty()) {
            TextView empty = ui.text("אין טיימרים. לחץ ✱ או \"טיימר חדש\".", 16, ui.onSurfaceVariant, false);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(ui.dp(16), ui.dp(32), ui.dp(16), ui.dp(16));
            content.addView(empty);
        }
        View restore = null;
        for (final Timer t : list) {
            LinearLayout row = ui.row();
            row.setFocusable(true);
            row.setClickable(true);
            row.setTag(t.id);
            row.setBackgroundDrawable(ui.states(ui.surfaceContainer, ui.onSurface, 20));
            row.setPadding(ui.dp(16), ui.dp(10), ui.dp(12), ui.dp(10));
            LinearLayout col = ui.column();
            TextView left = ui.text(Schedule.clock(t.left(now)), 30, t.state == Timer.RUNNING ? ui.onSurface : ui.onSurfaceVariant, true);
            col.addView(left);
            timerViews.put(t.id, left);
            String info = (t.label.length() > 0 ? t.label + " · " : "") + "טיימר של " + Schedule.clock(t.length)
                    + (t.state == Timer.PAUSED ? " · מושהה" : t.state == Timer.FIRED ? " · הסתיים" : " · מסתיים ב-" + Schedule.hm(t.endAt));
            col.addView(ui.text(info, 14, ui.onSurfaceVariant, false));
            row.addView(col, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            // כפתורים גלויים (גם למגע): השהיה/המשך מעל ביטול
            LinearLayout btns = ui.column();
            if (t.state == Timer.RUNNING || t.state == Timer.PAUSED) {
                TextView pause = ui.chip(t.state == Timer.RUNNING ? "השהיה" : "המשך");
                pause.setTag(t.id);
                pause.setContentDescription(t.state == Timer.RUNNING ? "השהה את הטיימר" : "המשך את הטיימר");
                pause.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { pauseResume(t.id); }
                });
                btns.addView(pause, ui.margins(Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT), 0, 0, 0, 6));
            }
            TextView cancel = ui.chip("ביטול");
            cancel.setTag(t.id);
            cancel.setContentDescription("בטל את הטיימר");
            cancel.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { Clock.cancelTimer(MainActivity.this, t.id); }
            });
            btns.addView(cancel, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            row.addView(btns, Ui.lp(ui.dp(72), ViewGroup.LayoutParams.WRAP_CONTENT));
            row.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { pauseResume(t.id); }
            });
            content.addView(row, ui.margins(Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT), 0, 0, 0, 8));
            if (t.id == focusId) restore = row;
        }
        return restore;
    }

    private void tickTimers() {
        if (tab != 1 || timerViews.isEmpty()) return;
        long now = System.currentTimeMillis();
        for (Timer t : Store.get(this).timers()) {
            TextView v = timerViews.get(t.id);
            if (v != null) v.setText(Schedule.clock(t.left(now)));
        }
    }

    private void pauseResume(int id) {
        focusId = id;
        Timer t = Store.get(this).timer(id);
        if (t == null) return;
        if (t.state == Timer.RUNNING) Clock.pauseTimer(this, id);
        else if (t.state == Timer.PAUSED) Clock.resumeTimer(this, id);
    }

    private void newTimer() {
        Dialogs.timer(ui, this, Prefs.lastTimer(this), new Dialogs.OnTimer() {
            @Override public void onTimer(int seconds, String label) {
                focusId = Clock.startTimer(MainActivity.this, seconds, label);
                if (tab != 1) setTab(1);
            }
        });
    }

    // ---------- שעונים שפוספסו ----------

    private android.app.Dialog missedDialog;

    /** כל שעון שפוספס: שעה ושם, ומתחת - היום והסיבה. כל שורה מקבלת מיקוד, כדי לגלול במקשים. */
    private void missed() {
        Notifier.missedSeen(this);
        if (missedDialog != null) missedDialog.dismiss();
        LinearLayout list = ui.column();
        long now = System.currentTimeMillis();
        for (Missed m : Missed.all(this)) {
            LinearLayout row = ui.column();
            row.setFocusable(true);
            row.setPadding(ui.dp(16), ui.dp(8), ui.dp(16), ui.dp(8));
            row.setBackgroundDrawable(ui.ghost(16));
            row.addView(ui.text(m.title(), 18, ui.onSurface, true));
            row.addView(ui.text(m.details(now), 14, ui.onSurfaceVariant, false));
            list.addView(row, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        if (list.getChildCount() == 0) return;
        missedDialog = ui.sheet("שעונים שפוספסו", list);
    }

    // ---------- תפריט ----------

    private int focusedId() {
        View f = getCurrentFocus();
        return f != null && f.getTag() instanceof Integer ? (Integer) f.getTag() : -1;
    }

    /** "כיבוי כל השעונים של היום": מראה אילו שעות לא יצלצלו, ומבקש אישור. מחר הכל כרגיל. */
    private void skipToday() {
        List<Long> left = Clock.leftToday(this);
        if (left.isEmpty()) return;
        StringBuilder s = new StringBuilder();
        for (int k = 0; k < left.size() && k < 8; k++) s.append(k == 0 ? "" : ", ").append(Schedule.hm(left.get(k)));
        if (left.size() > 8) s.append(" ועוד ").append(left.size() - 8);
        ui.confirm("כיבוי לכל היום", "לא יצלצלו היום: " + s + ". מחר השעונים יצלצלו כרגיל.", "כיבוי", "ביטול",
                new Runnable() {
                    @Override public void run() {
                        List<Long> done = Clock.skipToday(MainActivity.this);
                        Toast.makeText(MainActivity.this, done.size() == 1 ? "צלצול אחד בוטל להיום" : done.size() + " צלצולים בוטלו להיום",
                                Toast.LENGTH_LONG).show();
                    }
                }, null);
    }

    private void menu() {
        final List<String> names = new ArrayList<>();
        final List<Runnable> acts = new ArrayList<>();
        final int id = focusedId();
        if (selecting) {
            names.add("מחיקת הנבחרים (" + selected.size() + ")");
            acts.add(new Runnable() { @Override public void run() { deleteSelected(); } });
            names.add("בחירת הכול");
            acts.add(new Runnable() { @Override public void run() {
                for (Alarm a : Store.get(MainActivity.this).alarms()) selected.add(a.id);
                refresh();
            } });
            names.add("יציאה ממצב בחירה");
            acts.add(new Runnable() { @Override public void run() { exitSelection(); } });
        } else if (tab == 0) {
            final Alarm a = id > 0 ? Store.get(this).alarm(id) : null;
            if (a != null) {
                // הסדר לפי בקשת המשתמש: מחיקה, עריכה, שכפול. כיבוי/הפעלה - במקש 0 ובכפתור שבשורה
                names.add("מחיקה");
                acts.add(new Runnable() { @Override public void run() { confirmDelete(a.id); } });
                names.add("עריכה");
                acts.add(new Runnable() { @Override public void run() { edit(a.id); } });
                names.add("שכפול");
                acts.add(new Runnable() { @Override public void run() { duplicate(a.id); } });
                if (a.enabled) {
                    if (a.skip > System.currentTimeMillis()) {
                        names.add("ביטול הדילוג");
                        acts.add(new Runnable() { @Override public void run() { Clock.unskip(MainActivity.this, a.id); } });
                    } else {
                        names.add(a.once() ? "ביטול השעון (חד-פעמי)" : "דלג על הצלצול הבא");
                        acts.add(new Runnable() { @Override public void run() {
                            long t = Clock.skipNext(MainActivity.this, a.id);
                            if (t > 0) Toast.makeText(MainActivity.this, "לא יצלצל " + Schedule.when(t, System.currentTimeMillis()), Toast.LENGTH_LONG).show();
                        } });
                    }
                }
                if (a.snoozeUntil > System.currentTimeMillis()) {
                    names.add(a.repeatsLeft > 0 ? "ביטול הנודניקים" : "ביטול הנודניק");
                    acts.add(new Runnable() { @Override public void run() { Clock.dismiss(MainActivity.this, a.id); } });
                }
            }
            if (!Clock.leftToday(this).isEmpty()) {
                names.add("כיבוי כל השעונים של היום");
                acts.add(new Runnable() { @Override public void run() { skipToday(); } });
            }
            if (Clock.skippedToday(this)) {
                names.add("החזרת השעונים של היום");
                acts.add(new Runnable() { @Override public void run() {
                    int n = Clock.unskipToday(MainActivity.this);
                    Toast.makeText(MainActivity.this, n == 1 ? "שעון אחד הוחזר" : n + " שעונים הוחזרו", Toast.LENGTH_SHORT).show();
                } });
            }
            names.add("שעון מהיר (ברירות המחדל)");
            acts.add(new Runnable() { @Override public void run() { quickAdd(); } });
            names.add("שעון חדש");
            acts.add(new Runnable() { @Override public void run() { add(); } });
            if (!Store.get(this).alarms().isEmpty()) {
                names.add("בחירה מרובה");
                acts.add(new Runnable() { @Override public void run() {
                    selecting = true;
                    selected.clear();
                    if (id > 0) selected.add(id);
                    refresh();
                } });
            }
            if (!Missed.all(this).isEmpty()) {
                names.add("שעונים שפוספסו");
                acts.add(new Runnable() { @Override public void run() { missed(); } });
            }
        } else {
            final Timer t = id > 0 ? Store.get(this).timer(id) : null;
            if (t != null) {
                if (t.state == Timer.RUNNING || t.state == Timer.PAUSED) {
                    names.add(t.state == Timer.RUNNING ? "השהיה" : "המשך");
                    acts.add(new Runnable() { @Override public void run() { pauseResume(t.id); } });
                }
                names.add("עוד דקה");
                acts.add(new Runnable() { @Override public void run() { Clock.addMinute(MainActivity.this, t.id); } });
                names.add("ביטול הטיימר");
                acts.add(new Runnable() { @Override public void run() { Clock.cancelTimer(MainActivity.this, t.id); } });
            }
            names.add("טיימר חדש");
            acts.add(new Runnable() { @Override public void run() { newTimer(); } });
        }
        names.add("הגדרות");
        acts.add(new Runnable() { @Override public void run() { settings(); } });
        ui.choose(selecting ? "בחירה מרובה" : "פעולות", names.toArray(new String[0]), -1, new Ui.OnChoose() {
            @Override public void onChoose(int i) { acts.get(i).run(); }
        });
    }

    private void exitSelection() {
        selecting = false;
        selected.clear();
        refresh();
    }

    private void settings() {
        startActivity(new Intent(this, SettingsActivity.class));
    }

    @Override public boolean onKeyDown(int code, KeyEvent e) {
        switch (code) {
            case KeyEvent.KEYCODE_STAR:
                if (!selecting) add();
                return true;
            case KeyEvent.KEYCODE_POUND:
                settings();
                return true;
            case KeyEvent.KEYCODE_MENU:
                menu();
                return true;
            case KeyEvent.KEYCODE_1:
                setTab(0);
                return true;
            case KeyEvent.KEYCODE_2:
                setTab(1);
                return true;
            case KeyEvent.KEYCODE_0: {
                int id = focusedId();
                if (id > 0 && !selecting) {
                    if (tab == 0) toggle(id);
                    else pauseResume(id);
                }
                return true;
            }
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (sideNav(code == KeyEvent.KEYCODE_DPAD_LEFT)) return true;
                break;
            case KeyEvent.KEYCODE_BACK:
                if (selecting) {
                    exitSelection();
                    return true;
                }
                break;
            default:
                break;
        }
        return super.onKeyDown(code, e);
    }

    /**
     * ניווט צדדי במכשיר מקשים, כדי לא לגלול על כל הרשימה: משורה, שמאלה = הכפתור שלה (פעיל/כבוי או ביטול),
     * ימינה = כפתור ההוספה; מהכפתור שלה, ימינה = חזרה לשורה, שמאלה = כפתור ההוספה; מכפתור ההוספה, לשוניות.
     */
    private boolean sideNav(boolean left) {
        View f = getCurrentFocus();
        if (f == null) return false;
        if (f == addBtn) {
            (tab == 0 ? tabAlarms : tabTimers).requestFocus();
            return true;
        }
        if (f.getParent() == content && f.getTag() instanceof Integer) {
            ViewGroup row = (ViewGroup) f;
            View last = row.getChildCount() > 1 ? row.getChildAt(row.getChildCount() - 1) : null;
            // בטיימר הכפתורים בעמודה (השהיה מעל ביטול): מתחילים בראשון
            if (last instanceof ViewGroup && !last.isFocusable() && ((ViewGroup) last).getChildCount() > 0)
                last = ((ViewGroup) last).getChildAt(0);
            if (left && last != null) last.requestFocus();
            else addBtn.requestFocus();
            return true;
        }
        // מכפתור של שורה (ישירות בשורה, או בעמודת הכפתורים שלה)
        for (View p = (View) f.getParent(); p != null && p != content; p = p.getParent() instanceof View ? (View) p.getParent() : null) {
            if (p.getParent() == content && p.getTag() instanceof Integer) {
                if (left) addBtn.requestFocus();
                else p.requestFocus();
                return true;
            }
        }
        return false;
    }

    // ---------- הרשאות ופתיחה ראשונה ----------

    private void permissionCards() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            content.addView(Dialogs.warning(ui, "ההתראות כבויות. בלי התראות, מסך הצלצול לא יופיע כשהטלפון בשימוש, ולא יוצגו נודניק וטיימרים.",
                    "לאשר", new View.OnClickListener() {
                        @Override public void onClick(View v) { askNotifications(); }
                    }), cardLp());
        }
        if (!Scheduler.canExact(this)) {
            content.addView(Dialogs.warning(ui, "אין הרשאה לשעון מדויק: השעונים עלולים לאחר בכמה דקות.",
                    "לאשר", new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            openSettings("android.settings.REQUEST_SCHEDULE_EXACT_ALARM", true);
                        }
                    }), cardLp());
        }
        if (Build.VERSION.SDK_INT >= 34) {
            boolean full = true;
            try {
                full = ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).canUseFullScreenIntent();
            } catch (Throwable ignored) {
            }
            if (!full) {
                content.addView(Dialogs.warning(ui, "אין הרשאה למסך מלא: כשהטלפון נעול, השעון יופיע רק כהתראה ולא כמסך צלצול.",
                        "לאשר", new View.OnClickListener() {
                            @Override public void onClick(View v) {
                                openSettings("android.settings.MANAGE_APP_USE_FULL_SCREEN_INTENT", true);
                            }
                        }), cardLp());
            }
        }
    }

    private LinearLayout.LayoutParams cardLp() {
        return ui.margins(Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT), 0, 0, 0, 8);
    }

    private void openSettings(String action, boolean pkg) {
        try {
            Intent i = new Intent(action);
            if (pkg) i.setData(Uri.parse("package:" + getPackageName()));
            startActivity(i);
        } catch (Throwable t) {
            try {
                startActivity(new Intent("android.settings.APPLICATION_DETAILS_SETTINGS", Uri.parse("package:" + getPackageName())));
            } catch (Throwable ignored) {
            }
        }
    }

    private void askNotifications() {
        if (Build.VERSION.SDK_INT < 33) return;
        if (Prefs.askedPermissions(this) && !shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)) {
            // נדחה לצמיתות - רק מההגדרות
            try {
                startActivity(new Intent("android.settings.APP_NOTIFICATION_SETTINGS")
                        .putExtra("android.provider.extra.APP_PACKAGE", getPackageName()));
            } catch (Throwable t) {
                openSettings("android.settings.APPLICATION_DETAILS_SETTINGS", true);
            }
            return;
        }
        requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_PERMS);
    }

    private void firstRun() {
        if (!Prefs.askedPermissions(this)) {
            List<String> perms = new ArrayList<>();
            if (Build.VERSION.SDK_INT >= 33) perms.add(Manifest.permission.POST_NOTIFICATIONS);
            // גיבוי ב-/sdcard/Ozer (משותף עם העוזר) - אנדרואיד 6 עד 9
            if (Build.VERSION.SDK_INT >= 23 && Build.VERSION.SDK_INT <= 28) perms.add(Manifest.permission.WRITE_EXTERNAL_STORAGE);
            Prefs.setAskedPermissions(this);
            if (!perms.isEmpty()) requestPermissions(perms.toArray(new String[0]), REQ_PERMS);
        }
        Backup.offerRestore(this, ui);
    }

    @Override public void onRequestPermissionsResult(int req, String[] perms, int[] res) {
        super.onRequestPermissionsResult(req, perms, res);
        refresh();
    }
}
