package il.ozerishi.clock;

import android.app.Activity;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/** הגדרות: ברירות מחדל לשעון חדש, פרופיל צלצול, טיימר, זמני היום, גיבוי, מראה, עדכון, השעון המקורי (root). */
public final class SettingsActivity extends Activity {

    private static final int REQ_DEF_SOUND = 1, REQ_TIMER_SOUND = 2, REQ_RESTORE_FILE = 3;

    private Ui ui;
    private LinearLayout list;
    private String looks;
    /** מיקום השורה הממוקדת לשחזור אחרי בנייה מחדש של כל המסך (שינוי מראה); -1 = אין. */
    private int keepFocus = -1;

    @Override protected void onCreate(Bundle b) {
        Ui.applyTheme(this);
        super.onCreate(b);
        Files.initLog(this);
        build();
    }

    private void build() {
        looks = Prefs.looksKey(this);
        ui = new Ui(this);
        ui.styleWindow(this);
        LinearLayout root = ui.column();
        if (Build.VERSION.SDK_INT >= 35) root.setFitsSystemWindows(true);
        TextView title = ui.text("הגדרות", 22, ui.onSurface, true);
        title.setPadding(ui.dp(20), ui.dp(14), ui.dp(20), ui.dp(4));
        root.addView(title);
        ScrollView sv = new ScrollView(this);
        list = ui.column();
        sv.addView(list);
        root.addView(sv, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
        fill();
    }

    private void fill() {
        View f = getCurrentFocus();
        int focusIndex = f != null && f.getParent() == list ? list.indexOfChild(f) : keepFocus;
        keepFocus = -1;
        list.removeAllViews();

        list.addView(ui.section("שעון חדש - ברירות מחדל"));
        Dialogs.row(ui, list, "נודניק", Prefs.snoozeName(Prefs.defSnooze(this)), new View.OnClickListener() {
            @Override public void onClick(View v) {
                Dialogs.snooze(ui, SettingsActivity.this, Prefs.defSnooze(SettingsActivity.this), new Dialogs.OnMinutes() {
                    @Override public void onMinutes(int m) { Prefs.setDefSnooze(SettingsActivity.this, m); done(); }
                });
            }
        });
        Dialogs.row(ui, list, "נודניק אוטומטי (אם לא עונים)", Prefs.repeatsName(Prefs.defRepeats(this), Prefs.defSnooze(this), Prefs.defSilence(this)), new View.OnClickListener() {
            @Override public void onClick(View v) {
                ui.choose("נודניק אוטומטי - כמה פעמים לחזור?", Prefs.repeatsNames(), Prefs.indexOf(Prefs.REPEATS, Prefs.defRepeats(SettingsActivity.this), -1), new Ui.OnChoose() {
                    @Override public void onChoose(int i) { Prefs.setDefRepeats(SettingsActivity.this, Prefs.REPEATS[i]); done(); }
                });
            }
        });
        Dialogs.row(ui, list, "השתקה אוטומטית", Prefs.SILENCE_NAMES[Prefs.indexOf(Prefs.SILENCES, Prefs.defSilence(this), 3)], new View.OnClickListener() {
            @Override public void onClick(View v) {
                ui.choose("השתקה אוטומטית", Prefs.SILENCE_NAMES, Prefs.indexOf(Prefs.SILENCES, Prefs.defSilence(SettingsActivity.this), -1), new Ui.OnChoose() {
                    @Override public void onChoose(int i) { Prefs.setDefSilence(SettingsActivity.this, Prefs.SILENCES[i]); done(); }
                });
            }
        });
        Dialogs.row(ui, list, "רטט", Dialogs.onOff(Prefs.defVibrate(this)), new View.OnClickListener() {
            @Override public void onClick(View v) { Prefs.setDefVibrate(SettingsActivity.this, !Prefs.defVibrate(SettingsActivity.this)); done(); }
        });
        Dialogs.row(ui, list, "צליל", EditActivity.soundName(Prefs.defSound(this), Prefs.defSoundTitle(this)), new View.OnClickListener() {
            @Override public void onClick(View v) { chooseSound(REQ_DEF_SOUND, Prefs.defSound(SettingsActivity.this)); }
        });
        Alarm d = new Alarm();
        d.days = Prefs.defDays(this);
        d.noRest = Prefs.defNoRest(this);
        d.cholHamoed = Prefs.defCholHamoed(this);
        Dialogs.row(ui, list, "ימים", Schedule.daysText(d), new View.OnClickListener() {
            @Override public void onClick(View v) {
                final String[] names = {"פעם אחת", "כל יום", "ימי חול בלבד (בלי שבת וחג)", "ראשון עד חמישי", "ראשון עד שישי"};
                final int[] days = {0, Alarm.EVERY_DAY, Alarm.EVERY_DAY, Alarm.SUN_THU, Alarm.SUN_FRI};
                int dd = Prefs.defDays(SettingsActivity.this);
                int sel = dd == 0 ? 0 : dd == Alarm.EVERY_DAY ? (Prefs.defNoRest(SettingsActivity.this) ? 2 : 1)
                        : dd == Alarm.SUN_THU ? 3 : dd == Alarm.SUN_FRI ? 4 : -1;
                ui.choose("ימים לשעון חדש", names, sel, new Ui.OnChoose() {
                    @Override public void onChoose(int i) {
                        Prefs.setDefDays(SettingsActivity.this, days[i]);
                        Prefs.setDefNoRest(SettingsActivity.this, i == 2);
                        done();
                    }
                });
            }
        });

        list.addView(ui.section("בזמן הצלצול (לכל השעונים)"));
        Dialogs.row(ui, list, "מקש אישור (הכפתור המסומן)", Ring.KEY_NAMES[Prefs.ringKey(this)], new View.OnClickListener() {
            @Override public void onClick(View v) {
                ui.choose("מה עושה מקש אישור כשהשעון מצלצל?", Ring.KEY_NAMES, Prefs.ringKey(SettingsActivity.this), new Ui.OnChoose() {
                    @Override public void onChoose(int i) { Prefs.setRingKey(SettingsActivity.this, i); done(); }
                });
            }
        });

        list.addView(ui.section("כשהטלפון על רטט או שקט (לכל השעונים)"));
        Dialogs.row(ui, list, "כשהטלפון על רטט - השעון", Ring.P_NAMES[Json.clamp(Prefs.vibrateProfile(this), 0, 4)], new View.OnClickListener() {
            @Override public void onClick(View v) {
                ui.choose("שעון כשהטלפון ברטט", Ring.P_NAMES, Prefs.vibrateProfile(SettingsActivity.this), new Ui.OnChoose() {
                    @Override public void onChoose(int i) { Prefs.setVibrateProfile(SettingsActivity.this, i); done(); }
                });
            }
        });
        Dialogs.row(ui, list, "כשהטלפון על שקט - השעון", Ring.P_NAMES[Json.clamp(Prefs.silentProfile(this), 0, 4)], new View.OnClickListener() {
            @Override public void onClick(View v) {
                ui.choose("שעון כשהטלפון בשקט", Ring.P_NAMES, Prefs.silentProfile(SettingsActivity.this), new Ui.OnChoose() {
                    @Override public void onChoose(int i) { Prefs.setSilentProfile(SettingsActivity.this, i); done(); }
                });
            }
        });
        final boolean powerOff = Scheduler.powerOffType() != null;
        Dialogs.row(ui, list, "כשהטלפון כבוי", powerOff ? "המכשיר תומך: ינסה להדליק את הטלפון לשעון" : "לא נתמך במכשיר הזה", new View.OnClickListener() {
            @Override public void onClick(View v) {
                ui.message("שעון כשהטלפון כבוי", powerOff
                        ? "המכשיר מגדיר התראה שמדליקה טלפון כבוי, והשעון הקרוב מתוזמן גם בה. כדאי לנסות: לכוון שעון לעוד 3 דקות ולכבות את הטלפון. "
                                + "אם הוא לא נדלק - המכשיר לא מאפשר את זה לאפליקציה שאינה שעון המערכת.\n\n"
                                + "אם הטלפון יודלק עד רבע שעה אחרי זמן השעון - הוא יצלצל מיד; אחרי זה - יופיע \"פוספס\"."
                        : "אנדרואיד לא יכול להפעיל אפליקציה כשהטלפון כבוי, והמכשיר הזה לא מגדיר התראה שמדליקה אותו.\n\n"
                                + "אם הטלפון יודלק עד רבע שעה אחרי זמן השעון - הוא יצלצל מיד; אחרי זה - יופיע \"פוספס\". "
                                + "לשעון בבוקר עדיף להשאיר את הטלפון דלוק (אפשר במצב טיסה).");
            }
        });
        Dialogs.row(ui, list, "הגברה הדרגתית של הצליל", Dialogs.onOff(Prefs.gradual(this)), new View.OnClickListener() {
            @Override public void onClick(View v) { Prefs.setGradual(SettingsActivity.this, !Prefs.gradual(SettingsActivity.this)); done(); }
        });

        list.addView(ui.section("טיימר"));
        Dialogs.row(ui, list, "צליל", EditActivity.soundName(Prefs.timerSound(this), Prefs.timerSoundTitle(this)), new View.OnClickListener() {
            @Override public void onClick(View v) { chooseSound(REQ_TIMER_SOUND, Prefs.timerSound(SettingsActivity.this)); }
        });
        Dialogs.row(ui, list, "רטט", Dialogs.onOff(Prefs.timerVibrate(this)), new View.OnClickListener() {
            @Override public void onClick(View v) { Prefs.setTimerVibrate(SettingsActivity.this, !Prefs.timerVibrate(SettingsActivity.this)); done(); }
        });

        list.addView(ui.section("זמני היום ותזכורת"));
        Dialogs.row(ui, list, "עיר (לשעון לפי זמני היום)", Zmanim.city(Prefs.city(this)).name, new View.OnClickListener() {
            @Override public void onClick(View v) {
                ui.pick("עיר", Zmanim.cityNames(), new Ui.OnChoose() {
                    @Override public void onChoose(int i) { Prefs.setCity(SettingsActivity.this, i); done(); }
                });
            }
        });
        Dialogs.row(ui, list, "התראה לפני השעון", Prefs.UPCOMING_NAMES[Json.clamp(Prefs.upcoming(this), 0, Prefs.UPCOMING.length - 1)], new View.OnClickListener() {
            @Override public void onClick(View v) {
                ui.choose("התראה לפני השעון (עם כפתור דילוג)", Prefs.UPCOMING_NAMES, Prefs.upcoming(SettingsActivity.this), new Ui.OnChoose() {
                    @Override public void onChoose(int i) { Prefs.setUpcoming(SettingsActivity.this, i); done(); }
                });
            }
        });

        list.addView(ui.section("גיבוי"));
        String[] info = Backup.info(this);
        Dialogs.row(ui, list, "גיבוי עכשיו", Backup.file(this).getAbsolutePath(), new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    Backup.save(SettingsActivity.this);
                    Toast.makeText(SettingsActivity.this, "נשמר", Toast.LENGTH_SHORT).show();
                } catch (Throwable t) {
                    ui.message("הגיבוי נכשל", String.valueOf(t.getMessage()));
                }
                fill();
            }
        });
        Dialogs.row(ui, list, "שחזור מגיבוי", info == null ? "אין גיבוי" : info[0] + " שעונים, " + info[1], new View.OnClickListener() {
            @Override public void onClick(View v) { restore(); }
        });
        Dialogs.row(ui, list, "שחזור מקובץ אחר", "בחירת קובץ גיבוי, למשל מ-Documents/Ozer אחרי התקנה מחדש", new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (!SharedBackup.pick(SettingsActivity.this, REQ_RESTORE_FILE)) {
                    ui.message("שחזור", "אין במכשיר אפליקציה לבחירת קבצים.");
                }
            }
        });
        Dialogs.row(ui, list, "גיבוי אוטומטי אחרי כל שינוי", Dialogs.onOff(Prefs.autoBackup(this)), new View.OnClickListener() {
            @Override public void onClick(View v) { Prefs.setAutoBackup(SettingsActivity.this, !Prefs.autoBackup(SettingsActivity.this)); done(); }
        });

        list.addView(ui.section("מראה"));
        Dialogs.row(ui, list, "ערכת צבע", Ui.PALETTE_NAMES[Json.clamp(Prefs.palette(this), 0, Ui.PALETTE_NAMES.length - 1)], new View.OnClickListener() {
            @Override public void onClick(View v) {
                ui.choose("ערכת צבע", Ui.PALETTE_NAMES, Prefs.palette(SettingsActivity.this), new Ui.OnChoose() {
                    @Override public void onChoose(int i) { Prefs.setPalette(SettingsActivity.this, i); done(); }
                });
            }
        });
        Dialogs.row(ui, list, "מצב תצוגה", Prefs.MODE_NAMES[Json.clamp(Prefs.mode(this), 0, 2)], new View.OnClickListener() {
            @Override public void onClick(View v) {
                ui.choose("מצב תצוגה", Prefs.MODE_NAMES, Prefs.mode(SettingsActivity.this), new Ui.OnChoose() {
                    @Override public void onChoose(int i) { Prefs.setMode(SettingsActivity.this, i); done(); }
                });
            }
        });
        Dialogs.row(ui, list, "גודל טקסט", Prefs.SIZE_NAMES[Json.clamp(Prefs.textSize(this), 0, 2)], new View.OnClickListener() {
            @Override public void onClick(View v) {
                ui.choose("גודל טקסט", Prefs.SIZE_NAMES, Prefs.textSize(SettingsActivity.this), new Ui.OnChoose() {
                    @Override public void onChoose(int i) { Prefs.setTextSize(SettingsActivity.this, i); done(); }
                });
            }
        });
        Dialogs.row(ui, list, "שורת המקשים בתחתית", Prefs.hideKeyHints(this) ? "מוסתרת" : "מוצגת", new View.OnClickListener() {
            @Override public void onClick(View v) { Prefs.setHideKeyHints(SettingsActivity.this, !Prefs.hideKeyHints(SettingsActivity.this)); done(); }
        });

        list.addView(ui.section("השעון המקורי של הטלפון"));
        Root.settingsRows(this, ui, list, new Runnable() {
            @Override public void run() { fill(); }
        });

        list.addView(ui.section("עדכון ומידע"));
        Dialogs.row(ui, list, "עדכון גרסה", "הגרסה המותקנת: " + Updater.current(this), new View.OnClickListener() {
            @Override public void onClick(View v) { Updater.manualCheck(SettingsActivity.this, ui); }
        });
        Dialogs.row(ui, list, "בדיקת עדכונים אוטומטית", Dialogs.onOff(Prefs.autoUpdate(this)), new View.OnClickListener() {
            @Override public void onClick(View v) { Prefs.setAutoUpdate(SettingsActivity.this, !Prefs.autoUpdate(SettingsActivity.this)); done(); }
        });
        Dialogs.row(ui, list, "אודות", "", new View.OnClickListener() {
            @Override public void onClick(View v) { about(); }
        });

        if (focusIndex >= 0) {
            View t = list.getChildAt(Math.min(focusIndex, list.getChildCount() - 1));
            if (t != null && t.isFocusable()) t.requestFocus();
        }
    }

    /** אחרי שינוי הגדרה: גיבוי ותזמון מחדש (עיר, התראה לפני), ובנייה מחדש אם המראה השתנה. */
    private void done() {
        Clock.changed(this);
        if (!Prefs.looksKey(this).equals(looks)) {
            rebuild();
        } else {
            fill();
        }
    }

    /** בנייה מחדש (מראה חדש) בלי לאבד את מקום המיקוד. */
    private void rebuild() {
        View f = getCurrentFocus();
        keepFocus = f != null && f.getParent() == list ? list.indexOfChild(f) : -1;
        build();
    }

    private void chooseSound(final int req, String current) {
        int sel = "-".equals(current) ? 2 : current == null || current.length() == 0 ? 0 : 1;
        ui.choose("צליל", new String[]{"צליל ההשכמה של המערכת", "בחירת צליל...", "בלי צליל"}, sel, new Ui.OnChoose() {
            @Override public void onChoose(int i) {
                if (i == 1) {
                    EditActivity.pickSound(SettingsActivity.this, null, req);
                    return;
                }
                String uri = i == 0 ? "" : "-";
                if (req == REQ_DEF_SOUND) Prefs.setDefSound(SettingsActivity.this, uri, "");
                else Prefs.setTimerSound(SettingsActivity.this, uri, "");
                done();
            }
        });
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK) return;
        if (req == REQ_RESTORE_FILE) {
            if (data == null || data.getData() == null) return;
            try {
                String text = SharedBackup.readPicked(this, data.getData());
                Backup.parse(text); // בדיקה לפני שמציגים את אפשרויות השחזור
                restoreMode(text);
            } catch (Throwable t) {
                ui.message("השחזור נכשל", String.valueOf(t.getMessage()));
            }
            return;
        }
        String[] s = EditActivity.soundResult(this, data);
        if (s == null) return;
        if (req == REQ_DEF_SOUND) Prefs.setDefSound(this, s[0], s[1]);
        else if (req == REQ_TIMER_SOUND) Prefs.setTimerSound(this, s[0], s[1]);
        done();
    }

    private void restore() {
        if (Backup.info(this) == null) {
            ui.message("שחזור", "לא נמצא גיבוי ב-" + Backup.file(this).getAbsolutePath()
                    + "\n\nאפשר לבחור קובץ ב\"שחזור מקובץ אחר\".");
            return;
        }
        final java.io.File prev = Backup.prevFile(this);
        final int prevCount = Backup.count(prev);
        if (prevCount < 0) {
            restoreMode(null);
            return;
        }
        String[] info = Backup.info(this);
        ui.choose("שחזור מגיבוי", new String[]{"הגיבוי האחרון (" + info[0] + " שעונים, " + info[1] + ")",
                "הגיבוי הקודם (" + prevCount + " שעונים)"}, -1, new Ui.OnChoose() {
            @Override public void onChoose(int i) {
                if (i == 0) {
                    restoreMode(null);
                    return;
                }
                try {
                    restoreMode(Files.readUtf8(prev));
                } catch (Throwable t) {
                    ui.message("השחזור נכשל", String.valueOf(t.getMessage()));
                }
            }
        });
    }

    /** text = null: הגיבוי הקבוע; אחרת טקסט של קובץ גיבוי אחר. */
    private void restoreMode(final String text) {
        ui.choose("שחזור מגיבוי", new String[]{"הוספה לשעונים הקיימים (בלי כפילויות)", "החלפת כל השעונים",
                "הוספה + שחזור ההגדרות"}, -1, new Ui.OnChoose() {
            @Override public void onChoose(final int i) {
                if (i != 1) {
                    doRestore(text, i);
                    return;
                }
                // החלפה מוחקת את כל השעונים הנוכחיים - רק אחרי אישור
                ui.confirm("החלפת כל השעונים", "כל השעונים הנוכחיים יימחקו ויוחלפו בשעונים מהגיבוי. להמשיך?",
                        "החלפה", "ביטול", new Runnable() {
                            @Override public void run() { doRestore(text, i); }
                        }, null);
            }
        });
    }

    private void doRestore(String text, int i) {
        try {
            int n = text == null ? Backup.restore(SettingsActivity.this, i == 1, i == 2)
                    : Backup.restoreText(SettingsActivity.this, text, i == 1, i == 2);
            Toast.makeText(SettingsActivity.this, "שוחזרו " + n + " שעונים", Toast.LENGTH_LONG).show();
            if (i == 2) rebuild();
            else fill();
        } catch (Throwable t) {
            ui.message("השחזור נכשל", String.valueOf(t.getMessage()));
        }
    }

    private void about() {
        ui.message("שעון " + Updater.current(this),
                "שעון מעורר וטיימרים בעברית, אופליין, מאנדרואיד 4.4.\n"
                        + "אפליקציה נלווית ל\"עוזר אישי\": כשהעוזר מותקן אפשר לנהל את השעונים בקול (\"מה השעון הבא\", "
                        + "\"אל תעיר אותי מחר\"). השעון עובד גם בלי העוזר.\n\n"
                        + "זמני היום: חישוב אסטרונומי כללי בגובה פני הים - לא תחליף ללוח זמנים מוסמך.", true);
    }
}
