package cn.tingye.wakeup;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Locale;

/** Local wall-clock schedule. Start inclusive, end exclusive. No fixed 24-hour repeats. */
final class ListeningWindow {
    static final int DEFAULT_START = 22 * 60;
    static final int DEFAULT_END = 7 * 60;
    final int start;
    final int end;

    ListeningWindow(int startMinute, int endMinute) {
        if (startMinute < 0 || startMinute >= 1440 || endMinute < 0 || endMinute >= 1440
                || startMinute == endMinute) {
            throw new IllegalArgumentException("Start and end must be distinct minutes of a day");
        }
        start = startMinute;
        end = endMinute;
    }

    static String time(int minute) {
        return String.format(Locale.ROOT, "%02d:%02d", minute / 60, minute % 60);
    }

    String shortLabel() { return time(start) + " – " + time(end); }

    String fullLabel() { return time(start) + " 至 " + (end < start ? "次日 " : "") + time(end); }

    private long instant(LocalDate day, int minutes, ZoneId zone, boolean closing) {
        ZonedDateTime value = day.atTime(minutes / 60, minutes % 60).atZone(zone);
        if (closing) value = value.withLaterOffsetAtOverlap();
        return value.toInstant().toEpochMilli();
    }

    Slot at(long now, ZoneId zone) {
        LocalDate today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate();
        for (int shift = -1; shift <= 3; shift++) {
            LocalDate day = today.plusDays(shift);
            long from = instant(day, start, zone, false);
            long to = instant(end < start ? day.plusDays(1) : day, end, zone, true);
            // A short interval may disappear during a daylight-saving clock change.
            if (to <= from || now >= to) continue;
            return new Slot(now >= from, from, to);
        }
        throw new IllegalStateException("No valid next local window");
    }

    Slot now() { return at(System.currentTimeMillis(), ZoneId.systemDefault()); }

    static final class Slot {
        final boolean active;
        final long from;
        final long to;
        Slot(boolean active, long from, long to) {
            this.active = active;
            this.from = from;
            this.to = to;
        }
        boolean contains(long timestamp) { return from <= timestamp && timestamp < to; }
        long nextChange() { return active ? to : from; }
    }
}
