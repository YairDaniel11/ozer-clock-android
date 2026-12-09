package il.ozerishi.clock;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * רכיבים נוספים מעל Ui (שמועתק מהעוזר ונשאר זהה): שורת הגדרה, בחירה מרובה, וחלון עם שדות.
 * באותו סגנון ובאותה תמיכה במקשים.
 */
final class Dialogs {
    private Dialogs() { }

    /** שורת הגדרה: כותרת וערך מתחתיה, לחיצה פותחת בחירה. מחזיר את שדה הערך (לעדכון). */
    static TextView row(Ui ui, LinearLayout parent, String title, String value, View.OnClickListener l) {
        Context c = parent.getContext();
        LinearLayout r = ui.column();
        r.setFocusable(true);
        r.setClickable(true);
        r.setBackgroundDrawable(ui.ghost(16));
        r.setPadding(ui.dp(20), ui.dp(10), ui.dp(20), ui.dp(10));
        r.setMinimumHeight(ui.dp(56));
        TextView t = ui.text(title, 16, ui.onSurface, false);
        r.addView(t);
        TextView v = ui.text(value, 14, ui.onSurfaceVariant, false);
        r.addView(v);
        if (value == null || value.length() == 0) v.setVisibility(View.GONE);
        r.setOnClickListener(l);
        parent.addView(r, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return v;
    }

    static void setValue(TextView v, String value) {
        v.setText(value);
        v.setVisibility(value == null || value.length() == 0 ? View.GONE : View.VISIBLE);
    }

    static String onOff(boolean b) {
        return b ? "פועל" : "כבוי";
    }

    private static Dialog base(Ui ui, Context ctx, String title, View content) {
        final Dialog d = new Dialog(ctx);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = ui.column();
        box.setBackgroundDrawable(ui.shape(ui.surfaceHigh, 28));
        box.setPadding(ui.dp(8), ui.dp(20), ui.dp(8), ui.dp(12));
        if (Build.VERSION.SDK_INT >= 17) box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        TextView t = ui.text(title, 20, ui.onSurface, true);
        t.setPadding(ui.dp(16), 0, ui.dp(16), ui.dp(12));
        box.addView(t);
        box.addView(content);
        d.setContentView(box);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            int width = (int) (ctx.getResources().getDisplayMetrics().widthPixels * 0.92f);
            w.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        return d;
    }

    private static LinearLayout buttons(Ui ui) {
        LinearLayout b = ui.row();
        b.setGravity(Gravity.END);
        b.setPadding(ui.dp(16), ui.dp(4), ui.dp(16), ui.dp(4));
        return b;
    }

    /** בחירה מרובה (למשל ימים בשבוע): אישור במקש על שורה מסמן/מבטל; "אישור" שומר. */
    static Dialog multi(final Ui ui, Context ctx, String title, final String[] items, final boolean[] checked,
                        final Runnable onOk) {
        LinearLayout inner = ui.column();
        final Dialog[] holder = new Dialog[1];
        View first = null;
        for (int i = 0; i < items.length; i++) {
            final int idx = i;
            final TextView row = ui.text("", 17, ui.onSurface, false);
            row.setFocusable(true);
            row.setClickable(true);
            row.setMinHeight(ui.dp(50));
            row.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
            row.setPadding(ui.dp(16), ui.dp(6), ui.dp(16), ui.dp(6));
            row.setBackgroundDrawable(ui.ghost(16));
            final Runnable paint = new Runnable() {
                @Override public void run() {
                    row.setText((checked[idx] ? "☑  " : "☐  ") + items[idx]);
                    row.setTextColor(checked[idx] ? ui.primary : ui.onSurface);
                }
            };
            paint.run();
            row.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    checked[idx] = !checked[idx];
                    paint.run();
                }
            });
            inner.addView(row, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            if (first == null) first = row;
        }
        TextView ok = ui.filled("אישור");
        ok.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                holder[0].dismiss();
                onOk.run();
            }
        });
        LinearLayout b = buttons(ui);
        b.addView(ok);
        inner.addView(b);
        ScrollView sv = new ScrollView(ctx);
        sv.addView(inner);
        holder[0] = base(ui, ctx, title, sv);
        holder[0].show();
        if (first != null) first.requestFocus();
        return holder[0];
    }

    interface OnTimer {
        void onTimer(int seconds, String label);
    }

    /**
     * טיימר חדש: משך (דקות, או שעות:דקות) ותווית, וכפתורי זמן מהירים. במקשים: ספרות בשדה המשך,
     * חץ למטה לתווית ולכפתורים.
     */
    static Dialog timer(final Ui ui, final Context ctx, int lastSeconds, final OnTimer cb) {
        LinearLayout inner = ui.column();
        final EditText len = field(ui, ctx, lastSeconds % 60 == 0 ? minutesText(lastSeconds / 60) : Schedule.clock(lastSeconds * 1000L));
        len.setInputType(InputType.TYPE_CLASS_PHONE);
        len.setHint("דקות, למשל 10 או 1:30");
        TextView l1 = ui.text("משך (דקות, או שעות:דקות)", 13, ui.onSurfaceVariant, false);
        l1.setPadding(ui.dp(16), 0, ui.dp(16), 0);
        inner.addView(l1);
        inner.addView(len, fieldLp(ui));
        final EditText label = field(ui, ctx, "");
        label.setHint("שם (לא חובה)");
        inner.addView(label, fieldLp(ui));

        final Dialog[] holder = new Dialog[1];
        LinearLayout quick = ui.row();
        quick.setPadding(ui.dp(12), 0, ui.dp(12), ui.dp(4));
        int[] mins = {1, 3, 5, 10, 15, 30};
        for (final int m : mins) {
            TextView chip = ui.chip(String.valueOf(m));
            chip.setContentDescription(m + " דקות");
            chip.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    holder[0].dismiss();
                    cb.onTimer(m * 60, label.getText().toString().trim());
                }
            });
            quick.addView(chip, ui.margins(Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f), 2, 0, 2, 0));
        }
        TextView ql = ui.text("או מהר (דקות):", 13, ui.onSurfaceVariant, false);
        ql.setPadding(ui.dp(16), ui.dp(4), ui.dp(16), 0);
        inner.addView(ql);
        inner.addView(quick);

        final TextView err = ui.text("", 14, ui.error, false);
        err.setPadding(ui.dp(16), 0, ui.dp(16), 0);
        err.setVisibility(View.GONE);
        inner.addView(err);

        TextView ok = ui.filled("הפעלה");
        ok.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                int s = Schedule.parseDuration(len.getText().toString());
                if (s <= 0) {
                    err.setText("לא הבנתי את המשך. כתוב דקות (10) או שעות:דקות (1:30).");
                    err.setVisibility(View.VISIBLE);
                    len.requestFocus();
                    return;
                }
                holder[0].dismiss();
                cb.onTimer(s, label.getText().toString().trim());
            }
        });
        LinearLayout b = buttons(ui);
        b.addView(ok);
        inner.addView(b);
        ScrollView sv = new ScrollView(ctx);
        sv.addView(inner);
        holder[0] = base(ui, ctx, "טיימר חדש", sv);
        holder[0].show();
        len.requestFocus();
        len.selectAll();
        return holder[0];
    }

    private static String minutesText(int m) {
        return m >= 60 && m % 60 != 0 ? (m / 60) + ":" + String.format(java.util.Locale.ROOT, "%02d", m % 60)
                : m >= 60 ? (m / 60) + ":00" : String.valueOf(m);
    }

    static EditText field(Ui ui, Context ctx, String value) {
        EditText e = new EditText(ctx);
        e.setText(value);
        e.setSingleLine(true);
        e.setTextColor(ui.onSurface);
        e.setHintTextColor(ui.onSurfaceVariant);
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        return e;
    }

    static LinearLayout.LayoutParams fieldLp(Ui ui) {
        LinearLayout.LayoutParams p = Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.setMargins(ui.dp(16), 0, ui.dp(16), ui.dp(8));
        return p;
    }

    interface OnTime {
        void onTime(int minutes);
    }

    /** בחירת שעה במקשים: "6:30", "0630", "630" או "6". altLabel/alt - כפתור נוסף (למשל "לפי זמני היום"). */
    static Dialog time(final Ui ui, Context ctx, String title, int minutes, final OnTime cb, String altLabel, final Runnable alt) {
        LinearLayout inner = ui.column();
        final EditText e = field(ui, ctx, minutes >= 0 ? Schedule.hm(minutes / 60, minutes % 60) : "");
        e.setInputType(InputType.TYPE_CLASS_PHONE);
        e.setHint("למשל 6:30 או 0630");
        e.setGravity(Gravity.CENTER);
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 28);
        inner.addView(e, fieldLp(ui));
        TextView hint = ui.text("כתוב שעה בספרות: 630 = 6:30, 1945 = 19:45 (✱ = נקודתיים)", 13, ui.onSurfaceVariant, false);
        hint.setPadding(ui.dp(16), 0, ui.dp(16), ui.dp(4));
        inner.addView(hint);
        final TextView err = ui.text("", 14, ui.error, false);
        err.setPadding(ui.dp(16), 0, ui.dp(16), 0);
        err.setVisibility(View.GONE);
        inner.addView(err);
        final Dialog[] holder = new Dialog[1];
        TextView ok = ui.filled("אישור");
        ok.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                int m = Prefs.parseTime(e.getText().toString());
                if (m < 0) {
                    err.setText("שעה לא תקינה");
                    err.setVisibility(View.VISIBLE);
                    e.requestFocus();
                    return;
                }
                holder[0].dismiss();
                cb.onTime(m);
            }
        });
        e.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override public boolean onEditorAction(TextView v, int actionId, android.view.KeyEvent ev) {
                if (ev != null && ev.getAction() != android.view.KeyEvent.ACTION_DOWN) return true;
                int m = Prefs.parseTime(e.getText().toString());
                if (m < 0) return false;
                holder[0].dismiss();
                cb.onTime(m);
                return true;
            }
        });
        LinearLayout b = buttons(ui);
        LinearLayout.LayoutParams gap = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        gap.setMargins(0, 0, ui.dp(8), 0);
        b.addView(ok, gap);
        if (altLabel != null) {
            TextView other = ui.tonal(altLabel);
            other.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    holder[0].dismiss();
                    alt.run();
                }
            });
            b.addView(other);
        }
        inner.addView(b);
        holder[0] = base(ui, ctx, title, inner);
        holder[0].show();
        e.requestFocus();
        e.selectAll();
        return holder[0];
    }

    /** כרטיס אזהרה עם כפתור (הרשאה חסרה וכו'). */
    static LinearLayout warning(Ui ui, String text, String button, View.OnClickListener l) {
        LinearLayout card = ui.card(ui.errorContainer);
        TextView t = ui.text(text, 14, ui.onErrorContainer, false);
        card.addView(t);
        TextView b = ui.filled(button);
        b.setOnClickListener(l);
        FrameLayout wrap = new FrameLayout(card.getContext());
        wrap.setPadding(0, ui.dp(8), 0, 0);
        wrap.addView(b, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.END));
        card.addView(wrap);
        return card;
    }
}
