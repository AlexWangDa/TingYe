package cn.tingye.wakeup;

import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.Switch;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

public final class MusicActivity extends NightActivity {
    private static final int PICK = 62;
    private static final int[] GROUPS = {R.string.group_instruments, R.string.group_nature,
            R.string.group_melodies, R.string.group_marches, R.string.group_mine};
    private static final int[] SHORT_GROUPS = {R.string.group_short_instruments,
            R.string.group_short_nature, R.string.group_short_melodies, R.string.group_short_marches,
            R.string.group_mine};
    private static final int[] LENGTHS = {30, 60, 120, 180};
    private String[] lengthLabels;
    // Application-private, not tied to an Activity that may rotate during the copy.
    private static boolean importing;
    private static TrackLibrary.ImportResult importResult;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Runnable check = this::checkState;
    private final Runnable previewDone = this::stopPreview;
    private final RadioButton[] tabs = new RadioButton[GROUPS.length];
    private HorizontalScrollView tabScroll;
    private int group;
    private TrackLibrary library;
    private List<TrackLibrary.Track> tracks;
    private WakePlayer preview;
    private String playing;
    private TextView selectedName;
    private TextView volume;
    private Button add;
    private LinearLayout listing;
    private LinearLayout lengths;
    private boolean shownBusy;
    private int lastVolume = -1;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        lengthLabels = new String[]{getString(R.string.length_30), getString(R.string.length_60),
                getString(R.string.length_120), getString(R.string.length_180)};
        setVolumeControlStream(AudioManager.STREAM_ALARM);
        library = new TrackLibrary(this);
        group = saved == null ? library.selected().category : saved.getInt("group");
        page(getString(R.string.alarm_music));
        add = link(getString(R.string.import_music), R.drawable.ic_import_audio, v -> pick());
        toolbar.addView(add);
        selectedName = text("", 14, SUB, false);
        leading(selectedName, R.drawable.ic_music, LILAC, 18, 8);
        selectedName.setMaxLines(2);
        selectedName.setEllipsize(TextUtils.TruncateAt.END);
        body.addView(selectedName, line());
        space(body, 13);
        categories();
        space(body, 9);
        listing = vertical();
        body.addView(listing, line());
        space(body, 10);
        body.addView(text(getString(R.string.music_instructions), 13, MUTED, false), line());
        space(body, 22);
        body.addView(heading(getString(R.string.playback_settings)));
        space(body, 10);
        LinearLayout options = card();
        LinearLayout top = horizontal();
        top.setMinimumHeight(dp(58));
        top.setPadding(dp(17), dp(9), dp(13), dp(9));
        top.setBackground(ripple(CLEAR, 12));
        TextView title = text(getString(R.string.alarm_volume), 16, TEXT, false);
        leading(title, R.drawable.ic_speaker, ACCENT, 22, 13);
        top.addView(title, weight());
        volume = text("", 14, SUB, false);
        top.addView(volume);
        space(top, 5);
        top.addView(icon(R.drawable.ic_right, MUTED, 17));
        asButton(top, getString(R.string.adjust_alarm_volume), v -> settings(Settings.ACTION_SOUND_SETTINGS));
        options.addView(top, line());
        divider(options, 52);
        Switch smooth = toggle(R.drawable.ic_wave, getString(R.string.fade_in), preferences.gradual());
        smooth.setOnCheckedChangeListener((b, on) -> {
            stopPreview();
            preferences.gradual(on);
        });
        options.addView(smooth, line());
        divider(options, 52);
        lengths = vertical();
        showLength();
        options.addView(lengths, line());
        body.addView(options, line());
        space(body, 13);
        body.addView(paragraph(getString(R.string.playback_hint)));
    }

    private void categories() {
        tabScroll = new HorizontalScrollView(this);
        tabScroll.setFillViewport(true);
        tabScroll.setHorizontalScrollBarEnabled(false);
        RadioGroup groupBar = new RadioGroup(this);
        groupBar.setOrientation(RadioGroup.HORIZONTAL);
        for (int i = 0; i < tabs.length; i++) {
            RadioButton tab = new RadioButton(this);
            tab.setId(View.generateViewId());
            tab.setButtonDrawable(null);
            tab.setGravity(Gravity.CENTER);
            tab.setPadding(dp(2), dp(4), dp(2), dp(4));
            tab.setMinHeight(dp(48));
            tab.setMinWidth(dp(48));
            tab.setSingleLine(true);
            tab.setText(largeFont() || widthDp() < 350 ? SHORT_GROUPS[i] : GROUPS[i]);
            tab.setContentDescription(getString(GROUPS[i]));
            tab.setTextSize(inChinese() ? 14 : 13);
            tab.setIncludeFontPadding(false);
            int index = i;
            tab.setOnClickListener(v -> {
                if (group != index) {
                    releasePlayer();
                    group = index;
                    rebuild();
                }
            });
            tabs[i] = tab;
            groupBar.addView(tab, new RadioGroup.LayoutParams(WRAP, WRAP, 1f));
        }
        tabScroll.addView(groupBar);
        body.addView(tabScroll, line());
    }

    private Drawable categoryMark(boolean selected) {
        Drawable feedback = ripple(CLEAR, 10);
        if (!selected) return feedback;
        LayerDrawable result = new LayerDrawable(new Drawable[]{feedback, rounded(GOLD, 2)});
        result.setLayerGravity(1, Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM);
        result.setLayerSize(1, dp(26), dp(3));
        return result;
    }

    private void showLength() {
        lengths.removeAllViews();
        int index = 1;
        for (int i = 0; i < LENGTHS.length; i++) {
            if (preferences.ringSeconds() == LENGTHS[i]) index = i;
        }
        int selected = index;
        lengths.addView(row(R.drawable.ic_time, getString(R.string.ring_duration), lengthLabels[index], v ->
                new AlertDialog.Builder(this).setTitle(getString(R.string.ring_duration))
                        .setSingleChoiceItems(lengthLabels, selected, (d, choice) -> {
                            preferences.ringSeconds(LENGTHS[choice]);
                            d.dismiss();
                            showLength();
                        }).setNegativeButton(getString(R.string.cancel), null).show()), line());
    }

    private void rebuild() {
        if (listing == null || tracks == null) return;
        TrackLibrary.Track current = library.selected();
        selectedName.setText(getString(R.string.selected_music, current.title(this)));
        for (int i = 0; i < tabs.length; i++) {
            tabs[i].setChecked(group == i);
            tabs[i].setTextColor(group == i ? GOLD : SUB);
            tabs[i].setTypeface(group == i ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            tabs[i].setBackground(categoryMark(group == i));
        }
        tabScroll.post(() -> {
            RadioButton chosen = tabs[group];
            tabScroll.scrollTo(chosen.getLeft() - (tabScroll.getWidth() - chosen.getWidth()) / 2, 0);
        });
        listing.removeAllViews();
        int n = 0;
        for (TrackLibrary.Track t : tracks) {
            if (t.category != group) continue;
            if (n++ > 0) space(listing, 3);
            boolean chosen = t.id.equals(current.id);
            boolean active = t.id.equals(playing);
            LinearLayout row = horizontal();
            row.setPadding(0, dp(2), dp(6), dp(2));
            if (chosen || active) {
                row.setBackground(rounded(chosen ? 0xFF202B48 : PANEL, 14));
            }
            LinearLayout selector = horizontal();
            selector.setMinimumHeight(dp(66));
            selector.setBackground(ripple(CLEAR, 12));
            selector.setPadding(dp(10), dp(8), dp(4), dp(8));
            TrackCover cover = new TrackCover(this, t);
            selector.addView(cover, square(46));
            space(selector, 13);
            LinearLayout labels = vertical();
            TextView title = text(t.title(this), 16, chosen ? GOLD : TEXT, chosen);
            title.setMaxLines(3);
            title.setEllipsize(TextUtils.TruncateAt.END);
            decorative(title);
            labels.addView(title, line());
            space(labels, 4);
            String subtitle = cover.length() + (active || chosen
                    ? "   ·   " + getString(active ? R.string.previewing : R.string.selected) : "");
            TextView detail = text(subtitle, 12, active ? MINT : SUB, false);
            decorative(detail);
            labels.addView(detail, line());
            selector.addView(labels, weight());
            if (chosen && !largeFont() && t.builtIn()) {
                selector.addView(icon(R.drawable.ic_check, GOLD, 19));
                space(selector, 5);
            }
            selector.setSelected(chosen);
            asButton(selector, getString(chosen ? R.string.selected_title : R.string.select_title, t.title(this)), v -> {
                library.select(t);
                if (!active) releasePlayer();
                rebuild();
            });
            row.addView(selector, weight());
            if (!t.builtIn()) {
                row.addView(iconButton(R.drawable.ic_bin, getString(R.string.remove_title, t.title(this)), MUTED, v -> remove(t)));
            }
            ImageButton listen = iconButton(active ? R.drawable.ic_stop : R.drawable.ic_play,
                    getString(active ? R.string.stop_preview : R.string.preview, t.title(this)), active || chosen ? INK : ACCENT,
                    v -> { if (active) stopPreview(); else preview(t); });
            listen.setPadding(dp(active ? 14 : 15), dp(14), dp(active ? 14 : 13), dp(14));
            roundButton(listen, active ? MINT : chosen ? GOLD : NEST, 36);
            row.addView(listen);
            listing.addView(row, line());
        }
        if (n == 0) {
            LinearLayout empty = vertical();
            empty.setPadding(dp(18), dp(22), dp(18), dp(18));
            empty.setGravity(Gravity.CENTER_HORIZONTAL);
            empty.addView(icon(R.drawable.ic_import_audio, LILAC, 38));
            space(empty, 15);
            empty.addView(centered(getString(R.string.nothing_imported), 17, TEXT, true), line());
            space(empty, 9);
            empty.addView(centered(getString(R.string.import_formats), 14, SUB, false), line());
            space(empty, 17);
            empty.addView(button(getString(importing ? R.string.importing : R.string.choose_from_phone), R.drawable.ic_import_audio,
                    false, v -> pick()), line());
            listing.addView(empty, line());
        }
    }

    private void preview(TrackLibrary.Track track) {
        if (MonitorService.busy()) return;
        releasePlayer();
        if (alarmVolume() == 0) toast(getString(R.string.volume_keys));
        playing = track.id;
        preview = new WakePlayer(this, (note, failed) -> {
            if (note != 0) toast(getString(note));
            if (failed) stopPreview();
        });
        preview.play(track);
        ui.postDelayed(previewDone, 22000);
        rebuild();
    }

    private void releasePlayer() {
        ui.removeCallbacks(previewDone);
        if (preview != null) preview.close();
        preview = null;
        playing = null;
    }

    private void stopPreview() {
        if (preview == null) return;
        releasePlayer();
        rebuild();
    }

    private void pick() {
        if (importing) return;
        stopPreview();
        Intent chooser = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("audio/*")
                .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try { startActivityForResult(chooser, PICK); }
        catch (ActivityNotFoundException missing) { toast(getString(R.string.picker_missing)); }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != PICK || result != RESULT_OK || data == null || importing) return;
        List<Uri> selected = documents(data);
        if (!selected.isEmpty()) importFiles(library, selected);
    }

    static List<Uri> documents(Intent data) {
        LinkedHashSet<Uri> uris = new LinkedHashSet<>();
        ClipData items = data.getClipData();
        if (items != null) {
            for (int i = 0; i < items.getItemCount(); i++) {
                Uri uri = items.getItemAt(i).getUri();
                if (uri != null) uris.add(uri);
            }
        }
        if (data.getData() != null) uris.add(data.getData());
        return new ArrayList<>(uris);
    }

    private static void importFiles(TrackLibrary library, List<Uri> selected) {
        importing = true;
        Handler main = new Handler(Looper.getMainLooper());
        TrackLibrary.IO.execute(() -> {
            TrackLibrary.ImportResult result = library.importDocuments(selected);
            main.post(() -> {
                if (result.first != null && !MonitorService.busy()) {
                    library.select(result.first);
                    result.selected = true;
                }
                importResult = result;
                importing = false;
            });
        });
    }

    private void remove(TrackLibrary.Track track) {
        stopPreview();
        dialog(getString(R.string.remove_question), getString(R.string.remove_detail, track.title(this))
                + (track.id.equals(library.selected().id) ? "\n" + getString(R.string.use_default) : ""))
                .setPositiveButton(getString(R.string.remove), (d, which) -> {
                    if (MonitorService.busy()) return;
                    if (!library.delete(track)) toast(getString(R.string.remove_failed));
                    tracks = library.tracks();
                    rebuild();
                }).setNegativeButton(getString(R.string.cancel), null).show();
    }

    private void checkState() {
        if (MonitorService.busy()) {
            stopPreview();
            toast(getString(R.string.preview_closed));
            finish();
            return;
        }
        int currentVolume = alarmVolume();
        if (currentVolume != lastVolume) {
            lastVolume = currentVolume;
            volume.setText(getString(R.string.volume, currentVolume));
            volume.setTextColor(currentVolume == 0 ? GOLD : SUB);
            ((View) volume.getParent()).setContentDescription(getString(R.string.current_volume, currentVolume));
        }
        if (shownBusy != importing || importResult != null) {
            shownBusy = importing;
            label(add, getString(importing ? R.string.import_short : R.string.import_music), R.drawable.ic_import_audio, ACCENT);
            add.setEnabled(!importing);
            if (importResult != null) {
                toast(importResult.message(this));
                if (importResult.count > 0) {
                    group = TrackLibrary.MINE;
                    tracks = library.tracks();
                }
                importResult = null;
            }
            rebuild();
        }
        ui.postDelayed(check, 300);
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        out.putInt("group", group);
        super.onSaveInstanceState(out);
    }

    @Override protected void onResume() {
        super.onResume();
        tracks = library.tracks();
        rebuild();
        checkState();
    }

    @Override protected void onPause() {
        ui.removeCallbacksAndMessages(null);
        releasePlayer();
        super.onPause();
    }
}
