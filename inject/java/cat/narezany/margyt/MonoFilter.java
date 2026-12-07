package cat.narezany.margyt;

import android.app.Activity;
import android.content.Context;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.view.View;

import java.util.Calendar;

/**
 * Видео-фильтры ленты TikTok в стиле GramM + ночной «сонный» режим после 23:00.
 * 0 = выкл, 1 = Ч/Б, 2 = Сепия, 3 = Кино-контраст, 4 = Ночной тёплый, 5 = Негатив.
 */
final class MonoFilter {

    private MonoFilter() {}

    static final String KEY = "fun_mono_feed";
    static final String KEY_MODE = "fun_filter_mode";
    static final String KEY_NIGHT_SLEEP = "fun_night_sleep";

    static final String[] MODE_NAMES = {
            "Выключен",
            "Чёрно-белый",
            "Сепия",
            "Кино-контраст",
            "Тёплый ночной",
            "Негатив"
    };

    private static volatile Integer cachedMode;
    private static volatile Boolean cachedSleep;

    static int mode(Context c) {
        Integer known = cachedMode;
        if (known != null) return known;
        if (c == null) return 0;
        int m = 0;
        try {
            android.content.SharedPreferences p = c.getSharedPreferences(Margy.PREFS, Context.MODE_PRIVATE);
            if (p.contains(KEY_MODE)) m = p.getInt(KEY_MODE, 0);
            else if (p.getBoolean(KEY, false)) m = 1;
        } catch (Throwable ignored) {}
        cachedMode = m;
        return m;
    }

    static void setMode(Context c, int m) {
        if (m < 0 || m >= MODE_NAMES.length) m = 0;
        cachedMode = m;
        if (c != null) {
            try {
                c.getSharedPreferences(Margy.PREFS, Context.MODE_PRIVATE).edit()
                        .putInt(KEY_MODE, m)
                        .putBoolean(KEY, m != 0)
                        .apply();
            } catch (Throwable ignored) {}
        }
        if (c instanceof Activity) apply((Activity) c);
    }

    static boolean isOn(Context c) {
        return mode(c) != 0;
    }

    static void set(Context c, boolean on) {
        setMode(c, on ? 1 : 0);
    }

    static boolean isNightSleepOn(Context c) {
        Boolean known = cachedSleep;
        if (known != null) return known;
        if (c == null) return false;
        boolean on = false;
        try {
            on = c.getSharedPreferences(Margy.PREFS, Context.MODE_PRIVATE).getBoolean(KEY_NIGHT_SLEEP, false);
        } catch (Throwable ignored) {}
        cachedSleep = on;
        return on;
    }

    static void setNightSleep(Context c, boolean on) {
        cachedSleep = on;
        if (c != null) {
            try {
                c.getSharedPreferences(Margy.PREFS, Context.MODE_PRIVATE)
                        .edit().putBoolean(KEY_NIGHT_SLEEP, on).apply();
            } catch (Throwable ignored) {}
        }
        if (c instanceof Activity) apply((Activity) c);
    }

    private static boolean isLateNight() {
        try {
            int h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
            return h >= 23 || h < 6;
        } catch (Throwable ignored) {
            return false;
        }
    }

    static void resumed(Activity activity) {
        if (activity == null || activity.getClass().getName().startsWith("cat.narezany.margyt.")) return;
        apply(activity);
    }

    static void paused(Activity activity) {
        if (activity == null) return;
        try {
            View content = activity.findViewById(android.R.id.content);
            if (content != null) content.setLayerType(View.LAYER_TYPE_NONE, null);
        } catch (Throwable ignored) {}
    }

    private static void apply(Activity activity) {
        try {
            View content = activity.findViewById(android.R.id.content);
            if (content == null) return;
            int m = mode(activity);
            boolean nightDim = isNightSleepOn(activity) && isLateNight();
            if (m == 0 && !nightDim) {
                content.setLayerType(View.LAYER_TYPE_NONE, null);
                return;
            }
            ColorMatrix cm = new ColorMatrix();
            if (nightDim && m == 0) {
                cm.setSaturation(0f);
                ColorMatrix dim = new ColorMatrix();
                dim.setScale(0.68f, 0.68f, 0.68f, 1f);
                cm.postConcat(dim);
            } else {
                switch (m) {
                    case 1: // Ч/Б
                        cm.setSaturation(0f);
                        break;
                    case 2: // Сепия
                        cm.setSaturation(0f);
                        ColorMatrix sepia = new ColorMatrix(new float[]{
                                1f, 0f, 0f, 0f, 35f,
                                0f, 1f, 0f, 0f, 18f,
                                0f, 0f, 1f, 0f, -15f,
                                0f, 0f, 0f, 1f, 0f
                        });
                        cm.postConcat(sepia);
                        break;
                    case 3: // Кино-контраст
                        float c = 1.28f, t = (-0.5f * c + 0.5f) * 255f;
                        cm.set(new float[]{
                                c, 0, 0, 0, t,
                                0, c, 0, 0, t,
                                0, 0, c, 0, t,
                                0, 0, 0, 1, 0
                        });
                        break;
                    case 4: // Тёплый ночной
                        cm.setScale(1f, 0.88f, 0.72f, 1f);
                        break;
                    case 5: // Негатив
                        cm.set(new float[]{
                                -1, 0, 0, 0, 255,
                                0, -1, 0, 0, 255,
                                0, 0, -1, 0, 255,
                                0, 0, 0, 1, 0
                        });
                        break;
                }
                if (nightDim) {
                    ColorMatrix dim = new ColorMatrix();
                    dim.setScale(0.72f, 0.72f, 0.72f, 1f);
                    cm.postConcat(dim);
                }
            }
            Paint p = new Paint();
            p.setColorFilter(new ColorMatrixColorFilter(cm));
            content.setLayerType(View.LAYER_TYPE_HARDWARE, p);
        } catch (Throwable ignored) {}
    }
}
