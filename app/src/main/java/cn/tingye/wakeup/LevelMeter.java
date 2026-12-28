package cn.tingye.wakeup;

/** Mono signed PCM16 to dBFS. The two filter states are the only sample history. */
final class LevelMeter {
    private final double coefficient;
    private double lastInput;
    private double lastOutput;

    LevelMeter(int sampleRate) {
        // Gentle high-pass to reduce DC, handling noise and very low rumble.
        coefficient = Math.exp(-2.0 * Math.PI * 85.0 / sampleRate);
    }

    double measure(short[] frame) {
        double energy = 0;
        double previous = lastInput;
        double filtered = lastOutput;
        for (short sample : frame) {
            filtered = coefficient * (filtered + sample - previous);
            energy += filtered * filtered;
            previous = sample;
        }
        lastInput = previous;
        lastOutput = filtered;
        double rmsSquared = energy / (frame.length * 32768.0 * 32768.0);
        return 10 * Math.log10(Math.max(1e-10, rmsSquared));
    }
}
