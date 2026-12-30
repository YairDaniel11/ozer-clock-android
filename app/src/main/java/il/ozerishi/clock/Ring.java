package il.ozerishi.clock;

/**
 * מה עושה שעון שמצלצל, לפי פרופיל הצלצול של הטלפון (רגיל / רטט / שקט). בלי Context - נבדק ב-RingTest.
 * בפרופיל רגיל: צליל, ורטט אם הוגדר בשעון. בפרופיל רטט או שקט: לפי הבחירה של השעון, ואם היא "לפי
 * ההגדרה הכללית" - לפי ההגדרה הכללית לאותו פרופיל.
 */
final class Ring {
    private Ring() { }

    static final int SOUND = 1, VIBRATE = 2;

    /** בחירה לפרופיל (הגדרה כללית). */
    static final int P_NORMAL = 0, P_BOTH = 1, P_SOUND = 2, P_VIBRATE = 3, P_NONE = 4;
    static final String[] P_NAMES = {"כרגיל (צליל, ורטט אם הוגדר בשעון)", "צליל ורטט", "צליל בלבד", "רטט בלבד",
            "בלי צליל ובלי רטט (רק מסך)"};

    /** בחירה לשעון: 0 = לפי ההגדרה הכללית, אחרת כמו P_*. */
    static final int M_PROFILE = 0;
    static final String[] M_NAMES = {"לפי ההגדרה הכללית", "צליל ורטט", "צליל בלבד", "רטט בלבד", "בלי צליל ובלי רטט"};

    /** AudioManager.RINGER_MODE_* */
    static final int RINGER_SILENT = 0, RINGER_VIBRATE = 1, RINGER_NORMAL = 2;

    /** הכפתור המסומן בתחילת הצלצול (הגדרה כללית). */
    static final int KEY_DISMISS = 0, KEY_SNOOZE = 1;
    static final String[] KEY_NAMES = {"כיבוי", "נודניק"};

    /** האם להתחיל על "נודניק": רק בשעון שיש לו נודניק. בטיימר ובשעון בלי נודניק - תמיד על העצירה/הכיבוי. */
    static boolean startOnSnooze(int key, boolean timer, int snooze) {
        return key == KEY_SNOOZE && !timer && snooze > 0;
    }

    /**
     * נודניק אוטומטי: האם צלצול שהושתק בלי תגובה יחזור לבד. צריך שנשארו חזרות, שיש נודניק (המרווח),
     * ושיש השתקה אוטומטית (אחרת הצלצול לא נגמר מעצמו).
     */
    static boolean autoSnooze(int left, int snooze, int silence) {
        return left > 0 && snooze > 0 && silence > 0;
    }

    /** SOUND | VIBRATE לפי השעון, פרופיל הטלפון וההגדרות הכלליות. */
    static int decide(int alarmMode, boolean alarmVibrate, int ringer, int vibratePref, int silentPref) {
        int normal = SOUND | (alarmVibrate ? VIBRATE : 0);
        if (ringer != RINGER_SILENT && ringer != RINGER_VIBRATE) return normal;
        int choice = alarmMode != M_PROFILE ? alarmMode : ringer == RINGER_VIBRATE ? vibratePref : silentPref;
        switch (choice) {
            case P_BOTH: return SOUND | VIBRATE;
            case P_SOUND: return SOUND;
            case P_VIBRATE: return VIBRATE;
            case P_NONE: return 0;
            default: return normal;
        }
    }
}
