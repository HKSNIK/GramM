package cat.narezany.margyt;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.SurfaceView;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/**
 * 15 практичных инструментов GramM для ежедневного использования.
 */
final class GramMTools {

    private GramMTools() {}

    static final String KEY_AUTOSCROLL = "gm_autoscroll_sec";
    static final String KEY_FACE_DOWN = "gm_face_down_pause";
    static final String KEY_NIGHT_QUIET = "gm_night_quiet";
    static final String KEY_CINEMA = "gm_cinema_mode";
    static final String KEY_UI_ALPHA = "gm_ui_alpha";
    static final String KEY_SLEEP_MIN = "gm_sleep_min";
    static final String KEY_KEEP_ON = "gm_keep_screen_on";
    static final String KEY_SECURE = "gm_flag_secure";
    static final String KEY_PRIVACY_RECENT = "gm_privacy_recent";
    static final String KEY_MUTE_BTN = "gm_mute_btn";
    static final String KEY_TIME_BAR = "gm_time_bar";
    static final String KEY_SESSION_BADGE = "gm_session_badge";
    static final String KEY_NOTES = "gm_saved_notes";

    private static final int TAG_MUTE = 0x474D4D54;       // "GMMT"
    private static final int TAG_PRIVACY = 0x474D5052;    // "GMPR"
    private static final int TAG_TIME_BAR = 0x474D5442;   // "GMTB"
    private static final int TAG_SESSION = 0x474D5342;    // "GMSB"
    private static final int TAG_SLEEP = 0x474D534C;      // "GMSL"

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final long APP_BOOT = SystemClock.uptimeMillis();
    private static WeakReference<Activity> current = new WeakReference<>(null);
    private static SensorManager sensorManager;
    private static SensorEventListener sensorListener;
    private static volatile boolean nightMutedOnce;
    private static volatile boolean wasFaceDown;
    private static volatile boolean mutedState;
    private static volatile int savedVol = -1;

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(Margy.PREFS, Context.MODE_PRIVATE);
    }

    static boolean isOn(Context c, String key) {
        if (c == null) return false;
        try { return prefs(c).getBoolean(key, false); }
        catch (Throwable ignored) { return false; }
    }

    static void set(Context c, String key, boolean on) {
        if (c != null) {
            try { prefs(c).edit().putBoolean(key, on).apply(); } catch (Throwable ignored) {}
        }
        if (c instanceof Activity) resumed((Activity) c);
    }

    static int getInt(Context c, String key, int def) {
        if (c == null) return def;
        try { return prefs(c).getInt(key, def); }
        catch (Throwable ignored) { return def; }
    }

    static void setInt(Context c, String key, int v) {
        if (c != null) {
            try { prefs(c).edit().putInt(key, v).apply(); } catch (Throwable ignored) {}
        }
        if (c instanceof Activity) resumed((Activity) c);
    }

    static void resumed(Activity activity) {
        if (activity == null || activity.isFinishing()) return;
        boolean own = activity.getClass().getName().startsWith("cat.narezany.margyt.");
        if (own) return;
        current = new WeakReference<>(activity);

        // Снять шторку приватности при возврате
        removeTag(activity, TAG_PRIVACY);

        // Window flags: Keep screen on + Secure + Cinema fullscreen
        try {
            Window w = activity.getWindow();
            if (w != null) {
                if (isOn(activity, KEY_KEEP_ON)) w.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                else w.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

                if (isOn(activity, KEY_SECURE)) w.addFlags(WindowManager.LayoutParams.FLAG_SECURE);
                else w.clearFlags(WindowManager.LayoutParams.FLAG_SECURE);

                View decor = w.getDecorView();
                if (decor != null) {
                    if (isOn(activity, KEY_CINEMA)) {
                        decor.setSystemUiVisibility(
                                View.SYSTEM_UI_FLAG_FULLSCREEN
                                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
                    } else {
                        decor.setSystemUiVisibility(View.SYSTEM_UI_FLAG_VISIBLE);
                    }
                }
            }
        } catch (Throwable ignored) {}

        // Ночная тихая громкость
        if (isOn(activity, KEY_NIGHT_QUIET) && !nightMutedOnce) {
            try {
                int h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
                if (h >= 23 || h < 7) {
                    nightMutedOnce = true;
                    AudioManager am = (AudioManager) activity.getSystemService(Context.AUDIO_SERVICE);
                    if (am != null) {
                        int max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
                        int cur = am.getStreamVolume(AudioManager.STREAM_MUSIC);
                        int cap = Math.max(1, Math.round(max * 0.25f));
                        if (cur > cap) am.setStreamVolume(AudioManager.STREAM_MUSIC, cap, 0);
                    }
                }
            } catch (Throwable ignored) {}
        }

        // Прозрачность кнопок интерфейса
        int alphaPct = getInt(activity, KEY_UI_ALPHA, 100);
        applyUiAlpha(activity, alphaPct / 100f);

        // Кнопка Mute, полоса времени, бейдж сессии
        syncMuteBtn(activity);
        syncTimeBar(activity);
        syncSessionBadge(activity);

        // Автоскролл
        MAIN.removeCallbacks(AUTOSCROLL_TASK);
        int autoSec = getInt(activity, KEY_AUTOSCROLL, 0);
        if (autoSec > 0) MAIN.postDelayed(AUTOSCROLL_TASK, autoSec * 1000L);

        // Таймер сна
        MAIN.removeCallbacks(SLEEP_TASK);
        int sleepMin = getInt(activity, KEY_SLEEP_MIN, 0);
        if (sleepMin > 0) {
            long elapsed = SystemClock.uptimeMillis() - APP_BOOT;
            long left = sleepMin * 60_000L - elapsed;
            MAIN.postDelayed(SLEEP_TASK, Math.max(1000L, left));
        }

        // Автопауза экраном вниз
        if (isOn(activity, KEY_FACE_DOWN)) startSensors(activity);
        else stopSensors();
    }

    static void paused(Activity activity) {
        MAIN.removeCallbacks(AUTOSCROLL_TASK);
        stopSensors();
        if (activity == null) return;
        if (!activity.getClass().getName().startsWith("cat.narezany.margyt.")
                && isOn(activity, KEY_PRIVACY_RECENT)) {
            showPrivacyCover(activity);
        }
    }

    // --------------------------------------------------------- Автоскролл

    private static final Runnable AUTOSCROLL_TASK = new Runnable() {
        @Override
        public void run() {
            Activity a = current.get();
            if (a == null || a.isFinishing()) return;
            int sec = getInt(a, KEY_AUTOSCROLL, 0);
            if (sec <= 0) return;
            if (a.hasWindowFocus()) performSwipeUp(a);
            MAIN.postDelayed(this, sec * 1000L);
        }
    };

    private static void performSwipeUp(Activity a) {
        try {
            int w = a.getResources().getDisplayMetrics().widthPixels;
            int h = a.getResources().getDisplayMetrics().heightPixels;
            float x = w * 0.5f;
            float yStart = h * 0.72f;
            float yEnd = h * 0.24f;
            long downTime = SystemClock.uptimeMillis();
            MotionEvent down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, x, yStart, 0);
            a.dispatchTouchEvent(down);
            down.recycle();
            final int steps = 8;
            for (int i = 1; i <= steps; i++) {
                final int step = i;
                MAIN.postDelayed(() -> {
                    try {
                        float y = yStart + (yEnd - yStart) * (step / (float) steps);
                        long t = SystemClock.uptimeMillis();
                        MotionEvent ev = MotionEvent.obtain(downTime, t,
                                step == steps ? MotionEvent.ACTION_UP : MotionEvent.ACTION_MOVE, x, y, 0);
                        a.dispatchTouchEvent(ev);
                        ev.recycle();
                    } catch (Throwable ignored) {}
                }, i * 24L);
            }
        } catch (Throwable ignored) {}
    }

    // --------------------------------------------------------- Автопауза экраном вниз

    private static void startSensors(Context c) {
        if (sensorListener != null) return;
        try {
            sensorManager = (SensorManager) c.getSystemService(Context.SENSOR_SERVICE);
            if (sensorManager == null) return;
            Sensor acc = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
            if (acc == null) return;
            sensorListener = new SensorEventListener() {
                @Override
                public void onSensorChanged(SensorEvent event) {
                    float z = event.values[2];
                    boolean faceDown = z < -8.2f;
                    if (faceDown && !wasFaceDown) {
                        wasFaceDown = true;
                        Activity cur = current.get();
                        if (cur != null) sendMediaPause(cur);
                    } else if (!faceDown && z > -5.0f) {
                        wasFaceDown = false;
                    }
                }
                @Override public void onAccuracyChanged(Sensor sensor, int accuracy) {}
            };
            sensorManager.registerListener(sensorListener, acc, SensorManager.SENSOR_DELAY_NORMAL);
        } catch (Throwable ignored) {}
    }

    private static void stopSensors() {
        try {
            if (sensorManager != null && sensorListener != null) sensorManager.unregisterListener(sensorListener);
        } catch (Throwable ignored) {}
        sensorListener = null;
    }

    private static void sendMediaPause(Context c) {
        try {
            AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
            if (am == null) return;
            long now = SystemClock.uptimeMillis();
            am.dispatchMediaKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE, 0));
            am.dispatchMediaKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PAUSE, 0));
        } catch (Throwable ignored) {}
    }

    // --------------------------------------------------------- Прозрачность UI

    private static void applyUiAlpha(Activity a, float alpha) {
        try {
            View content = a.findViewById(android.R.id.content);
            if (content instanceof ViewGroup) walkAlpha((ViewGroup) content, alpha, 0);
        } catch (Throwable ignored) {}
    }

    private static void walkAlpha(ViewGroup g, float alpha, int depth) {
        if (depth > 6) return;
        for (int i = 0; i < g.getChildCount(); i++) {
            View ch = g.getChildAt(i);
            if (ch instanceof SurfaceView || ch instanceof TextureView) continue;
            if (ch instanceof ViewGroup) {
                walkAlpha((ViewGroup) ch, alpha, depth + 1);
            } else if (depth >= 3) {
                ch.setAlpha(alpha);
            }
        }
    }

    // --------------------------------------------------------- Кнопка Mute

    private static void syncMuteBtn(Activity a) {
        try {
            ViewGroup decor = (ViewGroup) a.getWindow().getDecorView();
            if (decor == null) return;
            View btn = decor.findViewWithTag(TAG_MUTE);
            if (!isOn(a, KEY_MUTE_BTN)) {
                if (btn != null) decor.removeView(btn);
                return;
            }
            if (btn == null) {
                float d = a.getResources().getDisplayMetrics().density;
                TextView pill = new TextView(a);
                pill.setTag(TAG_MUTE);
                pill.setText(mutedState ? "🔇" : "🔊");
                pill.setTextColor(0xFFFFFFFF);
                pill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
                pill.setGravity(Gravity.CENTER);
                GradientDrawable bg = new GradientDrawable();
                bg.setShape(GradientDrawable.OVAL);
                bg.setColor(0x881C1C1E);
                bg.setStroke(Math.round(1.5f * d), 0x888E8E93);
                pill.setBackground(bg);
                FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                        Math.round(34 * d), Math.round(34 * d), Gravity.TOP | Gravity.START);
                lp.topMargin = Math.round(96 * d);
                lp.leftMargin = Math.round(12 * d);
                pill.setOnClickListener(v -> {
                    AudioManager am = (AudioManager) a.getSystemService(Context.AUDIO_SERVICE);
                    if (am == null) return;
                    if (!mutedState) {
                        savedVol = am.getStreamVolume(AudioManager.STREAM_MUSIC);
                        am.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0);
                        mutedState = true;
                    } else {
                        int target = savedVol > 0 ? savedVol : Math.max(1, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC) / 3);
                        am.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0);
                        mutedState = false;
                    }
                    pill.setText(mutedState ? "🔇" : "🔊");
                });
                decor.addView(pill, lp);
            }
        } catch (Throwable ignored) {}
    }

    // --------------------------------------------------------- Полоса лимита и бейдж сессии

    private static void syncTimeBar(Activity a) {
        try {
            ViewGroup decor = (ViewGroup) a.getWindow().getDecorView();
            if (decor == null) return;
            View bar = decor.findViewWithTag(TAG_TIME_BAR);
            if (!isOn(a, KEY_TIME_BAR)) {
                if (bar != null) decor.removeView(bar);
                return;
            }
            int limit = Math.max(15, UsageStats.limitMinutes(a));
            float ratio = Math.min(1f, UsageStats.todayMinutes(a) / (float) limit);
            float d = a.getResources().getDisplayMetrics().density;
            int w = a.getResources().getDisplayMetrics().widthPixels;
            if (bar == null) {
                bar = new View(a);
                bar.setTag(TAG_TIME_BAR);
                bar.setClickable(false);
                decor.addView(bar, new FrameLayout.LayoutParams(Math.max(4, Math.round(w * ratio)), Math.round(3 * d), Gravity.TOP | Gravity.START));
            } else {
                ViewGroup.LayoutParams lp = bar.getLayoutParams();
                lp.width = Math.max(4, Math.round(w * ratio));
                bar.setLayoutParams(lp);
            }
            bar.setBackgroundColor(ratio >= 0.9f ? 0xFFE53935 : 0xCCFFFFFF);
        } catch (Throwable ignored) {}
    }

    private static void syncSessionBadge(Activity a) {
        try {
            ViewGroup decor = (ViewGroup) a.getWindow().getDecorView();
            if (decor == null) return;
            View v = decor.findViewWithTag(TAG_SESSION);
            if (!isOn(a, KEY_SESSION_BADGE)) {
                if (v != null) decor.removeView(v);
                return;
            }
            float d = a.getResources().getDisplayMetrics().density;
            TextView tv;
            if (v instanceof TextView) {
                tv = (TextView) v;
            } else {
                tv = new TextView(a);
                tv.setTag(TAG_SESSION);
                tv.setClickable(false);
                tv.setTextColor(0xFFF2F2F7);
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
                tv.setTypeface(Typeface.MONOSPACE);
                tv.setPadding(Math.round(8 * d), Math.round(4 * d), Math.round(8 * d), Math.round(4 * d));
                GradientDrawable bg = new GradientDrawable();
                bg.setColor(0x991C1C1E);
                bg.setCornerRadius(Math.round(8 * d));
                tv.setBackground(bg);
                FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
                lp.topMargin = Math.round(138 * d);
                lp.leftMargin = Math.round(12 * d);
                decor.addView(tv, lp);
            }
            tv.setText(String.format(Locale.US, "%d мин · %d видео",
                    UsageStats.todayMinutes(a), UsageStats.todayVideos(a)));
        } catch (Throwable ignored) {}
    }

    // --------------------------------------------------------- Скрытие в Недавних + Таймер сна

    private static void showPrivacyCover(Activity a) {
        try {
            ViewGroup decor = (ViewGroup) a.getWindow().getDecorView();
            if (decor == null || decor.findViewWithTag(TAG_PRIVACY) != null) return;
            View v = new View(a);
            v.setTag(TAG_PRIVACY);
            v.setBackgroundColor(Color.BLACK);
            decor.addView(v, new FrameLayout.LayoutParams(-1, -1));
            v.bringToFront();
        } catch (Throwable ignored) {}
    }

    private static final Runnable SLEEP_TASK = () -> {
        Activity a = current.get();
        if (a == null || a.isFinishing()) return;
        sendMediaPause(a);
        try {
            ViewGroup decor = (ViewGroup) a.getWindow().getDecorView();
            if (decor == null || decor.findViewWithTag(TAG_SLEEP) != null) return;
            LinearLayout cover = new LinearLayout(a);
            cover.setTag(TAG_SLEEP);
            cover.setOrientation(LinearLayout.VERTICAL);
            cover.setGravity(Gravity.CENTER);
            cover.setBackgroundColor(0xF50B0B0D);
            cover.setClickable(true);
            TextView t = new TextView(a);
            t.setText("🌙 Таймер сна GramM\n\nВремя вышло — пора отдыхать.\n(нажми, чтобы закрыть)");
            t.setTextColor(0xFFF2F2F7);
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
            t.setGravity(Gravity.CENTER);
            cover.addView(t);
            cover.setOnClickListener(v -> decor.removeView(cover));
            decor.addView(cover, new FrameLayout.LayoutParams(-1, -1));
            cover.bringToFront();
        } catch (Throwable ignored) {}
    };

    private static void removeTag(Activity a, int tag) {
        try {
            ViewGroup decor = (ViewGroup) a.getWindow().getDecorView();
            if (decor == null) return;
            View v = decor.findViewWithTag(tag);
            if (v != null) decor.removeView(v);
        } catch (Throwable ignored) {}
    }

    // --------------------------------------------------------- Заметки, Буфер, Перезапуск

    static void saveClipboardNote(Context c) {
        try {
            ClipboardManager cm = (ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm == null || !cm.hasPrimaryClip()) {
                Toast.makeText(c, "Буфер обмена пуст", Toast.LENGTH_SHORT).show();
                return;
            }
            CharSequence txt = cm.getPrimaryClip().getItemAt(0).coerceToText(c);
            String s = txt == null ? "" : txt.toString().trim();
            if (s.isEmpty()) {
                Toast.makeText(c, "В буфере нет текста", Toast.LENGTH_SHORT).show();
                return;
            }
            List<String> list = notesList(c);
            list.add(0, s);
            while (list.size() > 20) list.remove(list.size() - 1);
            JSONArray arr = new JSONArray(list);
            prefs(c).edit().putString(KEY_NOTES, arr.toString()).apply();
            Toast.makeText(c, "Сохранено в заметки GramM", Toast.LENGTH_SHORT).show();
        } catch (Throwable ignored) {}
    }

    static List<String> notesList(Context c) {
        List<String> out = new ArrayList<>();
        try {
            String raw = prefs(c).getString(KEY_NOTES, "[]");
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) out.add(arr.optString(i));
        } catch (Throwable ignored) {}
        return out;
    }

    static String notesSummary(Context c) {
        int n = notesList(c).size();
        return n == 0 ? "Пусто" : ("Сохранено: " + n);
    }

    static void clearNotes(Context c) {
        try { prefs(c).edit().putString(KEY_NOTES, "[]").apply(); } catch (Throwable ignored) {}
    }

    static void cleanClipboardNow(Context c) {
        try {
            ClipboardManager cm = (ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm == null || !cm.hasPrimaryClip()) {
                Toast.makeText(c, "Буфер обмена пуст", Toast.LENGTH_SHORT).show();
                return;
            }
            String s = String.valueOf(cm.getPrimaryClip().getItemAt(0).coerceToText(c)).trim();
            int q = s.indexOf('?');
            if (q > 0 && (s.contains("tiktok.com") || s.contains("vm.tiktok"))) {
                String clean = s.substring(0, q);
                cm.setPrimaryClip(ClipData.newPlainText("GramM", clean));
                Toast.makeText(c, "Ссылка очищена от меток", Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(c, "В буфере нет TikTok-ссылки с метками", Toast.LENGTH_SHORT).show();
            }
        } catch (Throwable ignored) {}
    }

    static void restartApp(Activity a) {
        try {
            Intent i = a.getPackageManager().getLaunchIntentForPackage(a.getPackageName());
            if (i != null) {
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                a.startActivity(i);
            }
            android.os.Process.killProcess(android.os.Process.myPid());
        } catch (Throwable ignored) {}
    }
}
