package il.ozerishi.clock;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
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
        ScrollView sv = new ScrollView(ctx);
        sv.addView(inner);
        holder[0] = base(ui, ctx, title, sv);
        inner.addView(ui.pair(ok, ui.cancelButton(holder[0], null)));
        holder[0].show();
        if (first != null) first.requestFocus();
        return holder[0];
    }

    interface OnTimer {
        void onTimer(int seconds, String label);
    }

    /**
     * טיימר חדש: משך בגלגלים (שעות ודקות), תווית, וכפתורי זמן מהירים. במקשים: חצים למעלה/למטה בגלגל,
     * ספרות להקלדה, אישור = הפעלה; מהכפתורים אפשר לעלות לתווית ולכפתורים המהירים.
     */
    static Dialog timer(final Ui ui, final Context ctx, int lastSeconds, final OnTimer cb) {
        LinearLayout inner = ui.column();
        int s0 = lastSeconds > 0 ? lastSeconds : 10 * 60;
        final Wheel hp = new Wheel(ctx, ui, 0, 23, Math.min(23, s0 / 3600));
        final Wheel mp = new Wheel(ctx, ui, 0, 59, (s0 % 3600) / 60);
        TextView l1 = ui.text("משך", 13, ui.onSurfaceVariant, false);
        l1.setPadding(ui.dp(16), 0, ui.dp(16), 0);
        inner.addView(l1);
        inner.addView(wheelsRow(ui, ctx, hp, mp), Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        final EditText label = field(ui, ctx, "");
        label.setHint("שם (לא חובה)");
        inner.addView(label, fieldLp(ui));

        final Dialog[] holder = new Dialog[1];
        LinearLayout quick = ui.row();
        if (Build.VERSION.SDK_INT >= 17) quick.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        quick.setPadding(ui.dp(12), 0, ui.dp(12), ui.dp(4));
        int[] mins = {1, 3, 5, 10, 15, 30};
        for (final int m : mins) {
            TextView chip = ui.chip(String.valueOf(m));
            chip.setPadding(ui.dp(2), ui.dp(6), ui.dp(2), ui.dp(6));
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

        final TextView ok = ui.filled("הפעלה");
        ok.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                int s = hp.getValue() * 3600 + mp.getValue() * 60;
                if (s <= 0) {
                    err.setText("בחר משך גדול מאפס.");
                    err.setVisibility(View.VISIBLE);
                    mp.requestFocus();
                    return;
                }
                holder[0].dismiss();
                cb.onTimer(s, label.getText().toString().trim());
            }
        });
        ScrollView sv = new ScrollView(ctx);
        sv.addView(inner);
        holder[0] = base(ui, ctx, "טיימר חדש", sv);
        TextView cancel = ui.cancelButton(holder[0], null);
        inner.addView(ui.pair(ok, cancel));
        // חץ בקצה הגלגלים - לשדה השם (ומשם למטה לכפתורים המהירים ולהפעלה)
        wire(hp, mp, ok, cancel, label);
        holder[0].show();
        mp.requestFocus();
        return holder[0];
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

    /**
     * בחירת שעה: שני גלגלים (שעות ודקות) - גוללים במגע, או חצים למעלה/למטה במקשים, או מקלידים ספרות.
     * אישור = Enter, חץ שמאלה/ימינה מעבר לקצה = לכפתור הנוסף או לכפתורים. altLabel/alt - כפתור נוסף (למשל "לפי זמני היום").
     */
    static Dialog time(final Ui ui, Context ctx, String title, int minutes, final OnTime cb, String altLabel, final Runnable alt) {
        LinearLayout inner = ui.column();
        int m0 = minutes >= 0 ? minutes : 6 * 60 + 30;
        final Wheel hp = new Wheel(ctx, ui, 0, 23, m0 / 60);
        final Wheel mp = new Wheel(ctx, ui, 0, 59, m0 % 60);
        inner.addView(wheelsRow(ui, ctx, hp, mp), Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        final Dialog[] holder = new Dialog[1];
        final TextView ok = ui.filled("אישור");
        ok.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                holder[0].dismiss();
                cb.onTime(hp.getValue() * 60 + mp.getValue());
            }
        });
        holder[0] = base(ui, ctx, title, inner);
        TextView cancel = ui.cancelButton(holder[0], null);
        View side = null;
        if (altLabel != null) {
            // כפתור רחב משלו (בשורה נפרדת) כדי שהכיתוב לא ייחתך
            TextView other = ui.tonal(altLabel);
            other.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    holder[0].dismiss();
                    alt.run();
                }
            });
            inner.addView(ui.single(other));
            side = other;
        }
        inner.addView(ui.pair(ok, cancel));
        wire(hp, mp, ok, cancel, side);
        holder[0].show();
        hp.requestFocus();
        return holder[0];
    }

    interface OnMinutes {
        void onMinutes(int minutes);
    }

    /** בחירת נודניק: הזמנים המוכנים, ובסוף מספר אחר של דקות. current = הערך הנוכחי (0 = בלי). */
    static void snooze(final Ui ui, final Context ctx, final int current, final OnMinutes cb) {
        final int n = Prefs.SNOOZES.length;
        String[] names = java.util.Arrays.copyOf(Prefs.SNOOZE_NAMES, n + 1);
        int sel = Prefs.indexOf(Prefs.SNOOZES, current, n);
        names[n] = sel == n ? "זמן אחר (" + Prefs.snoozeName(current) + ")..." : "זמן אחר...";
        ui.choose("נודניק", names, sel, new Ui.OnChoose() {
            @Override public void onChoose(int i) {
                if (i < n) cb.onMinutes(Prefs.SNOOZES[i]);
                else minutes(ui, ctx, "נודניק - כמה דקות?", current > 0 ? current : 10, Prefs.SNOOZE_MIN, Prefs.SNOOZE_MAX, cb);
            }
        });
    }

    /** בחירת מספר דקות בגלגל אחד: גוללים, חצים למעלה/למטה, או מקלידים ספרות. */
    static Dialog minutes(final Ui ui, Context ctx, String title, int value, int min, int max, final OnMinutes cb) {
        LinearLayout inner = ui.column();
        final Wheel w = new Wheel(ctx, ui, min, max, value);
        LinearLayout row = ui.row();
        row.setGravity(Gravity.CENTER);
        row.addView(captioned(ui, w, "דקות"));
        inner.addView(row, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        final Dialog d = base(ui, ctx, title, inner);
        final TextView ok = ui.filled("אישור");
        ok.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                d.dismiss();
                cb.onMinutes(w.getValue());
            }
        });
        TextView cancel = ui.cancelButton(d, null);
        inner.addView(ui.pair(ok, cancel));
        w.leftTarget = ok;
        w.rightTarget = cancel;
        w.onFilled = new Runnable() {
            @Override public void run() { ok.requestFocus(); }
        };
        w.onEnter = new Runnable() {
            @Override public void run() { ok.performClick(); }
        };
        d.show();
        w.requestFocus();
        return d;
    }

    /** שורת "שעות : דקות" (שעות משמאל, דקות מימין, בלי קשר לכיוון הטקסט), עם כיתוב מתחת לכל גלגל. */
    private static LinearLayout wheelsRow(Ui ui, Context ctx, Wheel hp, Wheel mp) {
        LinearLayout wheels = ui.row();
        wheels.setGravity(Gravity.CENTER);
        if (Build.VERSION.SDK_INT >= 17) wheels.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        TextView colon = ui.text(":", 32, ui.onSurface, true);
        colon.setPadding(ui.dp(8), 0, ui.dp(8), 0);
        wheels.addView(captioned(ui, hp, "שעות"));
        wheels.addView(colon);
        wheels.addView(captioned(ui, mp, "דקות"));
        return wheels;
    }

    /** גלגל עם כיתוב קטן מתחתיו ("שעות" / "דקות"), כדי שיהיה ברור איזה גלגל הוא מה. */
    private static View captioned(Ui ui, Wheel w, String caption) {
        LinearLayout c = ui.column();
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        c.addView(w);
        TextView t = ui.text(caption, 12, ui.onSurfaceVariant, false);
        t.setGravity(Gravity.CENTER);
        c.addView(t, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return c;
    }

    /**
     * חיווט המקשים: למעלה/למטה - שינוי הערך; ימינה/שמאלה - בין השעות לדקות, ועוד לחיצה מעבר לקצה -
     * לפקד הסמוך (side: שדה השם בטיימר, או הכפתור הנוסף), ואם אין - לאישור (משמאל) או לביטול (מימין).
     * Enter -> אישור, מילוי ספרות -> הבא.
     */
    private static void wire(final Wheel hp, final Wheel mp, final TextView ok, TextView cancel, View side) {
        hp.leftTarget = side != null ? side : ok;
        hp.rightTarget = mp;
        mp.leftTarget = hp;
        mp.rightTarget = side != null ? side : cancel;
        hp.onFilled = new Runnable() {
            @Override public void run() { mp.requestFocus(); }
        };
        mp.onFilled = new Runnable() {
            @Override public void run() { ok.requestFocus(); }
        };
        Runnable enter = new Runnable() {
            @Override public void run() { ok.performClick(); }
        };
        hp.onEnter = enter;
        mp.onEnter = enter;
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
