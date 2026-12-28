package cn.tingye.wakeup;

/**
 * One input is one 20 ms audio frame. Clock comes from captured samples, so
 * buffering and scheduling jitter do not split a sustained sound into bursts.
 * No audio is retained. A single, uninterrupted sound can only score once.
 */
final class BurstDetector {
    static final int FRAME_MS = 20;
    static final int REQUIRED_MS = 240;
    static final int PAUSE_MS = 400;
    private static final int MAX_BRIDGE_MS = 80;
    private static final int HYSTERESIS_DB = 5;

    private final Rule rule;
    private final long[] events = new long[Rule.MAX_COUNT];
    private long elapsed;
    private int count;
    private int loudMs;
    private int gapMs;
    private int quietMs;
    private boolean latched;

    BurstDetector(Rule rule) {
        this.rule = rule;
    }

    /** True only on the frame that completes a qualifying group. */
    boolean accept(double db) {
        elapsed += FRAME_MS;
        while (count > 0 && elapsed - events[0] > rule.seconds * 1000L) {
            System.arraycopy(events, 1, events, 0, --count);
        }

        if (latched) {
            quietMs = db < rule.thresholdDb - HYSTERESIS_DB ? quietMs + FRAME_MS : 0;
            if (quietMs >= PAUSE_MS) {
                latched = false;
                quietMs = 0;
            }
            return false;
        }

        if (db >= rule.thresholdDb) {
            loudMs += FRAME_MS;
        } else if (loudMs != 0) {
            // A few unvoiced frames within a syllable are fine. They do not
            // contribute to the loud time, and the gap budget never resets
            // until we start a new candidate.
            gapMs += FRAME_MS;
            if (gapMs > MAX_BRIDGE_MS) {
                loudMs = gapMs = 0;
            }
        }
        if (loudMs < REQUIRED_MS) return false;

        latched = true;
        loudMs = gapMs = 0;
        if (count == rule.times) {
            // The rehearsal can continue showing the latest, already-full group.
            System.arraycopy(events, 1, events, 0, --count);
        }
        events[count++] = elapsed;
        return count == rule.times;
    }

    int count() { return count; }

    boolean waitingForQuiet() { return latched; }
}
