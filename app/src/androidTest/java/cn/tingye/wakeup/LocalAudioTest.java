package cn.tingye.wakeup;

import static org.junit.Assert.*;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.AssetFileDescriptor;
import android.media.MediaPlayer;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashSet;
import java.util.Set;

/** Uses the real device MediaPlayer decoder. No network, microphone or user documents. */
@RunWith(AndroidJUnit4.class)
public final class LocalAudioTest {
    private Context context;
    private TrackLibrary library;
    private TrackLibrary.Track previouslySelected;
    private TrackLibrary.Track added;

    @Before public void connect() {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        library = new TrackLibrary(context);
        previouslySelected = library.selected();
    }

    @After public void cleanup() {
        if (added != null) library.delete(added);
        library.select(previouslySelected);
    }

    @Test public void appHasNoInternetOrBroadStoragePermissions() {
        assertEquals(PackageManager.PERMISSION_DENIED, context.checkSelfPermission(Manifest.permission.INTERNET));
        assertEquals(PackageManager.PERMISSION_DENIED, context.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE));
        assertEquals(PackageManager.PERMISSION_DENIED, context.checkSelfPermission("android.permission.READ_MEDIA_AUDIO"));
    }

    @Test public void allSixteenTracksAreDecodableAndCanBeSelected() throws Exception {
        Set<String> ids = new HashSet<>();
        int[] sections = new int[TrackLibrary.MINE];
        for (TrackLibrary.Track track : TrackLibrary.SOUNDS) {
            assertTrue(ids.add(track.id));
            sections[track.category]++;
            assertTrue(track.builtIn());
            try (AssetFileDescriptor file = context.getResources().openRawResourceFd(track.resource)) {
                assertNotNull(file);
                MediaPlayer mp = new MediaPlayer();
                try {
                    mp.setAudioAttributes(WakePlayer.ALARM_AUDIO);
                    mp.setDataSource(file.getFileDescriptor(), file.getStartOffset(), file.getLength());
                    mp.setLooping(true);
                    mp.prepare();
                    assertTrue(track.title(context), mp.getDuration() > 14000 && mp.getDuration() < 21500);
                    assertTrue(mp.isLooping());
                } finally { mp.release(); }
            }
            library.select(track);
            assertEquals(track.id, new TrackLibrary(context).selected().id);
        }
        assertArrayEquals(new int[]{4,4,4,4}, sections);
    }

    @Test public void importedCopyWorksWithoutOriginalAndDeletingRestoresBuiltIn() throws Exception {
        int before = library.tracks().size();
        try (InputStream original = context.getResources().openRawResource(R.raw.guitar)) {
            added = library.copyAndCheck(original, "晚风\n测试.ogg");
        }
        assertEquals("晚风测试", added.title(context));
        assertFalse(added.builtIn());
        assertTrue(added.file.isFile());
        assertEquals(before + 1, library.tracks().size());
        library.select(added);
        TrackLibrary fresh = new TrackLibrary(context);
        assertEquals(added.id, fresh.selected().id);
        assertTrue(fresh.delete(added));
        assertFalse(added.file.exists());
        assertEquals(TrackLibrary.DAWN.id, fresh.selected().id);
        assertEquals(before, library.tracks().size());
        added = null;
    }

    @Test public void invalidImportLeavesLibraryAndSelectionUntouched() throws Exception {
        int before = library.tracks().size();
        for (byte[] bytes : new byte[][]{new byte[0], new byte[]{1,2,3,4,5,6,7,8,9}}) {
            try {
                library.copyAndCheck(new ByteArrayInputStream(bytes), "../../invalid.mp3");
                fail("Corrupt file accepted");
            } catch (IOException expected) {
                assertNotNull(expected.getMessage());
            }
        }
        assertEquals(before, library.tracks().size());
        assertEquals(previouslySelected.id, library.selected().id);
        assertFalse(library.delete(TrackLibrary.DAWN));
    }

    @Test public void disappearingImportedFileResolvesToBundledFallback() throws Exception {
        try (InputStream original = context.getResources().openRawResource(R.raw.piano)) {
            added = library.copyAndCheck(original, "piano.ogg");
        }
        library.select(added);
        assertTrue(added.file.delete());
        assertEquals(TrackLibrary.DAWN.id, new TrackLibrary(context).selected().id);
        assertEquals(TrackLibrary.DAWN.id, new Preferences(context).store.getString("track", null));
    }

    @Test public void optingOutClearsHistoryAndKeepsItEmpty() {
        assertTrue(context.getPackageName().endsWith(".debug"));
        NightHistory log = new NightHistory(context);
        boolean previous = log.enabled();
        try {
            log.setEnabled(true);
            log.start(100);
            for (int i = 0; i < 31; i++) log.triggered(100);
            assertEquals(31, log.all().optJSONObject(0).optInt("count"));
            assertEquals(30, log.all().optJSONObject(0).optJSONArray("rings").length());
            log.setEnabled(false);
            log.end(100);
            log.start(101);
            log.triggered(101);
            log.end(101);
            assertEquals(0, new NightHistory(context).all().length());
        } finally {
            log.setEnabled(previous);
        }
    }

    @Test public void localHistoryContainsOnlySevenSessionsAndCanBeCleared() {
        // The instrumentation target uses an isolated .debug application ID.
        assertTrue(context.getPackageName().endsWith(".debug"));
        NightHistory log = new NightHistory(context);
        log.clear();
        for (int i=1; i<=10; i++) {
            log.start(i);
            log.triggered(i);
            log.end(i);
        }
        assertEquals(7, log.all().length());
        assertEquals(10, log.all().optJSONObject(0).optLong("start"));
        assertEquals(4, log.all().optJSONObject(6).optLong("start"));
        assertEquals(1, log.all().optJSONObject(0).optInt("count"));
        log.clear();
        assertEquals(0, log.all().length());
    }
}
