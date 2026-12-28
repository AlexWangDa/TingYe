package cn.tingye.wakeup;

import org.junit.Test;
import java.util.Random;
import static org.junit.Assert.*;

public final class BurstDetectorTest {
    private BurstDetector detector = new BurstDetector(Rule.DEFAULT);
    private int triggers;

    private void input(int ms, double db) {
        assertEquals(0, ms % BurstDetector.FRAME_MS);
        for (int time = 0; time < ms; time += BurstDetector.FRAME_MS) {
            if (detector.accept(db)) triggers++;
        }
    }

    private void sound() { input(400, -18); }
    private void pause() { input(500, -56); }

    @Test public void settingsDefaultAndBounds() {
        assertEquals(3, Rule.DEFAULT.times);
        assertEquals(10, Rule.DEFAULT.seconds);
        assertEquals(-30, Rule.DEFAULT.thresholdDb);
        Rule min = new Rule(0, -5, -200);
        assertEquals(2, min.times);
        assertEquals(5, min.seconds);
        assertEquals(-10, min.thresholdDb);
        Rule max = new Rule(200, 100, 1000);
        assertEquals(6, max.times);
        assertEquals(30, max.seconds);
        assertEquals(-50, max.thresholdDb);
    }

    @Test public void threeSeparateSoundsTriggerOnThirdOnly() {
        sound(); pause(); sound(); pause();
        assertEquals(0, triggers);
        assertEquals(2, detector.count());
        input(220, -18);
        assertEquals(0, triggers);
        input(20, -18);
        assertEquals(1, triggers);
        assertEquals(3, detector.count());
        input(3000, -18);
        assertEquals(1, triggers);
    }

    @Test public void oneLongShoutIsNeverRepeatedEvenAcrossWindowBoundary() {
        input(2000, -18);
        assertTrue(detector.waitingForQuiet());
        assertEquals(1, detector.count());
        input(60000, -18);
        assertEquals(0, detector.count());
        assertEquals(0, triggers);
        pause(); sound();
        assertEquals(1, detector.count());
    }

    @Test public void impulsesAndShortNoiseAreDiscarded() {
        for (int i = 0; i < 40; i++) {
            input(60, -1); input(1500,-45);
            input(220, -12); input(200,-68);
        }
        assertEquals(0, detector.count());
        assertEquals(0, triggers);
    }

    @Test public void aFewQuietFramesCanOccurInsideASyllable() {
        input(120,-20); input(80,-60); input(120,-20);
        assertEquals(1, detector.count());
        pause(); input(120,-20); input(100,-60); input(120,-20);
        assertEquals(1, detector.count());
    }

    @Test public void fluctuatingVoiceIsOneSoundUntilItActuallyDrops() {
        sound(); input(380,-60); sound(); input(800,-31); sound();
        assertEquals(1, detector.count());
        input(400,-40); sound(); input(400,-40); sound();
        assertEquals(1, triggers);
    }

    @Test public void expiredSoundFallsOutOfRollingWindow() {
        input(240,-15); input(8340,-60); input(240,-15);
        input(1200,-60); input(240,-15);
        assertEquals(0, triggers);
        assertEquals(2, detector.count());
        pause(); sound();
        assertEquals(1, triggers);
        input(10500, -60);
        assertEquals(0, detector.count());
    }

    @Test public void inclusiveWindowAndThreshold() {
        detector = new BurstDetector(new Rule(2, 5, 50));
        input(240,-30); input(4760,-60); input(240,-30);
        assertEquals(1, triggers);
        detector = new BurstDetector(new Rule(2, 5, 50));
        input(240,-30); input(4780,-60); input(240,-30);
        assertEquals(1, triggers);
    }

    @Test public void veryLongNightOfLowNoiseDoesNotFire() {
        Random random = new Random(509);
        for (int i = 0; i < 50 * 60 * 60 * 12; i++) {
            if (detector.accept(-33 - random.nextDouble() * 48)) triggers++;
        }
        assertEquals(0, triggers);
    }

    @Test public void sensitivityChangesTheActualThreshold() {
        input(400,-38); pause(); input(400,-38);
        assertEquals(0, detector.count());
        detector = new BurstDetector(new Rule(2,10,85));
        input(400,-38); pause(); input(400,-38);
        assertEquals(1, triggers);
    }

    @Test public void highestRequiredCountNeverOverflows() {
        detector = new BurstDetector(new Rule(6, 30, 50));
        for (int i = 0; i < 200; i++) {
            sound(); pause();
            assertEquals(Math.min(i+1, 6), detector.count());
        }
        assertEquals(195, triggers);
    }

    @Test public void recordedFramesAtCommonSampleRatesFollowTheSameRule() {
        for (int rate : new int[]{16000, 44100, 48000}) {
            LevelMeter meter = new LevelMeter(rate);
            detector = new BurstDetector(Rule.DEFAULT);
            triggers = 0;
            short[] samples = new short[rate / 50];
            for (int frame = 0; frame < 180; frame++) {
                // Independent test tone, with silence and a DC offset.
                for (int i = 0; i < samples.length; i++) {
                    samples[i] = (short) (530 + (frame % 60 < 20 ?
                            6600 * Math.sin(2.0 * Math.PI * 400 * i / rate) : 0));
                }
                double db = meter.measure(samples);
                if (frame == 2) assertEquals(-17.3, db, 0.6);
                if (frame == 26) assertTrue(db < -80);
                if (detector.accept(db)) triggers++;
            }
            assertEquals(1, triggers);
        }
    }

    @Test public void silenceAndClippingRemainFinite() {
        LevelMeter meter = new LevelMeter(16000);
        short[] block = new short[320];
        assertEquals(-100.0, meter.measure(block), 0.01);
        for(int i=0; i<block.length; i++) block[i] = (i%2==0) ? Short.MAX_VALUE : Short.MIN_VALUE;
        double result = meter.measure(block);
        assertTrue(result <= 0 && result > -1);
    }
}
