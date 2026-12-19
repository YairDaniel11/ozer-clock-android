package il.ozerishi.clock;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** העתקת נתוני האפליקציה המקורית ב-root: בעלות שלנו ו-700/600, בלי 777. */
public class PrivateCopyTest {
    @Test public void ownerOnly() {
        String s = PrivateCopy.shell("'/sdcard/Ozer/originals/x'", 10123);
        assertFalse(s.contains("777"));
        assertFalse(s.contains("666"));
        assertTrue(s.contains("chown 10123:10123"));
        assertTrue(s.contains("m=700"));
        assertTrue(s.contains("m=600"));
        assertTrue(s.startsWith("for x in '/sdcard/Ozer/originals/x' '/sdcard/Ozer/originals/x'/* "));
    }
}
