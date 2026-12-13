package il.ozerishi.clock;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

/** טיימרים מתוזמנים בנפרד מהשעונים (Scheduler.nextTimerEnd): רק טיימר שרץ נחשב. */
public class SchedulerTest {
    private static Timer timer(int state, long endAt) {
        Timer t = new Timer();
        t.state = state;
        t.endAt = endAt;
        return t;
    }

    @Test public void noTimers() {
        assertEquals(0, Scheduler.nextTimerEnd(new ArrayList<Timer>()));
    }

    @Test public void earliestRunningTimer() {
        List<Timer> l = new ArrayList<>();
        l.add(timer(Timer.RUNNING, 5000));
        l.add(timer(Timer.RUNNING, 3000));
        l.add(timer(Timer.RUNNING, 9000));
        assertEquals(3000, Scheduler.nextTimerEnd(l));
    }

    @Test public void pausedAndFiredIgnored() {
        List<Timer> l = new ArrayList<>();
        l.add(timer(Timer.PAUSED, 1000));
        l.add(timer(Timer.FIRED, 2000));
        assertEquals(0, Scheduler.nextTimerEnd(l));
        l.add(timer(Timer.RUNNING, 7000));
        assertEquals(7000, Scheduler.nextTimerEnd(l));
    }
}
