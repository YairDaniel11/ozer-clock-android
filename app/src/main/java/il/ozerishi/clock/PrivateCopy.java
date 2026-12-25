package il.ozerishi.clock;

/**
 * הרשאות לקבצים שהועתקו ב-root מאפליקציה אחרת (גיבוי של האפליקציה המקורית ל-Ozer/originals).
 * במקום chmod -R 777 (כל אפליקציה במכשיר יכולה לקרוא ולשנות את בסיסי הנתונים שהועתקו):
 * הבעלות עוברת לאפליקציה שלנו, תיקיות 700 וקבצים 600. אם chown לא נתמך (למשל באחסון המשותף /sdcard,
 * שם ההרשאות מדומות ממילא), נשארת קריאה בלבד לאחרים (755/644), אבל אף פעם לא כתיבה.
 * עומק 2 מתחת לתיקייה (originals/חבילה/databases/קובץ). מקור: ozer-common.
 */
final class PrivateCopy {
    private PrivateCopy() { }

    /** פקודת shell (mksh/toybox, גם אנדרואיד 4.4). quotedDir = הנתיב כבר עטוף במירכאות בודדות. */
    static String shell(String quotedDir, int uid) {
        String u = uid + ":" + uid;
        return "for x in " + quotedDir + " " + quotedDir + "/* " + quotedDir + "/*/*; do "
                + "[ -e \"$x\" ] || continue; "
                + "if chown " + u + " \"$x\" 2>/dev/null; then m=600; [ -d \"$x\" ] && m=700; "
                + "else m=644; [ -d \"$x\" ] && m=755; fi; "
                + "chmod $m \"$x\" 2>/dev/null; done";
    }
}
