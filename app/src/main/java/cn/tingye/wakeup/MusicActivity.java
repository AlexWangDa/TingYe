package cn.tingye.wakeup;

import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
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
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.Switch;
import android.widget.TextView;

import java.io.IOException;
import java.util.List;

public final class MusicActivity extends NightActivity {
    private static final int PICK = 62;
    private static final String[] GROUPS = {"轻柔乐器", "自然声音", "清亮旋律", "我的"};
    private static final int[] LENGTHS = {30, 60, 120, 180};
    private static final String[] LENGTH_LABELS = {"30 秒", "1 分钟", "2 分钟", "3 分钟"};
    // Application-private, not tied to an Activity that may rotate during the copy.
    private static boolean importing;
    private static String importResult;
    private static boolean imported;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Runnable check = this::checkState;
    private final Runnable previewDone = this::stopPreview;
    private final RadioButton[] tabs = new RadioButton[GROUPS.length];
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
        setVolumeControlStream(AudioManager.STREAM_ALARM);
        library = new TrackLibrary(this);
        group = saved == null ? library.selected().category : saved.getInt("group");
        page("唤醒音乐");
        add = link("导入音乐", R.drawable.ic_import_audio, v -> pick());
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
        body.addView(text("点曲名选用，点右侧按钮试听。可导入 100 MB 以内的手机音频。", 13, MUTED, false), line());
        space(body, 22);
        body.addView(heading("播放设置"));
        space(body, 10);
        LinearLayout options = card();
        LinearLayout top = horizontal();
        top.setMinimumHeight(dp(58));
        top.setPadding(dp(17), dp(9), dp(13), dp(9));
        top.setBackground(ripple(CLEAR, 12));
        TextView title = text("系统闹钟音量", 16, TEXT, false);
        leading(title, R.drawable.ic_speaker, ACCENT, 22, 13);
        top.addView(title, weight());
        volume = text("", 14, SUB, false);
        top.addView(volume);
        space(top, 5);
        top.addView(icon(R.drawable.ic_right, MUTED, 17));
        asButton(top, "调节系统闹钟音量", v -> settings(Settings.ACTION_SOUND_SETTINGS));
        options.addView(top, line());
        divider(options, 52);
        Switch smooth = toggle(R.drawable.ic_wave, "6 秒渐强", preferences.gradual());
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
        body.addView(paragraph("试听和唤醒都使用闹钟音量。在本页可用手机音量键调节。音乐会循环播放至设定时长，停铃后 30 秒恢复监听。"));
    }

    private void categories() {
        RadioGroup groupBar = new RadioGroup(this);
        groupBar.setOrientation(RadioGroup.HORIZONTAL);
        for (int i = 0; i < tabs.length; i++) {
            RadioButton tab = new RadioButton(this);
            tab.setId(View.generateViewId());
            tab.setButtonDrawable(null);
            tab.setGravity(Gravity.CENTER);
            tab.setPadding(dp(2), dp(4), dp(2), dp(4));
            tab.setMinHeight(dp(48));
            tab.setText(largeFont() ? new String[]{"乐器", "自然", "旋律", "我的"}[i] : GROUPS[i]);
            tab.setContentDescription(GROUPS[i]);
            tab.setTextSize(14);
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
            groupBar.addView(tab, new RadioGroup.LayoutParams(0, WRAP, 1f));
        }
        body.addView(groupBar, line());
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
        lengths.addView(row(R.drawable.ic_time, "响铃时长", LENGTH_LABELS[index], v ->
                new AlertDialog.Builder(this).setTitle("响铃时长")
                        .setSingleChoiceItems(LENGTH_LABELS, selected, (d, choice) -> {
                            preferences.ringSeconds(LENGTHS[choice]);
                            d.dismiss();
                            showLength();
                        }).setNegativeButton("取消", null).show()), line());
    }

    private void rebuild() {
        if (listing == null || tracks == null) return;
        TrackLibrary.Track current = library.selected();
        selectedName.setText(getString(R.string.selected_music, current.title));
        for (int i = 0; i < tabs.length; i++) {
            tabs[i].setChecked(group == i);
            tabs[i].setTextColor(group == i ? GOLD : SUB);
            tabs[i].setTypeface(group == i ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            tabs[i].setBackground(categoryMark(group == i));
        }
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
            TextView title = text(t.title, 16, chosen ? GOLD : TEXT, chosen);
            title.setMaxLines(3);
            title.setEllipsize(TextUtils.TruncateAt.END);
            decorative(title);
            labels.addView(title, line());
            space(labels, 4);
            String subtitle = cover.length() + (active ? "   ·   试听中" : chosen ? "   ·   已选用" : "");
            TextView detail = text(subtitle, 12, active ? MINT : SUB, false);
            decorative(detail);
            labels.addView(detail, line());
            selector.addView(labels, weight());
            if (chosen && !largeFont() && t.builtIn()) {
                selector.addView(icon(R.drawable.ic_check, GOLD, 19));
                space(selector, 5);
            }
            selector.setSelected(chosen);
            asButton(selector, (chosen ? "已选用，" : "选用") + t.title, v -> {
                library.select(t);
                if (!active) releasePlayer();
                rebuild();
            });
            row.addView(selector, weight());
            if (!t.builtIn()) {
                row.addView(iconButton(R.drawable.ic_bin, "移除" + t.title, MUTED, v -> remove(t)));
            }
            ImageButton listen = iconButton(active ? R.drawable.ic_stop : R.drawable.ic_play,
                    (active ? "停止试听" : "试听") + t.title, active || chosen ? INK : ACCENT,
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
            empty.addView(centered("还没有导入音乐", 17, TEXT, true), line());
            space(empty, 9);
            empty.addView(centered("可选 MP3、M4A、WAV 等音频。文件会复制到本机，导入后无需联网。", 14, SUB, false), line());
            space(empty, 17);
            empty.addView(button(importing ? "正在导入…" : "从手机选取", R.drawable.ic_import_audio,
                    false, v -> pick()), line());
            listing.addView(empty, line());
        }
    }

    private void preview(TrackLibrary.Track track) {
        if (MonitorService.busy()) return;
        releasePlayer();
        if (alarmVolume() == 0) toast("当前闹钟音量为零，可用手机音量键调高");
        playing = track.id;
        preview = new WakePlayer(this, (note, failed) -> {
            if (!note.isEmpty()) toast(note);
            if (failed) stopPreview();
        });
        preview.play(track);
        ui.postDelayed(previewDone, 20000);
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
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try { startActivityForResult(chooser, PICK); }
        catch (ActivityNotFoundException missing) { toast("请先启用手机的系统文件选择器"); }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != PICK || result != RESULT_OK || data == null || data.getData() == null || importing) return;
        Uri uri = data.getData();
        importOne(library, uri);
    }

    private static void importOne(TrackLibrary library, Uri uri) {
        importing = true;
        Handler main = new Handler(Looper.getMainLooper());
        TrackLibrary.IO.execute(() -> {
            try {
                TrackLibrary.Track track = library.importDocument(uri);
                main.post(() -> {
                    if (!MonitorService.busy()) {
                        library.select(track);
                        importResult = "已导入并选用，可点播放按钮试听";
                    } else {
                        importResult = "已导入到「我的」，当前监听音乐未改变";
                    }
                    imported = true;
                    importing = false;
                });
            } catch (IOException | RuntimeException e) {
                String message = e instanceof IOException && e.getMessage() != null
                        && e.getMessage().matches("^[\\u4e00-\\u9fff].*") ? e.getMessage() : "无法导入，请检查文件和剩余空间";
                main.post(() -> {
                    importResult = message;
                    importing = false;
                });
            }
        });
    }

    private void remove(TrackLibrary.Track track) {
        stopPreview();
        dialog("移除这首音乐？", "将移除「" + track.title + "」的应用内副本，不会删除手机原文件。"
                + (track.id.equals(library.selected().id) ? "移除后会改用晨间木琴。" : ""))
                .setPositiveButton("移除", (d, which) -> {
                    if (MonitorService.busy()) return;
                    if (!library.delete(track)) toast("移除失败，请稍后重试");
                    tracks = library.tracks();
                    rebuild();
                }).setNegativeButton("取消", null).show();
    }

    private void checkState() {
        if (MonitorService.busy()) {
            stopPreview();
            toast("已经开始监听，试听已关闭");
            finish();
            return;
        }
        int currentVolume = alarmVolume();
        if (currentVolume != lastVolume) {
            lastVolume = currentVolume;
            volume.setText(getString(R.string.volume, currentVolume));
            volume.setTextColor(currentVolume == 0 ? GOLD : SUB);
            ((View) volume.getParent()).setContentDescription("调节系统闹钟音量，当前 " + currentVolume + "%");
        }
        if (shownBusy != importing || importResult != null) {
            shownBusy = importing;
            label(add, importing ? "导入中…" : "导入音乐", R.drawable.ic_import_audio, ACCENT);
            add.setEnabled(!importing);
            if (importResult != null) {
                toast(importResult);
                importResult = null;
                if (imported) {
                    group = 3;
                    tracks = library.tracks();
                    imported = false;
                }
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
