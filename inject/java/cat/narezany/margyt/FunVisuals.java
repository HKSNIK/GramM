package cat.narezany.margyt;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.ActionMode;
import android.view.Choreographer;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.Menu;
import android.view.MenuItem;
import android.view.MotionEvent;
import android.view.SearchEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.widget.FrameLayout;

import java.lang.ref.WeakReference;
import java.util.Locale;
import java.util.Random;

/**
 * Визуальные приколюшки GramM:
 * - Австралийский режим (переворот 180°)
 * - VHS / старый телевизор
 * - Фонарик в темноте
 * - Снегопад из гирек
 * - Игровой HUD (FPS, RAM, наклон, сессия, метры)
 * - Уровень строителя
 * - Режим немого кино
 * - Капли дождя на стекле
 * - Землетрясение при встряске
 * - Счётчик просвайпанных метров
 */
final class FunVisuals {

    private FunVisuals() {}

    static final String KEY_AUSTRALIA = "fun_australia";
    static final String KEY_VHS = "fun_vhs";
    static final String KEY_FLASHLIGHT = "fun_flashlight";
    static final String KEY_SNOW = "fun_snow";
    static final String KEY_HUD = "fun_hud";
    static final String KEY_LEVEL = "fun_level";
    static final String KEY_SILENT = "fun_silent";
    static final String KEY_RAIN = "fun_rain";
    static final String KEY_QUAKE = "fun_quake";
    static final String KEY_METERS = "fun_meters_on";
    static final String KEY_METERS_VAL = "fun_meters_val";

    private static final int TAG_OVERLAY = 0x47524656; // "GRFV"
    private static final int TAG_CALLBACK = 0x47524643; // "GRFC"
    private static final long SESSION_START = SystemClock.uptimeMillis();

    private static SensorManager sensorManager;
    private static SensorEventListener sensorListener;
    private static volatile float tiltDeg;
    private static volatile float lastTouchX = -1f, lastTouchY = -1f;
    private static volatile float prevMoveX = -1f, prevMoveY = -1f;
    private static volatile float pendingMeters;
    private static volatile long quakeUntilMs;
    private static volatile long lastQuakeTriggerMs;
    private static WeakReference<Activity> activeAct = new WeakReference<>(null);
    private static WeakReference<Overlay> activeOverlay = new WeakReference<>(null);

    static boolean isOn(Context c, String key) {
        if (c == null) return false;
        try {
            return c.getSharedPreferences(Margy.PREFS, Context.MODE_PRIVATE).getBoolean(key, false);
        } catch (Throwable ignored) {
            return false;
        }
    }

    static void set(Context c, String key, boolean on) {
        if (c != null) {
            try {
                c.getSharedPreferences(Margy.PREFS, Context.MODE_PRIVATE)
                        .edit().putBoolean(key, on).apply();
            } catch (Throwable ignored) {}
        }
        if (c instanceof Activity) {
            resumed((Activity) c);
        }
    }

    static float meters(Context c) {
        if (c == null) return 0f;
        try {
            return c.getSharedPreferences(Margy.PREFS, Context.MODE_PRIVATE).getFloat(KEY_METERS_VAL, 0f) + pendingMeters;
        } catch (Throwable ignored) {
            return pendingMeters;
        }
    }

    static String metersText(Context c) {
        float m = meters(c);
        if (m >= 1000f) return String.format(Locale.US, "%.2f км", m / 1000f);
        return String.format(Locale.US, "%.1f м", m);
    }

    private static void flushMeters(Context c) {
        if (c == null || pendingMeters <= 0.01f) return;
        try {
            android.content.SharedPreferences p = c.getSharedPreferences(Margy.PREFS, Context.MODE_PRIVATE);
            float total = p.getFloat(KEY_METERS_VAL, 0f) + pendingMeters;
            pendingMeters = 0f;
            p.edit().putFloat(KEY_METERS_VAL, total).apply();
        } catch (Throwable ignored) {}
    }

    private static boolean anyOverlayNeeded(Context c) {
        return isOn(c, KEY_VHS) || isOn(c, KEY_FLASHLIGHT) || isOn(c, KEY_SNOW)
                || isOn(c, KEY_HUD) || isOn(c, KEY_LEVEL) || isOn(c, KEY_SILENT)
                || isOn(c, KEY_RAIN) || isOn(c, KEY_METERS);
    }

    static void resumed(Activity activity) {
        if (activity == null || activity.isFinishing()) return;
        boolean own = activity.getClass().getName().startsWith("cat.narezany.margyt.");
        if (own) return;
        activeAct = new WeakReference<>(activity);

        // 1. Австралийский режим (180°)
        try {
            View content = activity.findViewById(android.R.id.content);
            if (content != null) {
                content.setRotation(isOn(activity, KEY_AUSTRALIA) ? 180f : 0f);
            }
        } catch (Throwable ignored) {}

        // 2. Оверлей
        try {
            ViewGroup decor = (ViewGroup) activity.getWindow().getDecorView();
            if (decor != null) {
                View existing = decor.findViewWithTag(TAG_OVERLAY);
                if (anyOverlayNeeded(activity)) {
                    Overlay ov;
                    if (existing instanceof Overlay) {
                        ov = (Overlay) existing;
                    } else {
                        ov = new Overlay(activity);
                        ov.setTag(TAG_OVERLAY);
                        decor.addView(ov, new FrameLayout.LayoutParams(-1, -1));
                    }
                    ov.bringToFront();
                    ov.startLoop();
                    activeOverlay = new WeakReference<>(ov);
                    if (isOn(activity, KEY_FLASHLIGHT) || isOn(activity, KEY_METERS)) {
                        hookTouch(activity);
                    }
                } else if (existing != null) {
                    if (existing instanceof Overlay) ((Overlay) existing).stopLoop();
                    decor.removeView(existing);
                }
            }
        } catch (Throwable ignored) {}

        // 3. Датчики для HUD, Уровня и Землетрясения
        if (isOn(activity, KEY_HUD) || isOn(activity, KEY_LEVEL) || isOn(activity, KEY_QUAKE)) {
            startSensors(activity);
        } else {
            stopSensors();
        }
    }

    static void paused(Activity activity) {
        stopSensors();
        if (activity != null) flushMeters(activity);
        if (activity == null) return;
        try {
            View content = activity.findViewById(android.R.id.content);
            if (content != null) {
                content.setTranslationX(0f);
                content.setTranslationY(0f);
            }
            ViewGroup decor = (ViewGroup) activity.getWindow().getDecorView();
            if (decor != null) {
                View existing = decor.findViewWithTag(TAG_OVERLAY);
                if (existing instanceof Overlay) ((Overlay) existing).stopLoop();
            }
        } catch (Throwable ignored) {}
    }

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
                    float x = event.values[0], y = event.values[1], z = event.values[2];
                    tiltDeg = (float) Math.toDegrees(Math.atan2(x, Math.max(0.1f, y)));
                    Activity cur = activeAct.get();
                    if (cur != null && !cur.isFinishing() && isOn(cur, KEY_QUAKE)) {
                        double mag = Math.sqrt(x * x + y * y + z * z);
                        long now = SystemClock.uptimeMillis();
                        if (mag > 22.0 && now - lastQuakeTriggerMs > 1600L) {
                            lastQuakeTriggerMs = now;
                            quakeUntilMs = now + 1100L;
                            triggerQuake(cur);
                        }
                    }
                }
                @Override public void onAccuracyChanged(Sensor sensor, int accuracy) {}
            };
            sensorManager.registerListener(sensorListener, acc, SensorManager.SENSOR_DELAY_UI);
        } catch (Throwable ignored) {}
    }

    private static void triggerQuake(Activity activity) {
        try {
            View content = activity.findViewById(android.R.id.content);
            if (content == null) return;
            content.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            final Handler h = new Handler(Looper.getMainLooper());
            final Random r = new Random();
            final float d = activity.getResources().getDisplayMetrics().density;
            Runnable shake = new Runnable() {
                @Override
                public void run() {
                    if (activity.isFinishing() || SystemClock.uptimeMillis() > quakeUntilMs) {
                        content.setTranslationX(0f);
                        content.setTranslationY(0f);
                        return;
                    }
                    content.setTranslationX((r.nextFloat() - 0.5f) * 18f * d);
                    content.setTranslationY((r.nextFloat() - 0.5f) * 18f * d);
                    h.postDelayed(this, 30L);
                }
            };
            h.post(shake);
        } catch (Throwable ignored) {}
    }

    private static void stopSensors() {
        try {
            if (sensorManager != null && sensorListener != null) {
                sensorManager.unregisterListener(sensorListener);
            }
        } catch (Throwable ignored) {}
        sensorListener = null;
    }

    private static void hookTouch(Activity activity) {
        try {
            Window w = activity.getWindow();
            if (w == null) return;
            View decor = w.getDecorView();
            if (decor == null || decor.getTag(TAG_CALLBACK) != null) return;
            final Window.Callback orig = w.getCallback();
            if (orig == null) return;
            decor.setTag(TAG_CALLBACK, Boolean.TRUE);
            final float pxPerMeter = activity.getResources().getDisplayMetrics().ydpi * 39.3701f;
            w.setCallback(new Window.Callback() {
                @Override public boolean dispatchKeyEvent(KeyEvent e) { return orig.dispatchKeyEvent(e); }
                @Override public boolean dispatchKeyShortcutEvent(KeyEvent e) { return orig.dispatchKeyShortcutEvent(e); }
                @Override public boolean dispatchTouchEvent(MotionEvent e) {
                    if (e != null) {
                        float x = e.getRawX(), y = e.getRawY();
                        lastTouchX = x;
                        lastTouchY = y;
                        int act = e.getActionMasked();
                        if (act == MotionEvent.ACTION_DOWN) {
                            prevMoveX = x;
                            prevMoveY = y;
                        } else if (act == MotionEvent.ACTION_MOVE && prevMoveY >= 0f) {
                            float dy = Math.abs(y - prevMoveY);
                            float dx = Math.abs(x - prevMoveX);
                            if (dy > dx && dy < 400f && pxPerMeter > 0f) {
                                pendingMeters += dy / pxPerMeter;
                            }
                            prevMoveX = x;
                            prevMoveY = y;
                        } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                            prevMoveX = -1f;
                            prevMoveY = -1f;
                        }
                    }
                    return orig.dispatchTouchEvent(e);
                }
                @Override public boolean dispatchTrackballEvent(MotionEvent e) { return orig.dispatchTrackballEvent(e); }
                @Override public boolean dispatchGenericMotionEvent(MotionEvent e) { return orig.dispatchGenericMotionEvent(e); }
                @Override public boolean dispatchPopulateAccessibilityEvent(AccessibilityEvent e) { return orig.dispatchPopulateAccessibilityEvent(e); }
                @Override public View onCreatePanelView(int f) { return orig.onCreatePanelView(f); }
                @Override public boolean onCreatePanelMenu(int f, Menu m) { return orig.onCreatePanelMenu(f, m); }
                @Override public boolean onPreparePanel(int f, View v, Menu m) { return orig.onPreparePanel(f, v, m); }
                @Override public boolean onMenuOpened(int f, Menu m) { return orig.onMenuOpened(f, m); }
                @Override public boolean onMenuItemSelected(int f, MenuItem i) { return orig.onMenuItemSelected(f, i); }
                @Override public void onWindowAttributesChanged(WindowManager.LayoutParams a) { orig.onWindowAttributesChanged(a); }
                @Override public void onContentChanged() { orig.onContentChanged(); }
                @Override public void onWindowFocusChanged(boolean h) { orig.onWindowFocusChanged(h); }
                @Override public void onAttachedToWindow() { orig.onAttachedToWindow(); }
                @Override public void onDetachedFromWindow() { orig.onDetachedFromWindow(); }
                @Override public void onPanelClosed(int f, Menu m) { orig.onPanelClosed(f, m); }
                @Override public boolean onSearchRequested() { return orig.onSearchRequested(); }
                @Override public boolean onSearchRequested(SearchEvent s) { return orig.onSearchRequested(s); }
                @Override public ActionMode onWindowStartingActionMode(ActionMode.Callback c) { return orig.onWindowStartingActionMode(c); }
                @Override public ActionMode onWindowStartingActionMode(ActionMode.Callback c, int t) { return orig.onWindowStartingActionMode(c, t); }
                @Override public void onActionModeStarted(ActionMode m) { orig.onActionModeStarted(m); }
                @Override public void onActionModeFinished(ActionMode m) { orig.onActionModeFinished(m); }
            });
        } catch (Throwable ignored) {}
    }

    private static final class Overlay extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint clearPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Random rnd = new Random();
        private boolean looping;
        private long frameCount;
        private long lastFpsTime = SystemClock.uptimeMillis();
        private int currentFps = 60;

        private final float[] sx = new float[18];
        private final float[] sy = new float[18];
        private final float[] sv = new float[18];
        private final float[] sr = new float[18];
        private boolean snowInit;

        private final float[] rx = new float[14];
        private final float[] ry = new float[14];
        private final float[] rv = new float[14];
        private final float[] rr = new float[14];
        private boolean rainInit;

        private static final String[] TITLES = {
                "Акт I. «Щас ещё одно видео и спать»",
                "Акт II. Лента затягивает…",
                "Акт III. Пальцы сами свайпают",
                "Акт IV. Где мои полчаса жизни?",
                "Антракт. Пора выпить воды"
        };

        Overlay(Context context) {
            super(context);
            setClickable(false);
            setFocusable(false);
            clearPaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR));
            setLayerType(LAYER_TYPE_HARDWARE, null);
        }

        private final Choreographer.FrameCallback frameCb = new Choreographer.FrameCallback() {
            @Override
            public void doFrame(long frameTimeNanos) {
                if (!looping) return;
                frameCount++;
                long now = SystemClock.uptimeMillis();
                if (now - lastFpsTime >= 1000L) {
                    currentFps = (int) (frameCount * 1000L / Math.max(1L, now - lastFpsTime));
                    frameCount = 0;
                    lastFpsTime = now;
                }
                invalidate();
                Choreographer.getInstance().postFrameCallback(this);
            }
        };

        void startLoop() {
            if (looping) return;
            looping = true;
            Choreographer.getInstance().postFrameCallback(frameCb);
        }

        void stopLoop() {
            looping = false;
            Choreographer.getInstance().removeFrameCallback(frameCb);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            Context c = getContext();
            float d = getResources().getDisplayMetrics().density;
            long now = SystemClock.uptimeMillis();

            // 1. Фонарик в темноте
            if (isOn(c, KEY_FLASHLIGHT)) {
                int saved = canvas.saveLayer(0, 0, w, h, null);
                canvas.drawColor(0xEB000000);
                float fx = lastTouchX >= 0 ? lastTouchX : w * 0.5f;
                float fy = lastTouchY >= 0 ? lastTouchY : h * 0.45f;
                float radius = 115f * d;
                clearPaint.setShader(new RadialGradient(fx, fy, radius,
                        new int[]{0xFFFFFFFF, 0xCCFFFFFF, 0x00FFFFFF},
                        new float[]{0f, 0.65f, 1f}, Shader.TileMode.CLAMP));
                canvas.drawCircle(fx, fy, radius, clearPaint);
                clearPaint.setShader(null);
                canvas.restoreToCount(saved);
            }

            // 2. Капли дождя на стекле
            if (isOn(c, KEY_RAIN)) {
                if (!rainInit) {
                    rainInit = true;
                    for (int i = 0; i < rx.length; i++) {
                        rx[i] = rnd.nextFloat() * w;
                        ry[i] = rnd.nextFloat() * h;
                        rv[i] = (1.8f + rnd.nextFloat() * 3.0f) * d;
                        rr[i] = (3.5f + rnd.nextFloat() * 4.5f) * d;
                    }
                }
                for (int i = 0; i < rx.length; i++) {
                    ry[i] += rv[i];
                    if (ry[i] > h + 24f * d) {
                        ry[i] = -20f * d;
                        rx[i] = rnd.nextFloat() * w;
                    }
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(0x38FFFFFF);
                    canvas.drawOval(rx[i] - rr[i] * 0.65f, ry[i] - rr[i],
                            rx[i] + rr[i] * 0.65f, ry[i] + rr[i], paint);
                    paint.setColor(0x88FFFFFF);
                    canvas.drawCircle(rx[i] - rr[i] * 0.2f, ry[i] - rr[i] * 0.35f, rr[i] * 0.2f, paint);
                }
            }

            // 3. VHS / Старый телевизор
            if (isOn(c, KEY_VHS)) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(1f * d);
                paint.setColor(0x24FFFFFF);
                float step = 5f * d;
                float offset = (now % 200) / 200f * step;
                for (float y = offset; y < h; y += step) {
                    canvas.drawLine(0, y, w, y, paint);
                }
                if (rnd.nextInt(18) == 0) {
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(0x38FFFFFF);
                    float gy = rnd.nextFloat() * h;
                    canvas.drawRect(0, gy, w, gy + (2f + rnd.nextFloat() * 5f) * d, paint);
                }
                paint.setStyle(Paint.Style.FILL);
                paint.setTextSize(13f * d);
                paint.setTypeface(Typeface.MONOSPACE);
                boolean blink = (now / 500L) % 2 == 0;
                paint.setColor(blink ? 0xFFE53935 : 0x66E53935);
                canvas.drawCircle(w - 66f * d, 56f * d, 4.5f * d, paint);
                paint.setColor(0xDDFFFFFF);
                canvas.drawText("REC", w - 56f * d, 60f * d, paint);
                long sec = (now - SESSION_START) / 1000L;
                String tc = String.format(Locale.US, "CH-03 %02d:%02d", (sec / 60) % 60, sec % 60);
                canvas.drawText(tc, 18f * d, h - 28f * d, paint);
            }

            // 4. Снегопад из гирек
            if (isOn(c, KEY_SNOW)) {
                if (!snowInit) {
                    snowInit = true;
                    for (int i = 0; i < sx.length; i++) {
                        sx[i] = rnd.nextFloat() * w;
                        sy[i] = rnd.nextFloat() * h;
                        sv[i] = (1.1f + rnd.nextFloat() * 1.8f) * d;
                        sr[i] = (7f + rnd.nextFloat() * 6f) * d;
                    }
                }
                for (int i = 0; i < sx.length; i++) {
                    sy[i] += sv[i];
                    sx[i] += (float) Math.sin(sy[i] / (40f * d) + i) * 0.7f * d;
                    if (sy[i] > h + 30f * d) {
                        sy[i] = -20f * d;
                        sx[i] = rnd.nextFloat() * w;
                    }
                    drawMiniWeight(canvas, sx[i], sy[i], sr[i], 0x99E5E5EA, 0xCC2C2C2E);
                }
            }

            // 5. Режим немого кино
            if (isOn(c, KEY_SILENT)) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(16f * d);
                paint.setColor(0xCC000000);
                canvas.drawRect(0, 0, w, h, paint);
                long cycle = (now - SESSION_START) % 35_000L;
                if (cycle < 2800L) {
                    int idx = (int) (((now - SESSION_START) / 35_000L) % TITLES.length);
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(0xEA111111);
                    canvas.drawRect(0, 0, w, h, paint);
                    paint.setColor(0xFFF2F2F7);
                    paint.setStrokeWidth(2f * d);
                    paint.setStyle(Paint.Style.STROKE);
                    canvas.drawRect(22f * d, h * 0.38f, w - 22f * d, h * 0.62f, paint);
                    paint.setStyle(Paint.Style.FILL);
                    paint.setTextAlign(Paint.Align.CENTER);
                    paint.setTextSize(17f * d);
                    paint.setTypeface(Typeface.SERIF);
                    canvas.drawText(TITLES[idx], w * 0.5f, h * 0.51f, paint);
                    paint.setTextAlign(Paint.Align.LEFT);
                }
            }

            // 6. Уровень строителя
            if (isOn(c, KEY_LEVEL)) {
                float barW = 140f * d, barH = 18f * d;
                float bx = (w - barW) * 0.5f, by = 44f * d;
                boolean crooked = Math.abs(tiltDeg) > 15f;
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(crooked ? 0xCC991B1B : 0xAA1C1C1E);
                canvas.drawRoundRect(bx, by, bx + barW, by + barH, barH * 0.5f, barH * 0.5f, paint);
                float norm = Math.max(-1f, Math.min(1f, tiltDeg / 45f));
                float dotX = bx + barW * 0.5f + norm * (barW * 0.4f);
                paint.setColor(crooked ? 0xFFFCA5A5 : 0xFFE5E5EA);
                canvas.drawCircle(dotX, by + barH * 0.5f, 6f * d, paint);
                if (crooked) {
                    paint.setTextAlign(Paint.Align.CENTER);
                    paint.setTextSize(11f * d);
                    paint.setTypeface(Typeface.DEFAULT_BOLD);
                    paint.setColor(0xFFFFFFFF);
                    canvas.drawText("Выровняй телефон!", w * 0.5f, by + barH + 14f * d, paint);
                    paint.setTextAlign(Paint.Align.LEFT);
                }
            }

            // 7. Игровой HUD / Просвайпанные метры
            boolean hudOn = isOn(c, KEY_HUD);
            boolean metersOn = isOn(c, KEY_METERS);
            if (hudOn || metersOn) {
                Runtime rt = Runtime.getRuntime();
                long usedMb = (rt.totalMemory() - rt.freeMemory()) >> 20;
                long sec = (now - SESSION_START) / 1000L;
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(0xAA1C1C1E);
                if (hudOn) {
                    canvas.drawRoundRect(12f * d, 44f * d, 162f * d, metersOn ? 98f * d : 84f * d, 8f * d, 8f * d, paint);
                    paint.setColor(0xFFF2F2F7);
                    paint.setTextSize(10.5f * d);
                    paint.setTypeface(Typeface.MONOSPACE);
                    canvas.drawText(String.format(Locale.US, "FPS %d • %d MB", currentFps, usedMb), 20f * d, 60f * d, paint);
                    paint.setColor(0xFFAEAEB2);
                    canvas.drawText(String.format(Locale.US, "TIME %02d:%02d • %.0f°", sec / 60, sec % 60, tiltDeg), 20f * d, 75f * d, paint);
                    if (metersOn) {
                        canvas.drawText("SCROLL " + metersText(c), 20f * d, 90f * d, paint);
                    }
                } else {
                    canvas.drawRoundRect(12f * d, 44f * d, 130f * d, 68f * d, 8f * d, 8f * d, paint);
                    paint.setColor(0xFFF2F2F7);
                    paint.setTextSize(10.5f * d);
                    paint.setTypeface(Typeface.MONOSPACE);
                    canvas.drawText("SCROLL " + metersText(c), 20f * d, 60f * d, paint);
                }
            }
        }

        private void drawMiniWeight(Canvas canvas, float cx, float cy, float r, int fill, int stroke) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Math.max(1.5f, r * 0.22f));
            paint.setColor(fill);
            canvas.drawCircle(cx, cy - r * 0.85f, r * 0.36f, paint);
            paint.setStyle(Paint.Style.FILL);
            canvas.drawRoundRect(cx - r * 0.72f, cy - r * 0.52f, cx + r * 0.72f, cy + r * 0.78f,
                    r * 0.3f, r * 0.3f, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setColor(stroke);
            paint.setStrokeWidth(Math.max(1f, r * 0.1f));
            canvas.drawRoundRect(cx - r * 0.72f, cy - r * 0.52f, cx + r * 0.72f, cy + r * 0.78f,
                    r * 0.3f, r * 0.3f, paint);
        }
    }
}
