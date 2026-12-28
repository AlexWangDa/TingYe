package cn.tingye.wakeup;

import android.content.ContentResolver;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.media.MediaPlayer;
import android.net.Uri;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** File-picker imports, kept in the private, non-backed-up app directory. */
final class TrackLibrary {
    static final ExecutorService IO = Executors.newSingleThreadExecutor();
    static final int MINE = 4;
    static final Track DAWN = new Track("dawn", R.string.sound_dawn, R.raw.dawn, 2);
    static final Track[] SOUNDS = {
        new Track("piano", R.string.sound_piano, R.raw.piano, 0),
        new Track("guitar", R.string.sound_guitar, R.raw.guitar, 0),
        new Track("box", R.string.sound_box, R.raw.box, 0),
        new Track("harp", R.string.sound_harp, R.raw.harp, 0),
        new Track("birds", R.string.sound_birds, R.raw.birds, 1),
        new Track("sea", R.string.sound_sea, R.raw.sea, 1),
        new Track("stream", R.string.sound_stream, R.raw.stream, 1),
        new Track("chimes", R.string.sound_chimes, R.raw.chimes, 1),
        DAWN,
        new Track("bamboo", R.string.sound_bamboo, R.raw.bamboo, 2),
        new Track("bells", R.string.sound_bells, R.raw.bells, 2),
        new Track("synth", R.string.sound_synth, R.raw.synth, 2),
        new Track("fanfare", R.string.sound_fanfare, R.raw.fanfare, 3),
        new Track("spring", R.string.sound_spring, R.raw.spring, 3),
        new Track("horizon", R.string.sound_horizon, R.raw.horizon, 3),
        new Track("cadence", R.string.sound_cadence, R.raw.cadence, 3)
    };
    static final long MAX_BYTES = 100L * 1024 * 1024;
    private static final String SELECTED = "track";

    /** Only known, translated errors may be shown. Never expose provider paths in a toast. */
    static final class ImportFailure extends IOException {
        final int reason;
        ImportFailure(int reason) { this(reason, null); }
        ImportFailure(int reason, Throwable cause) {
            super("Cannot import sound (" + reason + ")", cause);
            this.reason = reason;
        }
    }

    static final class Track {
        final String id;
        private final int titleId;
        private final String filename;
        final File file;
        final int resource;
        final int category;
        Track(String id, int titleId, int resource, int category) {
            this.id = id;
            this.titleId = titleId;
            this.filename = null;
            this.resource = resource;
            this.category = category;
            this.file = null;
        }
        Track(String id, String title, File file) {
            this.id = id;
            this.titleId = 0;
            this.filename = title;
            this.file = file;
            this.category = MINE;
            this.resource = 0;
        }
        boolean builtIn() { return file == null; }

        String title(Context context) {
            if (builtIn()) return context.getString(titleId);
            return filename == null || filename.isEmpty() ? context.getString(R.string.local_music) : filename;
        }
    }

    private final Context context;
    private final SharedPreferences prefs;
    private final File folder;

    TrackLibrary(Context context) {
        this.context = context.getApplicationContext();
        prefs = new Preferences(context).store;
        folder = new File(context.getNoBackupFilesDir(), "tracks");
    }

    Track selected() {
        String id = prefs.getString(SELECTED, SOUNDS[0].id);
        for (Track builtIn : SOUNDS) if (builtIn.id.equals(id)) return builtIn;
        Track imported = get(id);
        if (imported != null) return imported;
        select(DAWN);
        return DAWN;
    }

    void select(Track track) { prefs.edit().putString(SELECTED, track.id).apply(); }

    private Track get(String id) {
        if (id == null || !id.matches("[0-9a-f-]{36}")) return null;
        File file = new File(folder, id);
        if (!file.isFile()) return null;
        return new Track(id, prefs.getString("name_" + id, ""), file);
    }

    List<Track> tracks() {
        List<Track> tracks = new ArrayList<>();
        String[] files = folder.list();
        if (files != null) {
            for (String name : files) {
                Track track = get(name);
                if (track != null) tracks.add(track);
            }
        }
        tracks.sort(Comparator.comparingLong((Track t) -> t.file.lastModified()).reversed());
        tracks.addAll(0, java.util.Arrays.asList(SOUNDS));
        return tracks;
    }

    static final class ImportResult {
        Track first;
        int count;
        int skipped;
        int reason;
        boolean selected;

        String message(Context context) {
            if (count == 0) return context.getString(reason);
            if (skipped > 0) return context.getString(R.string.batch_partial, count, skipped, context.getString(reason));
            if (count == 1) return context.getString(selected ? R.string.import_selected : R.string.import_busy);
            return context.getString(selected ? R.string.batch_selected : R.string.batch_busy, count);
        }
    }

    /** Process one document at a time so a large batch never has multiple decoders open. */
    ImportResult importDocuments(List<Uri> documents) {
        ImportResult result = new ImportResult();
        for (Uri document : documents) {
            try {
                Track track = importDocument(document);
                if (result.first == null) result.first = track;
                result.count++;
            } catch (IOException | RuntimeException e) {
                result.skipped++;
                if (result.reason == 0) result.reason = e instanceof ImportFailure failure
                        ? failure.reason : R.string.import_error;
            }
        }
        return result;
    }

    /** Called only on the serial IO executor. No broad storage permission or persistent URI grant. */
    Track importDocument(Uri uri) throws IOException {
        if (!ContentResolver.SCHEME_CONTENT.equals(uri.getScheme())) {
            throw new ImportFailure(R.string.use_picker);
        }
        ContentResolver resolver = context.getContentResolver();
        String name = "";
        try (Cursor c = resolver.query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst() && !c.isNull(0)) name = c.getString(0);
        } catch (RuntimeException ignored) {
            // A provider can still supply readable content without a name.
        }
        try (InputStream input = resolver.openInputStream(uri)) {
            if (input == null) throw new ImportFailure(R.string.file_unreadable);
            return copyAndCheck(input, name);
        }
    }

    Track copyAndCheck(InputStream input, String name) throws IOException {
        if (!folder.isDirectory() && !folder.mkdirs()) throw new ImportFailure(R.string.folder_error);
        // A previous process may have stopped while a file was being copied.
        File[] leftovers = folder.listFiles((dir, key) -> key.endsWith(".part"));
        if (leftovers != null) {
            for (File old : leftovers) Files.deleteIfExists(old.toPath());
        }
        String id = UUID.randomUUID().toString();
        File pending = new File(folder, id + ".part");
        File ready = new File(folder, id);
        try {
            long length = 0;
            try (FileOutputStream out = new FileOutputStream(pending)) {
                byte[] data = new byte[32768];
                int n;
                while ((n = input.read(data)) != -1) {
                    length += n;
                    if (length > MAX_BYTES) throw new ImportFailure(R.string.file_too_big);
                    out.write(data, 0, n);
                }
                out.getFD().sync();
            }
            if (length == 0) throw new ImportFailure(R.string.file_empty);
            validate(pending);
            String title = cleanTitle(name);
            Files.move(pending.toPath(), ready.toPath());
            prefs.edit().putString("name_" + id, title).apply();
            return new Track(id, title, ready);
        } finally {
            Files.deleteIfExists(pending.toPath());
        }
    }

    private static String cleanTitle(String name) {
        String clean = name.replaceAll("[\\p{Cntrl}\\p{Cf}]", "")
                .replaceFirst("\\.[a-zA-Z0-9]{1,6}$", "").trim();
        if (clean.isEmpty()) return "";
        int end = clean.offsetByCodePoints(0, Math.min(clean.codePointCount(0, clean.length()), 100));
        return clean.substring(0, end);
    }

    private static void validate(File pending) throws IOException {
        MediaPlayer probe = new MediaPlayer();
        try {
            probe.setDataSource(pending.getAbsolutePath());
            probe.prepare();
            boolean audio = false;
            for (MediaPlayer.TrackInfo track : probe.getTrackInfo()) {
                if (track.getTrackType() == MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_AUDIO) audio = true;
            }
            if (!audio || probe.getDuration() <= 0) throw new IOException();
        } catch (IOException | RuntimeException failure) {
            throw new ImportFailure(R.string.file_invalid, failure);
        } finally {
            probe.release();
        }
    }

    boolean delete(Track track) {
        if (track.builtIn()) return false;
        if (track.file.exists() && !track.file.delete()) return false;
        SharedPreferences.Editor edit = prefs.edit().remove("name_" + track.id);
        if (track.id.equals(prefs.getString(SELECTED, DAWN.id))) edit.putString(SELECTED, DAWN.id);
        edit.apply();
        return true;
    }
}
