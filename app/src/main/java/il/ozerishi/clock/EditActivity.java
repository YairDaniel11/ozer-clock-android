package il.ozerishi.clock;

import android.app.Activity;
import android.content.Intent;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/**
 * יצירה ועריכה של שעון: כל ההגדרות כבר ביצירה (מתחילים מברירות המחדל), "שמירה" יוצר בפעולה אחת.
 * כל שורה פותחת בחירה; במקשים - חצים בין השורות, אישור לבחירה, ✱ = שמירה, חזור = שואל אם לשמור.
 */
public final class EditActivity extends Activity {

    static final String EXTRA_ID = "id", EXTRA_NEW = "new", EXTRA_MINUTES = "minutes", EXTRA_ZMAN = "zman";
    private static final int REQ_SOUND = 1;

    private Ui ui;
    private Alarm a;
    private String original;
    private boolean isNew;
    private LinearLayout list;
    private TextView save;
    /** בפתיחה של שעון חדש המיקוד על "שמירה" (השעה כבר נבחרה), ולא על השורה הראשונה. */
    private boolean focusSave;

    @Override protected void onCreate(Bundle b) {
        Ui.applyTheme(this);
        super.onCreate(b);
        Files.initLog(this);
        ui = new Ui(this);
        ui.styleWindow(this);
        Intent i = getIntent();
        isNew = i.getBooleanExtra(EXTRA_NEW, false);
        if (b != null && b.containsKey("alarm")) {
            a = fromState(b);
        } else if (isNew) {
            int m = i.getIntExtra(EXTRA_MINUTES, 6 * 60 + 30);
            a = Clock.newAlarm(this, m / 60, m % 60);
        } else {
            a = Store.get(this).alarm(i.getIntExtra(EXTRA_ID, -1));
            if (a == null) {
                finish();
                return;
            }
        }
        original = signature(a);
        focusSave = isNew && b == null;
        build();
        if (isNew && i.getBooleanExtra(EXTRA_ZMAN, false) && b == null) chooseZman();
    }

    // שמירת מצב בסיבוב מסך: כל השעון כ-JSON
    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        try {
            out.putString("alarm", Json.alarm(a, true).toString());
            out.putString("original", original);
        } catch (Throwable ignored) {
        }
    }

    private Alarm fromState(Bundle b) {
        try {
            original = b.getString("original");
            return Json.alarm(new org.json.JSONObject(b.getString("alarm")));
        } catch (Throwable t) {
            return Clock.newAlarm(this, 6, 30);
        }
    }

    private String signature(Alarm x) {
        try {
            return Json.alarm(x, false).toString();
        } catch (Throwable t) {
            return "";
        }
    }

    private void build() {
        LinearLayout root = ui.column();
        if (Build.VERSION.SDK_INT >= 35) root.setFitsSystemWindows(true);
        TextView title = ui.text(isNew ? "שעון חדש" : "עריכת שעון", 22, ui.onSurface, true);
        title.setPadding(ui.dp(20), ui.dp(14), ui.dp(20), ui.dp(4));
        root.addView(title);
        ScrollView sv = new ScrollView(this);
        list = ui.column();
        sv.addView(list);
        root.addView(sv, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        save = ui.filled("שמירה");
        save.setId(View.generateViewId());
        save.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { save(); }
        });
        TextView cancel = ui.tonal("ביטול");
        cancel.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        // שמירה משמאל, ביטול מימין
        root.addView(ui.pair(save, cancel), Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(root);
        fill();
    }

    /** בונה את השורות מחדש לפי המצב הנוכחי (שומר את המיקוד לפי מיקום). */
    private void fill() {
        View f = getCurrentFocus();
        int focusIndex = f != null && f.getParent() == list ? list.indexOfChild(f) : 0;
        list.removeAllViews();

        String time = a.zman >= 0 ? Schedule.zmanText(a.zman, a.offset) + " (" + Zmanim.city(Prefs.city(this)).name + ")"
                : Schedule.hm(a.hour, a.minute);
        Dialogs.row(ui, list, "שעה", time, new View.OnClickListener() {
            @Override public void onClick(View v) { chooseTime(); }
        });
        Dialogs.row(ui, list, "ימים", Schedule.daysText(a), new View.OnClickListener() {
            @Override public void onClick(View v) { chooseDays(); }
        });
        Dialogs.row(ui, list, "לא לצלצל בשבת ובחג", Dialogs.onOff(a.noRest), new View.OnClickListener() {
            @Override public void onClick(View v) {
                a.noRest = !a.noRest;
                fill();
            }
        });
        if (a.noRest) {
            Dialogs.row(ui, list, "לצלצל בחול המועד", Dialogs.onOff(a.cholHamoed), new View.OnClickListener() {
                @Override public void onClick(View v) {
                    a.cholHamoed = !a.cholHamoed;
                    fill();
                }
            });
        }
        Dialogs.row(ui, list, "תווית", a.label.length() > 0 ? a.label : "בלי", new View.OnClickListener() {
            @Override public void onClick(View v) { chooseLabel(); }
        });
        Dialogs.row(ui, list, "צליל", soundName(a.sound, a.soundTitle), new View.OnClickListener() {
            @Override public void onClick(View v) { chooseSound(); }
        });
        Dialogs.row(ui, list, "רטט", Dialogs.onOff(a.vibrate), new View.OnClickListener() {
            @Override public void onClick(View v) {
                a.vibrate = !a.vibrate;
                fill();
            }
        });
        Dialogs.row(ui, list, "נודניק", a.snooze > 0 ? Prefs.snoozeName(a.snooze) : "בלי", new View.OnClickListener() {
            @Override public void onClick(View v) {
                Dialogs.snooze(ui, EditActivity.this, a.snooze, new Dialogs.OnMinutes() {
                    @Override public void onMinutes(int m) {
                        a.snooze = m;
                        fill();
                    }
                });
            }
        });
        Dialogs.row(ui, list, "נודניק אוטומטי (אם לא עונים)", Prefs.repeatsName(a.repeats, a.snooze, a.silence), new View.OnClickListener() {
            @Override public void onClick(View v) {
                ui.choose("נודניק אוטומטי - כמה פעמים לחזור?", Prefs.repeatsNames(), Prefs.indexOf(Prefs.REPEATS, a.repeats, -1), new Ui.OnChoose() {
                    @Override public void onChoose(int i) {
                        a.repeats = Prefs.REPEATS[i];
                        fill();
                    }
                });
            }
        });
        Dialogs.row(ui, list, "השתקה אוטומטית", Prefs.SILENCE_NAMES[Prefs.indexOf(Prefs.SILENCES, a.silence, 3)],
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        ui.choose("השתקה אוטומטית", Prefs.SILENCE_NAMES, Prefs.indexOf(Prefs.SILENCES, a.silence, -1), new Ui.OnChoose() {
                            @Override public void onChoose(int i) {
                                a.silence = Prefs.SILENCES[i];
                                fill();
                            }
                        });
                    }
                });
        Dialogs.row(ui, list, "כשהטלפון על רטט או שקט (לשעון הזה)", Ring.M_NAMES[Json.clamp(a.ringMode, 0, Ring.M_NAMES.length - 1)],
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        ui.choose("כשהטלפון על רטט או שקט", Ring.M_NAMES, a.ringMode, new Ui.OnChoose() {
                            @Override public void onChoose(int i) {
                                a.ringMode = i;
                                fill();
                            }
                        });
                    }
                });
        Dialogs.row(ui, list, "פעיל", Dialogs.onOff(a.enabled), new View.OnClickListener() {
            @Override public void onClick(View v) {
                a.enabled = !a.enabled;
                fill();
            }
        });
        if (prevDefaults == null) {
            Dialogs.row(ui, list, "שמירת ההגדרות האלה כברירת מחדל", "לשעונים חדשים (בלי השעה והתווית)", new View.OnClickListener() {
                @Override public void onClick(View v) { saveDefaults(); fill(); }
            });
        } else {
            Dialogs.row(ui, list, "ביטול ברירת המחדל שנשמרה", "חזרה להגדרה הקודמת לשעונים חדשים", new View.OnClickListener() {
                @Override public void onClick(View v) { undoDefaults(); fill(); }
            });
        }
        if (!isNew) {
            Dialogs.row(ui, list, "מחיקת השעון", "", new View.OnClickListener() {
                @Override public void onClick(View v) { delete(); }
            });
        }
        // ירידה מהשורה האחרונה מגיעה ל"שמירה" ולא ל"ביטול" שמתחתיה
        View last = list.getChildAt(list.getChildCount() - 1);
        if (last != null) last.setNextFocusDownId(save.getId());
        if (focusSave) {
            focusSave = false;
            save.requestFocus();
            return;
        }
        View target = list.getChildAt(Math.min(focusIndex, list.getChildCount() - 1));
        if (target != null) target.requestFocus();
    }

    static String soundName(String sound, String title) {
        if ("-".equals(sound)) return "בלי צליל";
        if (sound == null || sound.length() == 0) return "צליל ההשכמה של המערכת";
        return title != null && title.length() > 0 ? title : "צליל שנבחר";
    }

    // ---------- בחירות ----------

    private void chooseTime() {
        // שעון קיים נשאר מהסוג שלו (שעה קבועה או לפי זמני היום). השאלה איזה סוג - רק בשעון חדש
        if (!isNew) {
            if (a.zman >= 0) chooseZman();
            else chooseHour();
            return;
        }
        ui.choose("שעה", new String[]{"שעה קבועה", "לפי זמני היום (נץ, שקיעה...)"}, a.zman >= 0 ? 1 : 0, new Ui.OnChoose() {
            @Override public void onChoose(int i) {
                if (i == 0) chooseHour();
                else chooseZman();
            }
        });
    }

    private void chooseHour() {
        Dialogs.time(ui, this, "שעה", a.hour * 60 + a.minute, new Dialogs.OnTime() {
            @Override public void onTime(int m) {
                a.zman = -1;
                a.offset = 0;
                a.hour = m / 60;
                a.minute = m % 60;
                fill();
            }
        }, null, null);
    }

    private static final int[] OFFSETS = {-120, -90, -60, -45, -30, -20, -15, -10, -5, 0, 5, 10, 15, 20, 30, 45, 60};

    private void chooseZman() {
        ui.choose("לפי איזה זמן?", Zmanim.NAMES, a.zman, new Ui.OnChoose() {
            @Override public void onChoose(final int z) {
                String[] names = new String[OFFSETS.length + 1];
                for (int k = 0; k < OFFSETS.length; k++) {
                    int o = OFFSETS[k];
                    names[k] = o == 0 ? "בדיוק בזמן" : Schedule.duration(Math.abs(o)) + (o < 0 ? " לפני" : " אחרי");
                }
                names[OFFSETS.length] = "מספר אחר של דקות...";
                int sel = Prefs.indexOf(OFFSETS, a.zman == z ? a.offset : -30, -1);
                ui.choose("כמה לפני או אחרי " + Zmanim.NAMES[z] + "?", names, sel, new Ui.OnChoose() {
                    @Override public void onChoose(int k) {
                        if (k < OFFSETS.length) {
                            setZman(z, OFFSETS[k]);
                        } else {
                            ui.input("דקות (מינוס = לפני, למשל -25)", String.valueOf(a.offset), new Ui.OnText() {
                                @Override public void onText(String s) {
                                    try {
                                        setZman(z, Json.clamp(Integer.parseInt(s.replace(" ", "").replace("+", "")), -720, 720));
                                    } catch (NumberFormatException e) {
                                        Toast.makeText(EditActivity.this, "מספר לא תקין", Toast.LENGTH_SHORT).show();
                                    }
                                }
                            });
                        }
                    }
                });
            }
        });
    }

    private void setZman(int z, int offset) {
        a.zman = z;
        a.offset = offset;
        // שעה לתצוגה: לפי היום
        int[] times = Zmanim.of(java.util.Calendar.getInstance(), Zmanim.city(Prefs.city(this)));
        if (times != null) {
            int m = ((times[z] + offset) % 1440 + 1440) % 1440;
            a.hour = m / 60;
            a.minute = m % 60;
        }
        fill();
    }

    private void chooseDays() {
        final String[] names = {"פעם אחת", "כל יום", "ימי חול בלבד (בלי שבת וחג, לפי הלוח העברי)", "ראשון עד חמישי",
                "ראשון עד שישי", "בחירת ימים..."};
        int sel = a.days == 0 ? 0 : a.days == Alarm.EVERY_DAY && a.noRest ? 2 : a.days == Alarm.EVERY_DAY ? 1
                : a.days == Alarm.SUN_THU ? 3 : a.days == Alarm.SUN_FRI ? 4 : 5;
        ui.choose("ימים", names, sel, new Ui.OnChoose() {
            @Override public void onChoose(int i) {
                switch (i) {
                    case 0: a.days = 0; break;
                    case 1: a.days = Alarm.EVERY_DAY; a.noRest = false; break;
                    case 2: a.days = Alarm.EVERY_DAY; a.noRest = true; break;
                    case 3: a.days = Alarm.SUN_THU; break;
                    case 4: a.days = Alarm.SUN_FRI; break;
                    default:
                        final boolean[] checked = new boolean[7];
                        for (int k = 0; k < 7; k++) checked[k] = (a.days & (1 << k)) != 0;
                        Dialogs.multi(ui, EditActivity.this, "באילו ימים?", Schedule.DAY_NAMES, checked, new Runnable() {
                            @Override public void run() {
                                int d = 0;
                                for (int k = 0; k < 7; k++) if (checked[k]) d |= 1 << k;
                                a.days = d;
                                fill();
                            }
                        });
                        return;
                }
                fill();
            }
        });
    }

    static final String[] QUICK_LABELS = {"השכמה", "תפילה", "שחרית", "מנחה", "ערבית", "לימוד", "תרופה", "קימה לסליחות"};

    private void chooseLabel() {
        String[] items = new String[QUICK_LABELS.length + 2];
        items[0] = "הקלדת תווית...";
        items[1] = "בלי תווית";
        System.arraycopy(QUICK_LABELS, 0, items, 2, QUICK_LABELS.length);
        ui.choose("תווית", items, -1, new Ui.OnChoose() {
            @Override public void onChoose(int i) {
                if (i == 0) {
                    ui.input("תווית", a.label, new Ui.OnText() {
                        @Override public void onText(String s) {
                            a.label = s.replace('\n', ' ').trim();
                            fill();
                        }
                    });
                } else {
                    a.label = i == 1 ? "" : QUICK_LABELS[i - 2];
                    fill();
                }
            }
        });
    }

    private void chooseSound() {
        ui.choose("צליל", new String[]{"צליל ההשכמה של המערכת", "בחירת צליל...", "בלי צליל (רטט/מסך בלבד)"},
                "-".equals(a.sound) ? 2 : a.sound.length() == 0 ? 0 : 1, new Ui.OnChoose() {
                    @Override public void onChoose(int i) {
                        if (i == 0) {
                            a.sound = "";
                            a.soundTitle = "";
                            fill();
                        } else if (i == 2) {
                            a.sound = "-";
                            a.soundTitle = "";
                            fill();
                        } else {
                            pickSound(EditActivity.this, a.sound, REQ_SOUND);
                        }
                    }
                });
    }

    /** בוחר הצלילים של המערכת (קיים מ-4.4 ועובד במקשים). */
    static void pickSound(Activity act, String current, int req) {
        Intent i = new Intent(RingtoneManager.ACTION_RINGTONE_PICKER);
        i.putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM | RingtoneManager.TYPE_RINGTONE
                | RingtoneManager.TYPE_NOTIFICATION);
        i.putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "צליל לשעון");
        i.putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false);
        i.putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, false);
        if (current != null && current.length() > 1) i.putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, Uri.parse(current));
        try {
            act.startActivityForResult(i, req);
        } catch (Throwable t) {
            Toast.makeText(act, "אין בטלפון בוחר צלילים", Toast.LENGTH_LONG).show();
        }
    }

    /** {uri, שם} מתוצאת בוחר הצלילים, או null. */
    static String[] soundResult(Activity act, Intent data) {
        if (data == null) return null;
        Uri u = data.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI);
        if (u == null) return null;
        String title = "";
        try {
            Ringtone r = RingtoneManager.getRingtone(act, u);
            if (r != null) title = r.getTitle(act);
        } catch (Throwable ignored) {
        }
        return new String[]{u.toString(), title == null ? "" : title};
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_SOUND && res == RESULT_OK) {
            String[] s = soundResult(this, data);
            if (s != null) {
                a.sound = s[0];
                a.soundTitle = s[1];
                fill();
            }
        }
    }

    // ---------- שמירה ----------

    private void save() {
        int id = Clock.save(this, a);
        Alarm s = Store.get(this).alarm(id);
        if (s != null && s.enabled) {
            long e = Clock.event(s);
            Toast.makeText(this, e > 0 ? "השעון יצלצל " + Schedule.until(e, System.currentTimeMillis())
                    : "שים לב: אין יום שבו השעון יצלצל", Toast.LENGTH_LONG).show();
        } else if (s != null) {
            Toast.makeText(this, "השעון נשמר (כבוי)", Toast.LENGTH_SHORT).show();
        }
        finish();
    }

    /** ברירות המחדל שהיו לפני השמירה האחרונה (לביטול); null = לא נשמר כלום במסך הזה. */
    private Object[] prevDefaults;

    private void undoDefaults() {
        Object[] p = prevDefaults;
        if (p == null) return;
        prevDefaults = null;
        Prefs.setDefDays(this, (Integer) p[0]);
        Prefs.setDefNoRest(this, (Boolean) p[1]);
        Prefs.setDefCholHamoed(this, (Boolean) p[2]);
        Prefs.setDefSound(this, (String) p[3], (String) p[4]);
        Prefs.setDefVibrate(this, (Boolean) p[5]);
        Prefs.setDefSnooze(this, (Integer) p[6]);
        Prefs.setDefSilence(this, (Integer) p[7]);
        Prefs.setDefRingMode(this, (Integer) p[8]);
        Prefs.setDefRepeats(this, (Integer) p[9]);
        Backup.auto(this);
        Toast.makeText(this, "ברירת המחדל חזרה להגדרה הקודמת", Toast.LENGTH_SHORT).show();
    }

    private void saveDefaults() {
        prevDefaults = new Object[]{Prefs.defDays(this), Prefs.defNoRest(this), Prefs.defCholHamoed(this),
                Prefs.defSound(this), Prefs.defSoundTitle(this), Prefs.defVibrate(this), Prefs.defSnooze(this),
                Prefs.defSilence(this), Prefs.defRingMode(this), Prefs.defRepeats(this)};
        Prefs.setDefDays(this, a.days);
        Prefs.setDefNoRest(this, a.noRest);
        Prefs.setDefCholHamoed(this, a.cholHamoed);
        Prefs.setDefSound(this, a.sound, a.soundTitle);
        Prefs.setDefVibrate(this, a.vibrate);
        Prefs.setDefSnooze(this, a.snooze);
        Prefs.setDefSilence(this, a.silence);
        Prefs.setDefRingMode(this, a.ringMode);
        Prefs.setDefRepeats(this, a.repeats);
        Backup.auto(this);
        Toast.makeText(this, "נשמר כברירת מחדל לשעונים חדשים", Toast.LENGTH_SHORT).show();
    }

    private void delete() {
        ui.confirm("מחיקה", "למחוק את השעון?", "מחיקה", "ביטול", new Runnable() {
            @Override public void run() {
                java.util.List<Integer> ids = new java.util.ArrayList<>();
                ids.add(a.id);
                Clock.delete(EditActivity.this, ids);
                Toast.makeText(EditActivity.this, "השעון נמחק", Toast.LENGTH_SHORT).show();
                finish();
            }
        }, null);
    }

    private boolean changed() {
        return isNew || !signature(a).equals(original);
    }

    @Override public boolean onKeyDown(int code, KeyEvent e) {
        if (code == KeyEvent.KEYCODE_STAR) {
            save();
            return true;
        }
        // ימינה/שמאלה בשורות ההגדרות = קפיצה ישר ל"שמירה"
        if (code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT) {
            View f = getCurrentFocus();
            if (f != null && f.getParent() == list) {
                save.requestFocus();
                return true;
            }
        }
        if (code == KeyEvent.KEYCODE_BACK && changed()) {
            android.app.Dialog d = ui.confirm(isNew ? "ליצור את השעון?" : "לשמור את השינויים?",
                    isNew ? "השעון עוד לא נשמר." : "יש שינויים שלא נשמרו.",
                    "שמירה", "בלי לשמור", new Runnable() {
                        @Override public void run() { save(); }
                    }, new Runnable() {
                        @Override public void run() { finish(); }
                    });
            // חזור על השאלה עצמה = חזרה לעריכה (ולא "בלי לשמור", שמאבד את השינויים)
            d.setOnCancelListener(null);
            return true;
        }
        return super.onKeyDown(code, e);
    }
}
