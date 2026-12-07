package cat.narezany.margyt;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Счётчик времени и просмотренных видео за день + таймер паузы.
 */
final class UsageStats {

    private UsageStats() {}

    static final String KEY_DAY = "usage_day";
    static final String KEY_SECONDS = "usage_seconds";
    static final String KEY_VIDEOS = "usage_videos";
    static final String KEY_LIMIT = "usage_limit_min";

    private static volatile boolean tickerStarted;
    private static volatile int sessionSeconds;
    private static volatile boolean breakShownForSession;
    private static final Handler HANDLER = new Handler(Looper.getMainLooper());

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(Margy.PREFS, Context.MODE_PRIVATE);
    }

    private static String today() {
        return new SimpleDateFormat("yyyyMMdd", Locale.US).format(new Date());
    }

    private static void ensureToday(SharedPreferences p) {
        String d = today();
        if (!d.equals(p.getString(KEY_DAY, ""))) {
            p.edit().putString(KEY_DAY, d).putInt(KEY_SECONDS, 0).putInt(KEY_VIDEOS, 0).apply();
        }
    }

    static void start(final Context context) {
        if (context == null || tickerStarted) return;
        tickerStarted = true;
        final Context app = context.getApplicationContext();
        HANDLER.postDelayed(new Runnable() {
            @Override
            public void run() {
                try {
                    if (Watch.here() != null) {
                        SharedPreferences p = prefs(app);
                        ensureToday(p);
                        int sec = p.getInt(KEY_SECONDS, 0) + 5;
                        p.edit().putInt(KEY_SECONDS, sec).apply();
                        sessionSeconds += 5;
                        checkLimit(app);
                    }
                } catch (Throwable ignored) {}
                HANDLER.postDelayed(this, 5000L);
            }
        }, 5000L);
    }

    static void videoSeen(Context c) {
        if (c == null) return;
        try {
            SharedPreferences p = prefs(c);
            ensureToday(p);
            p.edit().putInt(KEY_VIDEOS, p.getInt(KEY_VIDEOS, 0) + 1).apply();
        } catch (Throwable ignored) {}
    }

    static int limitMinutes(Context c) {
        if (c == null) return 0;
        try { return prefs(c).getInt(KEY_LIMIT, 0); } catch (Throwable ignored) { return 0; }
    }

    static void setLimitMinutes(Context c, int min) {
        if (c == null) return;
        try { prefs(c).edit().putInt(KEY_LIMIT, min).apply(); } catch (Throwable ignored) {}
        sessionSeconds = 0;
        breakShownForSession = false;
    }

<<<<<<< HEAD
    static int todayMinutes(Context c) {
        if (c == null) return 0;
        try {
            SharedPreferences p = prefs(c);
            ensureToday(p);
            return p.getInt(KEY_SECONDS, 0) / 60;
        } catch (Throwable ignored) { return 0; }
    }

    static int todayVideos(Context c) {
        if (c == null) return 0;
        try {
            SharedPreferences p = prefs(c);
            ensureToday(p);
            return p.getInt(KEY_VIDEOS, 0);
        } catch (Throwable ignored) { return 0; }
    }

=======
>>>>>>> 2d3e18ff6f0aa87bdd89b57a0f4a3a763a241e7e
    static String summary(Context c) {
        if (c == null) return "0 мин";
        try {
            SharedPreferences p = prefs(c);
            ensureToday(p);
            int mins = p.getInt(KEY_SECONDS, 0) / 60;
            int vids = p.getInt(KEY_VIDEOS, 0);
            return Local.of("Сегодня: ") + mins + Local.of(" мин · ") + vids + Local.of(" видео");
        } catch (Throwable ignored) {
            return "0 мин";
        }
    }

    private static void checkLimit(Context app) {
        int limit = limitMinutes(app);
        if (limit <= 0 || breakShownForSession) return;
        if (sessionSeconds < limit * 60) return;
        Activity now = Screen.now();
        if (now == null || now.isFinishing() || now.isDestroyed() || now instanceof SettingsActivity) return;
        breakShownForSession = true;
        Panel p = Panel.with(now, Skin.remembered(now), Local.of("Время перерыва"));
        p.text(Local.of("Вы смотрите TikTok уже ") + (sessionSeconds / 60)
                + Local.of(" мин. Сделайте небольшую паузу."));
        p.action(Local.of("Ещё 15 минут"), true).setOnClickListener(v -> {
            sessionSeconds = Math.max(0, (limit - 15) * 60);
            breakShownForSession = false;
            p.close();
        });
        p.quiet(Text.CLOSE, null);
        p.show();
    }
}
