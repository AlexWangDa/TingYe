package cn.tingye.wakeup;

/** Settings shared by the live monitor and the silent rehearsal. */
final class Rule {
    static final int MIN_COUNT = 2;
    static final int MAX_COUNT = 6;
    static final int MIN_SECONDS = 5;
    static final int MAX_SECONDS = 30;
    static final Rule DEFAULT = new Rule(3, 10, 50);

    final int times;
    final int seconds;
    final int sensitivity;
    final int thresholdDb;

    Rule(int times, int seconds, int sensitivity) {
        this.times = clamp(times, MIN_COUNT, MAX_COUNT);
        this.seconds = clamp(seconds, MIN_SECONDS, MAX_SECONDS);
        this.sensitivity = clamp(sensitivity, 0, 100);
        thresholdDb = -10 - Math.round(this.sensitivity * 0.4f);
    }

    String summary() {
        return seconds + " 秒内 " + times + " 次";
    }

    private static int clamp(int value, int lo, int hi) {
        return Math.max(lo, Math.min(hi, value));
    }
}
