package cn.tingye.wakeup;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.io.IOException;

/** One local player, always controlled on the main thread. Alarm and preview use the same audio route. */
final class WakePlayer implements AutoCloseable {
    interface Listener {
        void onPlayback(int message, boolean failed);
    }

    static final AudioAttributes ALARM_AUDIO = new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build();

    private final Handler main = new Handler(Looper.getMainLooper());
    private final AudioManager audio;
    private final Context context;
    private final AudioFocusRequest focus;
    private final Listener listener;
    private final boolean gradual;
    private MediaPlayer player;
    private boolean preparing;
    private boolean fallback;
    private boolean builtIn;
    private boolean hasFocus;
    private boolean ducked;
    private boolean closed;
    private long startedAt;
    private final Runnable prepareExpired = this::sourceFailed;
    private final Runnable tryFocus = this::requestFocus;
    private final Runnable adjust = this::fade;

    WakePlayer(Context context, Listener listener) {
        this.context = context.getApplicationContext();
        this.audio = context.getSystemService(AudioManager.class);
        this.listener = listener;
        gradual = new Preferences(context).gradual();
        focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(ALARM_AUDIO)
                .setOnAudioFocusChangeListener(this::focusChanged, main)
                .build();
    }

    void play(TrackLibrary.Track track) {
        if (closed) return;
        clearPlayer();
        builtIn = track.builtIn();
        preparing = true;
        startedAt = 0;
        MediaPlayer next = new MediaPlayer();
        player = next;
        try {
            next.setAudioAttributes(ALARM_AUDIO);
            if (builtIn) {
                try (AssetFileDescriptor fd = context.getResources().openRawResourceFd(track.resource)) {
                    if (fd == null) throw new IOException("Missing bundled sound");
                    next.setDataSource(fd.getFileDescriptor(), fd.getStartOffset(), fd.getLength());
                }
            } else {
                next.setDataSource(track.file.getAbsolutePath());
            }
            next.setLooping(true);
            next.setOnErrorListener((mp, what, extra) -> {
                if (mp == player) sourceFailed();
                return true;
            });
            next.setOnPreparedListener(mp -> {
                if (mp != player || closed) return;
                main.removeCallbacks(prepareExpired);
                preparing = false;
                requestFocus();
            });
            main.postDelayed(prepareExpired, 6000);
            next.prepareAsync();
        } catch (IOException | RuntimeException invalid) {
            sourceFailed();
        }
    }

    private void requestFocus() {
        if (closed || preparing || player == null) return;
        main.removeCallbacks(tryFocus);
        if (!hasFocus) {
            try {
                hasFocus = audio.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
            } catch (RuntimeException error) { hasFocus = false; }
        }
        if (hasFocus) startAudio();
        else {
            listener.onPlayback(R.string.focus_wait, false);
            main.postDelayed(tryFocus, 2000);
        }
    }

    private void focusChanged(int change) {
        if (closed || player == null || preparing) return;
        if (change == AudioManager.AUDIOFOCUS_GAIN) {
            main.removeCallbacks(tryFocus);
            hasFocus = true;
            ducked = false;
            startAudio();
        } else if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) {
            ducked = true;
            fade();
        } else {
            hasFocus = false;
            ducked = false;
            main.removeCallbacks(adjust);
            try { if (player.isPlaying()) player.pause(); } catch (RuntimeException ignored) { }
            listener.onPlayback(R.string.focus_lost, false);
            main.removeCallbacks(tryFocus);
            if (change == AudioManager.AUDIOFOCUS_LOSS) main.postDelayed(tryFocus, 2500);
        }
    }

    private void startAudio() {
        if (closed || player == null || preparing) return;
        try {
            if (startedAt == 0) startedAt = SystemClock.elapsedRealtime();
            setGain();
            player.start();
            main.removeCallbacks(adjust);
            main.postDelayed(adjust, 120);
            listener.onPlayback(fallback ? R.string.fallback : 0, false);
        } catch (RuntimeException invalid) {
            sourceFailed();
        }
    }

    private boolean setGain() {
        float t = Math.min(1f, (SystemClock.elapsedRealtime() - startedAt) / 6000f);
        float gain = (ducked ? 0.25f : 1f) * (gradual ? 0.18f + t * 0.82f : 1f);
        player.setVolume(gain, gain);
        return gradual && t < 1f;
    }

    private void fade() {
        main.removeCallbacks(adjust);
        if (closed || player == null || !hasFocus || preparing) return;
        try {
            if (setGain()) main.postDelayed(adjust, 120);
        } catch (RuntimeException invalid) {
            sourceFailed();
        }
    }

    private void sourceFailed() {
        if (closed) return;
        if (!builtIn) {
            fallback = true;
            play(TrackLibrary.DAWN);
        } else {
            close();
            listener.onPlayback(R.string.play_error, true);
        }
    }

    private void clearPlayer() {
        main.removeCallbacksAndMessages(null);
        MediaPlayer old = player;
        player = null;
        if (old != null) {
            try { old.release(); } catch (RuntimeException ignored) { }
        }
    }

    @Override public void close() {
        if (closed) return;
        closed = true;
        clearPlayer();
        try { audio.abandonAudioFocusRequest(focus); } catch (RuntimeException ignored) { }
    }
}
