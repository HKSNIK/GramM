package cat.narezany.margyt;

import android.app.Activity;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;

import java.lang.ref.WeakReference;

/**
 * «Пьяный режим»: элементы интерфейса слегка покачиваются и пружинят.
 */
final class DrunkMode {

    private DrunkMode() {}

    static final String KEY = "fun_drunk";
    private static volatile Boolean cached;
    private static volatile boolean running;
    private static WeakReference<Activity> current = new WeakReference<Activity>(null);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final long BORN = SystemClock.uptimeMillis();

    static boolean isOn(Context c) {
        Boolean known = cached;
        if (known != null) return known;
        if (c == null) return false;
        boolean on = false;
        try {
            on = c.getSharedPreferences(Margy.PREFS, Context.MODE_PRIVATE).getBoolean(KEY, false);
        } catch (Throwable ignored) {}
        cached = on;
        return on;
    }

    static void set(Context c, boolean on) {
        cached = on;
        if (c != null) {
            try {
                c.getSharedPreferences(Margy.PREFS, Context.MODE_PRIVATE)
                        .edit().putBoolean(KEY, on).apply();
            } catch (Throwable ignored) {}
        }
        if (c instanceof Activity) {
            if (on) resumed((Activity) c);
            else paused((Activity) c);
        }
    }

    static void resumed(Activity activity) {
        if (activity == null || activity.getClass().getName().startsWith("cat.narezany.margyt.")) return;
        if (!isOn(activity)) {
            resetActivity(activity);
            return;
        }
        current = new WeakReference<Activity>(activity);
        if (!running) {
            running = true;
            MAIN.post(TICK);
        }
    }

    static void paused(Activity activity) {
        if (activity != null) resetActivity(activity);
        if (current.get() == activity) {
            current.clear();
            running = false;
            MAIN.removeCallbacks(TICK);
        }
    }

    private static final Runnable TICK = new Runnable() {
        @Override
        public void run() {
            Activity a = current.get();
            if (a == null || a.isFinishing() || a.isDestroyed() || !isOn(a)) {
                running = false;
                if (a != null) resetActivity(a);
                return;
            }
            try {
                View content = a.findViewById(android.R.id.content);
                if (content != null) {
                    float t = (SystemClock.uptimeMillis() - BORN) / 1000f;
                    float d = a.getResources().getDisplayMetrics().density;
                    sway(content, t, d, 0);
                }
            } catch (Throwable ignored) {}
            MAIN.postDelayed(this, 33L);
        }
    };

    private static void sway(View v, float t, float d, int depth) {
        if (v == null || depth > 5) return;
        if (depth >= 2 && v.getVisibility() == View.VISIBLE) {
            float phase = depth * 1.1f + (v.getId() & 0xF) * 0.4f;
            v.setRotation((float) Math.sin(t * 2.1f + phase) * 2.4f);
            v.setTranslationX((float) Math.cos(t * 1.7f + phase) * 3.5f * d);
            v.setTranslationY((float) Math.sin(t * 2.5f + phase) * 2.5f * d);
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                sway(g.getChildAt(i), t, d, depth + 1);
            }
        }
    }

    private static void resetActivity(Activity a) {
        try {
            View content = a.findViewById(android.R.id.content);
            if (content != null) clear(content, 0);
        } catch (Throwable ignored) {}
    }

    private static void clear(View v, int depth) {
        if (v == null || depth > 5) return;
        if (depth >= 2) {
            v.setRotation(0f);
            v.setTranslationX(0f);
            v.setTranslationY(0f);
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) clear(g.getChildAt(i), depth + 1);
        }
    }
}
