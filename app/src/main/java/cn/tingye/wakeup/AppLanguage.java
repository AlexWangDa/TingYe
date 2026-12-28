package cn.tingye.wakeup;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.LocaleManager;
import android.content.Context;
import android.content.res.Configuration;
import android.os.Build;
import android.os.LocaleList;

/** Per-app language. Android 13+ shares its choice with the system app-language picker. */
final class AppLanguage {
    private static final String STORE = "language";
    private static final String KEY = "tag";
    private static final String[] TAGS = {"", "zh-Hans", "en"};

    private AppLanguage() { }

    static Context localized(Context base) {
        if (Build.VERSION.SDK_INT >= 33) return base;
        String tag = base.getSharedPreferences(STORE, Context.MODE_PRIVATE).getString(KEY, "");
        if (tag.isEmpty()) return base;
        // Only override the locale. Keep system font scales, density and rotations live.
        Configuration override = new Configuration();
        override.setLocales(LocaleList.forLanguageTags(tag));
        return base.createConfigurationContext(override);
    }

    static int selection(Context context) {
        String tag;
        if (Build.VERSION.SDK_INT >= 33) {
            LocaleList locales = context.getSystemService(LocaleManager.class).getApplicationLocales();
            tag = locales.isEmpty() ? "" : locales.get(0).getLanguage();
        } else {
            tag = context.getSharedPreferences(STORE, Context.MODE_PRIVATE).getString(KEY, "");
        }
        if (tag.startsWith("zh")) return 1;
        if (tag.startsWith("en")) return 2;
        return 0;
    }

    static void show(Activity activity) {
        String[] labels = {activity.getString(R.string.language_system),
                activity.getString(R.string.lang_chinese), activity.getString(R.string.lang_english)};
        int selected = selection(activity);
        new AlertDialog.Builder(activity)
                .setTitle(R.string.change_language)
                .setSingleChoiceItems(labels, selected, (dialog, choice) -> {
                    dialog.dismiss();
                    if (choice != selected) apply(activity, choice);
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    static void apply(Activity activity, int choice) {
        String tag = TAGS[choice];
        if (Build.VERSION.SDK_INT >= 33) {
            LocaleList locales = tag.isEmpty() ? LocaleList.getEmptyLocaleList()
                    : LocaleList.forLanguageTags(tag);
            activity.getSystemService(LocaleManager.class).setApplicationLocales(locales);
            // The framework recreates affected activities and updates the running service.
        } else {
            activity.getSharedPreferences(STORE, Context.MODE_PRIVATE).edit().putString(KEY, tag).apply();
            MonitorService.languageChanged();
            activity.recreate();
        }
    }
}
