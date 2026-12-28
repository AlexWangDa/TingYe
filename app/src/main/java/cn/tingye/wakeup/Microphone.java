package cn.tingye.wakeup;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.AudioRecordingConfiguration;
import android.media.MediaRecorder;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;

import java.util.Arrays;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Shared input path for the foreground service and the foreground-only test.
 * Only levels, counts and input health are published. All PCM buffers are
 * short-lived, reused in memory on the capture thread, and cleared on close.
 */
final class Microphone implements AutoCloseable {
    enum Health { OPENING, READY, MUTED, UNAVAILABLE, NO_PERMISSION }

    interface Listener {
        void healthChanged(Microphone source, Health health);
        void triggered(Microphone source);
        default void windowEnded(Microphone source) { }
    }

    private enum Outcome { CLOSED, EXPIRED, TRIGGERED, RETRY }
    private static final ExecutorService CAPTURE = Executors.newSingleThreadExecutor(r ->
            new Thread(r, "TingYe-Microphone"));
    private static final int CHANNEL = AudioFormat.CHANNEL_IN_MONO;
    private static final int ENCODING = AudioFormat.ENCODING_PCM_16BIT;
    private static final int FRAMES_PER_READ = 5;

    private final Context context;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final boolean rehearsal;
    private volatile Rule rule;
    private volatile ListeningWindow.Slot slot;
    private volatile boolean closed;
    private volatile Health health = Health.OPENING;
    private volatile double db = -100;
    private volatile int count;
    private volatile boolean latched;

    Microphone(Context context, Rule rule, boolean rehearsal, Listener listener) {
        this.context = context.getApplicationContext();
        this.rule = rule;
        this.rehearsal = rehearsal;
        this.listener = listener;
    }

    void start() { CAPTURE.execute(this::run); }

    void apply(Rule next) { rule = next; }
    void restrictTo(ListeningWindow.Slot slot) { this.slot = slot; }
    private boolean expired() {
        ListeningWindow.Slot current = slot;
        return current != null && !current.contains(System.currentTimeMillis());
    }
    Health health() { return health; }
    double level() { return db; }
    int count() { return count; }
    boolean waitingForQuiet() { return latched; }

    @Override public void close() { closed = true; }

    private void report(Health next) {
        if (health == next || closed) return;
        health = next;
        if (next != Health.READY) clearReading();
        main.post(() -> {
            if (!closed) listener.healthChanged(this, next);
        });
    }

    private void clearReading() {
        db = -100;
        latched = false;
        count = 0;
    }

    private void run() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO);
        while (!closed) {
            if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                report(Health.NO_PERMISSION);
                return;
            }
            AudioRecord recorder = null;
            Outcome outcome = Outcome.RETRY;
            try {
                if (expired()) outcome = Outcome.EXPIRED;
                else {
                    recorder = openRecorder();
                    if (recorder != null) outcome = read(recorder);
                }
            } catch (SecurityException lostPermission) {
                report(Health.NO_PERMISSION);
                return;
            } catch (RuntimeException deviceError) {
                // Some devices invalidate an AudioRecord after a route change
                // or call. Release the old instance and retry, visibly.
            } finally {
                release(recorder);
            }
            // Post only after stop/release. The player can never start while
            // this recorder is still holding the microphone.
            if (closed || outcome == Outcome.CLOSED) return;
            if (outcome == Outcome.EXPIRED) {
                main.post(() -> { if (!closed) listener.windowEnded(this); });
                return;
            }
            if (outcome == Outcome.TRIGGERED) {
                main.post(() -> { if (!closed) listener.triggered(this); });
                return;
            }
            report(Health.UNAVAILABLE);
            for (int i = 0; !closed && !expired() && i < 30; i++) SystemClock.sleep(100);
        }
    }

    @SuppressLint("MissingPermission") // Checked before every attempt in run().
    private AudioRecord openRecorder() {
        for (int source : new int[]{MediaRecorder.AudioSource.VOICE_RECOGNITION, MediaRecorder.AudioSource.MIC}) {
            for (int rate : new int[]{16000, 48000, 44100}) {
                if (closed || expired()) return null;
                int min = AudioRecord.getMinBufferSize(rate, CHANNEL, ENCODING);
                if (min <= 0) continue;
                AudioRecord candidate = null;
                boolean accepted = false;
                try {
                    candidate = new AudioRecord(source, rate, CHANNEL, ENCODING, Math.max(min * 2, rate));
                    if (candidate.getState() != AudioRecord.STATE_INITIALIZED) continue;
                    candidate.startRecording();
                    if (candidate.getRecordingState() == AudioRecord.RECORDSTATE_RECORDING) {
                        accepted = true;
                        return candidate;
                    }
                } catch (IllegalArgumentException | IllegalStateException unsupported) {
                    // Try the next supported input format.
                } finally {
                    if (!accepted) release(candidate);
                }
            }
        }
        return null;
    }

    private static void release(AudioRecord recorder) {
        if (recorder == null) return;
        try { recorder.stop(); } catch (RuntimeException ignored) { }
        try { recorder.release(); } catch (RuntimeException ignored) { }
    }

    private Outcome read(AudioRecord recorder) {
        final int rate = recorder.getSampleRate();
        final int samples = rate * BurstDetector.FRAME_MS / 1000;
        final short[] frame = new short[samples];
        final short[] block = new short[samples * FRAMES_PER_READ];
        final AudioManager audio = context.getSystemService(AudioManager.class);
        LevelMeter meter = new LevelMeter(rate);
        Rule current = rule;
        BurstDetector detector = new BurstDetector(current);
        long lastData = SystemClock.elapsedRealtime();
        long lastCheck = -1000;
        int offset = 0;
        int zeroBlocks = 0;
        boolean silenced = false;
        try {
            while (!closed) {
                // The Handler runs on uptime and an inexact alarm can be
                // deferred in Doze. Enforce the same local window on input.
                if (expired()) return Outcome.EXPIRED;
                // Non-blocking reads let stop and route changes take effect even
                // on drivers which stop returning data altogether.
                int got = recorder.read(block, offset, block.length - offset, AudioRecord.READ_NON_BLOCKING);
                long now = SystemClock.elapsedRealtime();
                if (closed) return Outcome.CLOSED;
                if (got < 0 || now - lastData > 4000) return Outcome.RETRY;
                if (got > 0) {
                    offset += got;
                    if (now - lastData > 600) {
                        detector = new BurstDetector(current);
                        meter = new LevelMeter(rate);
                        clearReading();
                    }
                    lastData = now;
                }
                if (offset < block.length) {
                    SystemClock.sleep(Math.max(6, (block.length - offset) * 1000L / rate));
                    continue;
                }
                offset = 0;
                if (now - lastCheck >= 500) {
                    lastCheck = now;
                    silenced = audio != null && audio.isMicrophoneMute();
                    if (Build.VERSION.SDK_INT >= 29) {
                        AudioRecordingConfiguration cfg = recorder.getActiveRecordingConfiguration();
                        silenced |= cfg != null && cfg.isClientSilenced();
                    }
                }
                boolean noSignal = true;
                for (short value : block) {
                    if (value != 0) { noSignal = false; break; }
                }
                zeroBlocks = noSignal ? Math.min(zeroBlocks + 1, 40) : 0;
                if (silenced || zeroBlocks >= 30) {
                    report(Health.MUTED);
                    continue;
                }
                if (current != rule || health != Health.READY) {
                    current = rule;
                    detector = new BurstDetector(current);
                    meter = new LevelMeter(rate);
                    clearReading();
                    report(Health.READY);
                }
                double peak = -100;
                for (int i = 0; i < block.length; i += samples) {
                    System.arraycopy(block, i, frame, 0, samples);
                    double rms = meter.measure(frame);
                    peak = Math.max(peak, rms);
                    if (detector.accept(rms) && !rehearsal) {
                        count = detector.count();
                        db = peak;
                        return Outcome.TRIGGERED;
                    }
                }
                db = peak;
                count = detector.count();
                latched = detector.waitingForQuiet();
            }
            return Outcome.CLOSED;
        } finally {
            Arrays.fill(block, (short) 0);
            Arrays.fill(frame, (short) 0);
        }
    }
}
