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
    static final Track DAWN = new Track("dawn", "晨间木琴", R.raw.dawn, 2);
    static final Track[] SOUNDS = {
        new Track("piano", "晨光钢琴", R.raw.piano, 0),
        new Track("guitar", "晚风吉他", R.raw.guitar, 0),
        new Track("box", "星光八音盒", R.raw.box, 0),
        new Track("harp", "月光竖琴", R.raw.harp, 0),
        new Track("birds", "林间鸟鸣", R.raw.birds, 1),
        new Track("sea", "浅海浪花", R.raw.sea, 1),
        new Track("stream", "山涧溪流", R.raw.stream, 1),
        new Track("chimes", "微风风铃", R.raw.chimes, 1),
        DAWN,
        new Track("bamboo", "竹笛拂晓", R.raw.bamboo, 2),
        new Track("bells", "水晶钟声", R.raw.bells, 2),
        new Track("synth", "柔光电子琴", R.raw.synth, 2)
    };
    static final long MAX_BYTES = 100L * 1024 * 1024;
    private static final String SELECTED = "track";

    static final class Track {
        final String id;
        final String title;
        final File file;
        final int resource;
        final int category;
        Track(String id, String title, int resource, int category) {
            this.id = id;
            this.title = title;
            this.resource = resource;
            this.category = category;
            this.file = null;
        }
        Track(String id, String title, File file) {
            this.id = id;
            this.title = title;
            this.file = file;
            this.category = 3;
            this.resource = 0;
        }
        boolean builtIn() { return file == null; }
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
        return new Track(id, prefs.getString("name_" + id, "本地音乐"), file);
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

    /** Called only on the serial IO executor. No broad storage permission or persistent URI grant. */
    Track importDocument(Uri uri) throws IOException {
        if (!ContentResolver.SCHEME_CONTENT.equals(uri.getScheme())) {
            throw new IOException("请通过系统文件选择器选择音频");
        }
        ContentResolver resolver = context.getContentResolver();
        String name = "本地音乐";
        try (Cursor c = resolver.query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst() && !c.isNull(0)) name = c.getString(0);
        } catch (RuntimeException ignored) {
            // A provider can still supply readable content without a name.
        }
        try (InputStream input = resolver.openInputStream(uri)) {
            if (input == null) throw new IOException("没有读到文件，请重新选择");
            return copyAndCheck(input, name);
        }
    }

    Track copyAndCheck(InputStream input, String name) throws IOException {
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("无法建立音乐目录，请检查剩余空间");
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
                    if (length > MAX_BYTES) throw new IOException("请选择 100 MB 以内的音频");
                    out.write(data, 0, n);
                }
                out.getFD().sync();
            }
            if (length == 0) throw new IOException("这是一个空文件，请换一首音乐");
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
        if (clean.isEmpty()) return "本地音乐";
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
            throw new IOException("这段音频无法播放，请尝试 MP3、M4A、OGG 或 WAV 文件", failure);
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
