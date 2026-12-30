package il.ozerishi.clock;

/**
 * שעון מעורר. מחלקה טהורה (בלי Context) - נבדקת ב-ScheduleTest.
 * השמירה לקובץ ב-Store, וההמרה ל-JSON ב-Json.
 */
final class Alarm {
    /** ימים: ביט לכל יום לפי Calendar.DAY_OF_WEEK (ראשון = 1 -> ביט 0). 0 = פעם אחת. */
    static final int SUN = 1, MON = 2, TUE = 4, WED = 8, THU = 16, FRI = 32, SAT = 64;
    static final int EVERY_DAY = 127, SUN_THU = SUN | MON | TUE | WED | THU, SUN_FRI = SUN_THU | FRI;

    int id;
    /** שעה קבועה; בשעון לפי זמני היום - השעה שחושבה למופע הבא (לתצוגה בלבד). */
    int hour = 6, minute;
    int days;
    /** לא לצלצל בשבת ובחג (לפי הלוח העברי, מנהג ארץ ישראל). "ימי חול בלבד" = כל יום + noRest. */
    boolean noRest;
    /** עם noRest: לצלצל גם בחול המועד. */
    boolean cholHamoed = true;
    String label = "";
    /** "" = צליל ההשכמה של המערכת, "-" = בלי צליל, אחרת URI. */
    String sound = "";
    String soundTitle = "";
    boolean vibrate = true;
    /** דקות נודניק; 0 = בלי נודניק. */
    int snooze = 10;
    /** השתקה אוטומטית אחרי X דקות צלצול; 0 = אף פעם. */
    int silence = 10;
    /** נודניק אוטומטי: כמה פעמים לחזור לבד כשלא עונים עד ההשתקה (0 = בלי). המרווח = snooze. */
    int repeats;
    /** Ring.M_* - מה לעשות בכל פרופיל צלצול (0 = לפי ההגדרה הכללית). */
    int ringMode;
    boolean enabled = true;
    /** שעון לפי זמני היום: אינדקס ב-Zmanim.NAMES, או -1 = שעה קבועה. */
    int zman = -1;
    /** דקות יחסית לזמן (שלילי = לפני). */
    int offset;
    /** דילוג: מופע בזמן הזה או לפניו לא יצלצל ("אל תעיר אותי מחר"). 0 = אין דילוג. */
    long skip;
    /** סוף הנודניק (0 = לא בנודניק). */
    long snoozeUntil;
    /** כמה נודניקים אוטומטיים נשארו לצלצול הנוכחי (מצב, לא הגדרה). מתאפס בכיבוי. */
    int repeatsLeft;
    /** המופע האחרון שהופעל - כדי לא לצלצל פעמיים על אותו מופע. */
    long lastFired;
    /** המופע הבא שתוזמן (0 = אין). מחושב ב-Scheduler. */
    long nextAt;
    long created;

    Alarm copy() {
        Alarm a = new Alarm();
        a.id = id;
        a.hour = hour;
        a.minute = minute;
        a.days = days;
        a.noRest = noRest;
        a.cholHamoed = cholHamoed;
        a.label = label;
        a.sound = sound;
        a.soundTitle = soundTitle;
        a.vibrate = vibrate;
        a.snooze = snooze;
        a.silence = silence;
        a.repeats = repeats;
        a.ringMode = ringMode;
        a.enabled = enabled;
        a.zman = zman;
        a.offset = offset;
        a.skip = skip;
        a.snoozeUntil = snoozeUntil;
        a.repeatsLeft = repeatsLeft;
        a.lastFired = lastFired;
        a.nextAt = nextAt;
        a.created = created;
        return a;
    }

    /** ההגדרות של השעון (בלי מזהה ומצב) - לשכפול ולהשוואה. */
    void copySettings(Alarm a) {
        hour = a.hour;
        minute = a.minute;
        days = a.days;
        noRest = a.noRest;
        cholHamoed = a.cholHamoed;
        label = a.label;
        sound = a.sound;
        soundTitle = a.soundTitle;
        vibrate = a.vibrate;
        snooze = a.snooze;
        silence = a.silence;
        repeats = a.repeats;
        ringMode = a.ringMode;
        zman = a.zman;
        offset = a.offset;
    }

    boolean once() {
        return days == 0;
    }

    /** מאפס את מצב התזמון אחרי שינוי בהגדרות (השעה הבאה תחושב מחדש). */
    void resetSchedule() {
        nextAt = 0;
        snoozeUntil = 0;
        repeatsLeft = 0;
        skip = 0;
    }
}
