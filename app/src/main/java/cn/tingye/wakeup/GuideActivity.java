package cn.tingye.wakeup;

import android.os.Bundle;
import android.provider.Settings;
import android.widget.LinearLayout;

public final class GuideActivity extends NightActivity {
    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        page("使用指南");
        topic("睡前先试一次", "把手机放在床边稳固、通风的位置，留出麦克风和扬声器，不要盖在枕头或被子下。点「声音测试」，按实际距离分开说几声“啊”，每声之间停顿约半秒，无需用力喊。");
        topic("怎样减少误触发", "听夜只判断音量和次数，分不清具体是谁，也不能判断你是否在做噩梦。鼾声、电视或旁人说话也可能触发。容易误响时，降低灵敏度或增加次数。持续不间断的一声只计一次，可能漏掉。");
        topic("确认能听见铃声", "点「唤醒音乐」选曲并试听。调节系统闹钟音量，确认勿扰模式允许闹钟响铃。断开耳机和蓝牙音箱后，再用实际睡觉时的设置试听。默认前 6 秒逐渐变响。");
        topic("每天按时段监听", "在「监听时段」设置开始和结束时间，保存后回首页开启定时监听。时段外只显示待机通知，麦克风已关闭。要立刻监听，可关闭「每天按时段监听」，改为手动启停。");
        topic("锁屏后继续运行", "按提示允许麦克风和通知。选择「使用应用时允许」，不要只授权一次。锁屏前确认显示「正在监听」或「定时待机」。通知栏可查看状态、停止音乐或关闭监听。来电、其他录音应用、麦克风总开关和省电策略都可能打断监听。");
        topic("电池与重启", "监听会消耗电量。请允许后台运行，在手机的应用电池管理中为听夜选择不限制。部分手机还需允许自启动、在最近任务中锁定应用。重启、强行停止或系统结束服务后，请打开听夜并重新开启。");
        LinearLayout links = card();
        links.addView(row(R.drawable.ic_power, "应用与电池设置", "", v ->
                settings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)), line());
        divider(links, 52);
        links.addView(row(R.drawable.ic_notice, "通知设置", "", v ->
                settings(Settings.ACTION_APP_NOTIFICATION_SETTINGS)), line());
        divider(links, 52);
        links.addView(row(R.drawable.ic_speaker, "系统声音设置", "", v ->
                settings(Settings.ACTION_SOUND_SETTINGS)), line());
        body.addView(links, line());
        space(body, 23);
        topic("停铃与继续监听", "点「我醒了」立即停铃，30 秒后再监听。无人操作时音乐会在设定时长后停止。到达定时结束时间会停止音乐和监听。点「关闭定时监听」会同时取消后续的自动开启。");
        topic("本机隐私", "听夜没有联网权限，只在内存中短暂处理声音，不保存录音。可在「监听记录」关闭时间记录。导入音乐保存在应用内，删除副本不影响手机原文件。");
        topic("关于睡眠", "频繁在睡眠中大喊、难以叫醒，建议到睡眠医学科评估。若是夜惊，强行唤醒可能加重不安。请先向医生确认音乐唤醒是否适合你。听夜可能误报或漏报，不能保证叫醒你，也不能替代医疗评估或照护。");
        body.addView(centered("听夜  1.1.0", 13, MUTED, false), line());
    }

    private void topic(String title, String detail) {
        android.widget.TextView name = heading(title);
        name.setTextColor(title.equals("关于睡眠") ? GOLD : ACCENT);
        body.addView(name);
        space(body, 7);
        body.addView(paragraph(detail), line());
        space(body, 20);
    }
}
