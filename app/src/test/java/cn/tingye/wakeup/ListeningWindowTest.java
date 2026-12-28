package cn.tingye.wakeup;

import static org.junit.Assert.*;

import org.junit.Test;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

public final class ListeningWindowTest {
    private static final ZoneId SHANGHAI = ZoneId.of("Asia/Shanghai");
    private static final ListeningWindow NIGHT = new ListeningWindow(22 * 60, 7 * 60);

    private static long local(String time) {
        return LocalDateTime.parse(time).atZone(SHANGHAI).toInstant().toEpochMilli();
    }

    private static void expect(ListeningWindow window, String current, boolean active, String nextEdge) {
        ListeningWindow.Slot slot = window.at(local(current), SHANGHAI);
        assertEquals(active, slot.active);
        assertEquals(local(nextEdge), slot.nextChange());
        assertTrue(slot.nextChange() > local(current));
        assertTrue(slot.to > slot.from);
    }

    @Test public void nightCrossesMidnight() {
        expect(NIGHT, "2026-12-28T21:59:59.999", false, "2026-12-28T22:00");
        expect(NIGHT, "2026-12-28T22:00", true, "2026-12-29T07:00");
        expect(NIGHT, "2026-12-29T00:00", true, "2026-12-29T07:00");
        expect(NIGHT, "2026-12-29T06:59:59.999", true, "2026-12-29T07:00");
        expect(NIGHT, "2026-12-29T07:00", false, "2026-12-29T22:00");
        expect(NIGHT, "2026-12-29T12:00", false, "2026-12-29T22:00");
    }

    @Test public void captureGuardRejectsExpiredOrFutureInputEvenIfTheAlarmIsDelayed() {
        ListeningWindow.Slot slot = NIGHT.at(local("2026-12-28T22:30"), SHANGHAI);
        assertTrue(slot.active);
        assertFalse(slot.contains(local("2026-12-28T21:59:59.999")));
        assertTrue(slot.contains(local("2026-12-28T22:00")));
        assertTrue(slot.contains(local("2026-12-29T06:59:59.999")));
        assertFalse(slot.contains(local("2026-12-29T07:00")));
        assertFalse(slot.contains(local("2026-12-29T07:00:00.001")));
        assertFalse(slot.contains(local("2026-12-29T11:00")));
        assertFalse(slot.contains(local("2026-12-29T22:30")));
    }

    @Test public void shortNapWithoutMidnight() {
        ListeningWindow nap = new ListeningWindow(13 * 60 + 3, 14 * 60 + 19);
        expect(nap, "2026-07-01T09:00", false, "2026-07-01T13:03");
        expect(nap, "2026-07-01T13:03", true, "2026-07-01T14:19");
        expect(nap, "2026-07-01T14:19", false, "2026-07-02T13:03");
        expect(nap, "2026-07-01T23:50", false, "2026-07-02T13:03");
    }

    @Test public void midnightEndAndYearBoundary() {
        ListeningWindow evening = new ListeningWindow(23 * 60 + 59, 0);
        expect(evening, "2026-12-31T23:59", true, "2027-01-01T00:00");
        expect(evening, "2027-01-01T00:00", false, "2027-01-01T23:59");
        ListeningWindow early = new ListeningWindow(0, 5);
        expect(early, "2027-01-01T00:00", true, "2027-01-01T00:05");
        expect(early, "2027-01-01T00:05", false, "2027-01-02T00:00");
    }

    @Test public void timezoneChangeReevaluatesWallClock() {
        long instant = Instant.parse("2026-08-23T15:00:00Z").toEpochMilli();
        assertTrue(NIGHT.at(instant, SHANGHAI).active);
        assertFalse(NIGHT.at(instant, ZoneId.of("Europe/London")).active);
    }

    @Test public void springAndAutumnHaveEightAndTenHours() {
        ZoneId zone = ZoneId.of("America/New_York");
        for (String date : new String[]{"2026-03-08", "2026-11-01"}) {
            long t = Instant.parse(date + "T06:00:00Z").toEpochMilli();
            ListeningWindow.Slot slot = NIGHT.at(t, zone);
            assertTrue(slot.active);
            assertEquals(date.contains("-03-") ? 8 : 10, Duration.ofMillis(slot.to - slot.from).toHours());
        }
    }

    @Test public void everyMinuteMatchesLocalTimePolicy() {
        long t = local("2026-03-18T00:00");
        for (int start : new int[]{0, 1, 510, 760, 1310, 1439}) {
            for (int end : new int[]{0, 5, 380, 882, 1439}) {
                if (start == end) continue;
                ListeningWindow window = new ListeningWindow(start, end);
                for (int m = 0; m < 1440; m++) {
                    boolean expected = start < end ? start <= m && m < end : start <= m || m < end;
                    assertEquals(expected, window.at(t + m * 60000L, SHANGHAI).active);
                }
            }
        }
    }

    @Test public void labelsIncludeOvernightAndLeadingZeroes() {
        assertEquals("22:00 – 07:00", NIGHT.shortLabel());
        assertEquals("00:01 – 00:05", new ListeningWindow(1,5).shortLabel());
        assertEquals("00:00", ListeningWindow.time(0));
        assertEquals("23:59", ListeningWindow.time(1439));
    }

    @Test(expected=IllegalArgumentException.class) public void zeroLengthCannotBecomeAllDay() {
        new ListeningWindow(60, 60);
    }

    @Test(expected=IllegalArgumentException.class) public void invalidMinuteRejected() {
        new ListeningWindow(100, 1440);
    }
}
