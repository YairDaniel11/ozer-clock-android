package il.ozerishi.clock;

/**
 * ימי מנוחה לפי הלוח העברי (מנהג ארץ ישראל): שבת, יום טוב וחול המועד.
 * yomTov/restDay מועתקים מ-Shabbat של ozer-ishi-android, commit 9f4977b (נבדקו שם ב-ShabbatTest).
 */
final class RestDays {
    private RestDays() { }

    /** יום טוב בארץ ישראל: ר"ה (2 ימים), יוה"כ, סוכות, שמיני עצרת, פסח ראשון ושביעי, שבועות. */
    static boolean yomTov(long rd) {
        int y = HebDate.yearOf(rd);
        int n = HebDate.nisan(y);
        return rd == HebDate.rdOf(y, 1, 1) || rd == HebDate.rdOf(y, 1, 2) || rd == HebDate.rdOf(y, 1, 10)
                || rd == HebDate.rdOf(y, 1, 15) || rd == HebDate.rdOf(y, 1, 22)
                || rd == HebDate.rdOf(y, n, 15) || rd == HebDate.rdOf(y, n, 21) || rd == HebDate.rdOf(y, n + 2, 6);
    }

    /** שבת (RD%7==6) או יום טוב. */
    static boolean restDay(long rd) {
        return rd % 7 == 6 || yomTov(rd);
    }

    /** חול המועד בארץ ישראל: ט"ז-כ"א בתשרי, ט"ז-כ' בניסן (כולל חול המועד שחל בשבת - אז הוא גם יום מנוחה). */
    static boolean cholHamoed(long rd) {
        int y = HebDate.yearOf(rd);
        long sukkot = HebDate.rdOf(y, 1, 16);
        long pesach = HebDate.rdOf(y, HebDate.nisan(y), 16);
        return (rd >= sukkot && rd <= sukkot + 5) || (rd >= pesach && rd <= pesach + 4);
    }

    /** האם שעון עם noRest לא יצלצל ביום הזה. */
    static boolean skipped(long rd, boolean cholHamoedToo) {
        return restDay(rd) || (!cholHamoedToo && cholHamoed(rd));
    }
}
