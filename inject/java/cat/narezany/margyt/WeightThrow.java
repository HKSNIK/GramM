package cat.narezany.margyt;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Приколюшка GramM: бросаться гирьками в экран (в том числе по встряске),
 * гири могут оставаться на дне экрана и кататься при наклоне, а на экране
 * остаются трещины и считается количество попаданий.
 */
final class WeightThrow {

    private WeightThrow() {}

    static final String KEY = "fun_weights";
    static final String KEY_BIG = "fun_weights_big";
    static final String KEY_SHAKE = "fun_weights_shake";
    static final String KEY_FLOOR = "fun_weights_floor";
    static final String KEY_HITS = "fun_weights_hits";

    private static final int OVERLAY_TAG = 0x47525754; // "GRWT"
    private static final int BUTTON_TAG = 0x47525742;  // "GRWB"

    private static volatile Boolean cached, cachedBig, cachedShake, cachedFloor;
    private static volatile Bitmap bigBitmap;
    private static SensorManager sensorManager;
    private static SensorEventListener sensorListener;
    private static WeakReference<Activity> activeActivity = new WeakReference<Activity>(null);
    private static volatile float tiltX;
    private static volatile long lastShakeMs;

    static boolean isOn(Context c) {
        if (cached != null) return cached;
        return cached = readBool(c, KEY, false);
    }

    static void set(Context c, boolean on) {
        cached = on;
        writeBool(c, KEY, on);
        if (c instanceof Activity) {
            if (on) resumed((Activity) c);
            else detach((Activity) c);
        }
    }

    static boolean isBig(Context c) {
        if (cachedBig != null) return cachedBig;
        return cachedBig = readBool(c, KEY_BIG, false);
    }

    static void setBig(Context c, boolean v) { cachedBig = v; writeBool(c, KEY_BIG, v); }

    static boolean isShakeOn(Context c) {
        if (cachedShake != null) return cachedShake;
        return cachedShake = readBool(c, KEY_SHAKE, false);
    }

    static void setShakeOn(Context c, boolean v) {
        cachedShake = v;
        writeBool(c, KEY_SHAKE, v);
        if (c instanceof Activity) syncSensors((Activity) c);
    }

    static boolean isFloorOn(Context c) {
        if (cachedFloor != null) return cachedFloor;
        return cachedFloor = readBool(c, KEY_FLOOR, false);
    }

    static void setFloorOn(Context c, boolean v) {
        cachedFloor = v;
        writeBool(c, KEY_FLOOR, v);
        if (c instanceof Activity) syncSensors((Activity) c);
    }

    static int hits(Context c) {
        if (c == null) return 0;
        try { return c.getSharedPreferences(Margy.PREFS, Context.MODE_PRIVATE).getInt(KEY_HITS, 0); }
        catch (Throwable ignored) { return 0; }
    }

    private static void addHit(Context c) {
        if (c == null) return;
        try {
            c.getSharedPreferences(Margy.PREFS, Context.MODE_PRIVATE)
                    .edit().putInt(KEY_HITS, hits(c) + 1).apply();
        } catch (Throwable ignored) {}
    }

    private static boolean readBool(Context c, String k, boolean def) {
        if (c == null) return def;
        try { return c.getSharedPreferences(Margy.PREFS, Context.MODE_PRIVATE).getBoolean(k, def); }
        catch (Throwable ignored) { return def; }
    }

    private static void writeBool(Context c, String k, boolean v) {
        if (c == null) return;
        try { c.getSharedPreferences(Margy.PREFS, Context.MODE_PRIVATE).edit().putBoolean(k, v).apply(); }
        catch (Throwable ignored) {}
    }

    static void resumed(Activity activity) {
        if (activity == null) return;
        activeActivity = new WeakReference<Activity>(activity);
        if (isOn(activity)) {
            attach(activity);
            syncSensors(activity);
        } else {
            detach(activity);
            stopSensors();
        }
    }

    static void paused() {
        stopSensors();
    }

    static void throwNow(Activity activity) {
        if (activity == null || activity.isFinishing()) return;
        Overlay overlay = ensureOverlay(activity);
        if (overlay == null) return;
        int w = overlay.getWidth() > 0 ? overlay.getWidth() : activity.getResources().getDisplayMetrics().widthPixels;
        int h = overlay.getHeight() > 0 ? overlay.getHeight() : activity.getResources().getDisplayMetrics().heightPixels;
        overlay.launchTo(w * 0.5f, h * 0.45f, isBig(activity));
    }

    static void volley(Activity activity) {
        if (activity == null || activity.isFinishing()) return;
        Overlay overlay = ensureOverlay(activity);
        if (overlay == null) return;
        int w = overlay.getWidth() > 0 ? overlay.getWidth() : activity.getResources().getDisplayMetrics().widthPixels;
        int h = overlay.getHeight() > 0 ? overlay.getHeight() : activity.getResources().getDisplayMetrics().heightPixels;
        Random r = new Random();
        boolean big = isBig(activity);
        for (int i = 0; i < 5; i++) {
            overlay.launchTo(w * (0.15f + r.nextFloat() * 0.7f), h * (0.2f + r.nextFloat() * 0.5f), big);
        }
    }

    static void clearAll(Activity activity) {
        if (activity == null) return;
        try {
            ViewGroup decor = (ViewGroup) activity.getWindow().getDecorView();
            if (decor == null) return;
            View ov = decor.findViewWithTag(OVERLAY_TAG);
            if (ov instanceof Overlay) ((Overlay) ov).clear();
        } catch (Throwable ignored) {}
    }

    private static void syncSensors(Activity activity) {
        boolean need = isOn(activity) && (isShakeOn(activity) || isFloorOn(activity));
        if (!need) {
            stopSensors();
            return;
        }
        if (sensorListener != null) return;
        try {
            sensorManager = (SensorManager) activity.getSystemService(Context.SENSOR_SERVICE);
            if (sensorManager == null) return;
            Sensor accel = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
            if (accel == null) return;
            sensorListener = new SensorEventListener() {
                @Override
                public void onSensorChanged(SensorEvent event) {
                    float x = event.values[0], y = event.values[1], z = event.values[2];
                    tiltX = -x;
                    Activity cur = activeActivity.get();
                    if (cur != null && !cur.isFinishing() && isShakeOn(cur)) {
                        double mag = Math.sqrt(x * x + y * y + z * z);
                        long now = SystemClock.uptimeMillis();
                        if (mag > 22.0 && now - lastShakeMs > 1500L) {
                            lastShakeMs = now;
                            volley(cur);
                        }
                    }
                }
                @Override public void onAccuracyChanged(Sensor sensor, int accuracy) {}
            };
            sensorManager.registerListener(sensorListener, accel, SensorManager.SENSOR_DELAY_GAME);
        } catch (Throwable ignored) {}
    }

    private static void stopSensors() {
        try {
            if (sensorManager != null && sensorListener != null) {
                sensorManager.unregisterListener(sensorListener);
            }
        } catch (Throwable ignored) {}
        sensorListener = null;
        tiltX = 0f;
    }

    private static Bitmap loadBig(Context context) {
        if (bigBitmap != null) return bigBitmap;
        try {
            InputStream in = context.getAssets().open("margyt/kilogramm.png");
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            in.close();
            byte[] raw = out.toByteArray();
            Bitmap src = BitmapFactory.decodeByteArray(raw, 0, raw.length);
            if (src != null) bigBitmap = src;
        } catch (Throwable ignored) {}
        return bigBitmap;
    }

    private static void attach(Activity activity) {
        try {
            ViewGroup decor = (ViewGroup) activity.getWindow().getDecorView();
            if (decor == null) return;
            ensureOverlay(activity);
            if (decor.findViewWithTag(BUTTON_TAG) == null && !activity.getClass().getName().startsWith("cat.narezany.margyt.")) {
                ThrowButton btn = new ThrowButton(activity);
                btn.setTag(BUTTON_TAG);
                float d = activity.getResources().getDisplayMetrics().density;
                int size = Math.round(52 * d);
                FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(size, size, Gravity.END | Gravity.CENTER_VERTICAL);
                lp.rightMargin = Math.round(12 * d);
                decor.addView(btn, lp);
            }
        } catch (Throwable error) {
            Diary.note("weight attach: " + error);
        }
    }

    private static void detach(Activity activity) {
        try {
            ViewGroup decor = (ViewGroup) activity.getWindow().getDecorView();
            if (decor == null) return;
            View ov = decor.findViewWithTag(OVERLAY_TAG);
            if (ov != null) decor.removeView(ov);
            View btn = decor.findViewWithTag(BUTTON_TAG);
            if (btn != null) decor.removeView(btn);
        } catch (Throwable ignored) {}
    }

    private static Overlay ensureOverlay(Activity activity) {
        try {
            ViewGroup decor = (ViewGroup) activity.getWindow().getDecorView();
            if (decor == null) return null;
            View existing = decor.findViewWithTag(OVERLAY_TAG);
            if (existing instanceof Overlay) return (Overlay) existing;
            Overlay overlay = new Overlay(activity);
            overlay.setTag(OVERLAY_TAG);
            decor.addView(overlay, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            return overlay;
        } catch (Throwable error) {
            Diary.note("weight overlay: " + error);
            return null;
        }
    }

    private static void drawWeightGlyph(Canvas canvas, Paint paint, float size, RectF box) {
        float half = size * 0.5f;
        box.set(-half * 0.72f, -half * 0.22f, half * 0.72f, half * 0.92f);
        canvas.drawRoundRect(box, size * 0.09f, size * 0.09f, paint);
        box.set(-half * 0.34f, -half * 0.52f, half * 0.34f, -half * 0.14f);
        canvas.drawRect(box, paint);
        box.set(-half * 0.54f, -half * 0.88f, half * 0.54f, -half * 0.44f);
        canvas.drawRoundRect(box, size * 0.18f, size * 0.18f, paint);
    }

    private static final class ThrowButton extends View {
        private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fg = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF box = new RectF();
        private float downX, downY, startTx, startTy;
        private boolean moved, longPressed;
        private final Runnable onLong = () -> {
            longPressed = true;
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            if (getContext() instanceof Activity) {
                clearAll((Activity) getContext());
                Toast.makeText(getContext(), Local.of("Экран очищен"), Toast.LENGTH_SHORT).show();
            }
        };

        ThrowButton(Context context) {
            super(context);
            bg.setColor(0xE6E5E5EA);
            border.setStyle(Paint.Style.STROKE);
            border.setStrokeWidth(1.5f * context.getResources().getDisplayMetrics().density);
            border.setColor(0x668E8E93);
            fg.setColor(0xFF2C2C2E);
            setElevation(12 * context.getResources().getDisplayMetrics().density);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float cx = getWidth() * 0.5f, cy = getHeight() * 0.5f;
            float r = Math.min(cx, cy) - border.getStrokeWidth();
            canvas.drawCircle(cx, cy, r, bg);
            canvas.drawCircle(cx, cy, r, border);
            canvas.save();
            canvas.translate(cx, cy);
            drawWeightGlyph(canvas, fg, r * 1.15f, box);
            canvas.restore();
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            float d = getResources().getDisplayMetrics().density;
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = e.getRawX();
                    downY = e.getRawY();
                    startTx = getTranslationX();
                    startTy = getTranslationY();
                    moved = false;
                    longPressed = false;
                    postDelayed(onLong, 550L);
                    return true;
                case MotionEvent.ACTION_MOVE:
                    float dx = e.getRawX() - downX;
                    float dy = e.getRawY() - downY;
                    if (Math.hypot(dx, dy) > 8 * d) {
                        moved = true;
                        removeCallbacks(onLong);
                    }
                    if (moved) {
                        setTranslationX(startTx + dx);
                        setTranslationY(startTy + dy);
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                    removeCallbacks(onLong);
                    if (!moved && !longPressed && getContext() instanceof Activity) {
                        Activity act = (Activity) getContext();
                        Overlay ov = ensureOverlay(act);
                        if (ov != null) {
                            int w = ov.getWidth() > 0 ? ov.getWidth() : 1080;
                            int h = ov.getHeight() > 0 ? ov.getHeight() : 1920;
                            Random r = new Random();
                            float tx = w * (0.2f + r.nextFloat() * 0.6f);
                            float ty = h * (0.2f + r.nextFloat() * 0.55f);
                            ov.launchTo(tx, ty, isBig(act));
                        }
                    }
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    removeCallbacks(onLong);
                    return true;
                default:
                    return true;
            }
        }
    }

    private static final class Weight {
        float x, y, vx, vy, angle, spin, size, targetY;
        boolean hit, big;
    }

    private static final class Crack {
        final float x, y;
        final long born;
        final List<float[]> lines = new ArrayList<>();

        Crack(float x, float y, float d, boolean big, Random r) {
            this.x = x;
            this.y = y;
            this.born = SystemClock.uptimeMillis();
            int rays = (big ? 12 : 9) + r.nextInt(5);
            float scale = big ? 1.3f : 1.0f;
            for (int i = 0; i < rays; i++) {
                double a = (Math.PI * 2 * i / rays) + (r.nextFloat() - 0.5f) * 0.35f;
                float cx = x, cy = y;
                int segs = 3 + r.nextInt(3);
                float maxLen = (48 + r.nextFloat() * 95) * d * scale;
                float step = maxLen / segs;
                for (int s = 0; s < segs; s++) {
                    double jitter = a + (r.nextFloat() - 0.5f) * 0.45f;
                    float nx = cx + (float) Math.cos(jitter) * step;
                    float ny = cy + (float) Math.sin(jitter) * step;
                    lines.add(new float[]{cx, cy, nx, ny, (2.2f - s * 0.35f) * d});
                    if (s == 1 && r.nextFloat() < 0.6f) {
                        double ba = jitter + (r.nextBoolean() ? 0.6f : -0.6f);
                        float bx = nx + (float) Math.cos(ba) * step * 0.75f;
                        float by = ny + (float) Math.sin(ba) * step * 0.75f;
                        lines.add(new float[]{nx, ny, bx, by, 1.1f * d});
                    }
                    cx = nx;
                    cy = ny;
                }
            }
            for (int ring = 1; ring <= (big ? 3 : 2); ring++) {
                float rad = (18 + ring * 22) * d * scale;
                int arcs = 7 + ring * 2;
                for (int i = 0; i < arcs; i++) {
                    if (r.nextFloat() < 0.3f) continue;
                    double a0 = Math.PI * 2 * i / arcs;
                    double a1 = Math.PI * 2 * (i + 1) / arcs;
                    lines.add(new float[]{
                            x + (float) Math.cos(a0) * rad,
                            y + (float) Math.sin(a0) * rad,
                            x + (float) Math.cos(a1) * rad,
                            y + (float) Math.sin(a1) * rad,
                            1.2f * d
                    });
                }
            }
        }
    }

    private static final class Shard {
        float x, y, vx, vy, life, size;
    }

    private static final class Overlay extends View {
        private final float d;
        private final Random random = new Random();
        private final List<Weight> weights = new ArrayList<>();
        private final List<Crack> cracks = new ArrayList<>();
        private final List<Shard> shards = new ArrayList<>();
        private final Paint weightPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint bmpPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Paint crackShadow = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint crackLight = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint shardPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF box = new RectF();
        private final Rect src = new Rect();
        private long lastTick;

        Overlay(Context context) {
            super(context);
            d = context.getResources().getDisplayMetrics().density;
            weightPaint.setColor(0xFF2C2C2E);
            crackShadow.setStrokeCap(Paint.Cap.ROUND);
            crackLight.setStrokeCap(Paint.Cap.ROUND);
            setClickable(false);
            setFocusable(false);
        }

        void clear() {
            cracks.clear();
            shards.clear();
            weights.clear();
            invalidate();
        }

        void launchTo(float tx, float ty, boolean big) {
            int w = getWidth() > 0 ? getWidth() : getResources().getDisplayMetrics().widthPixels;
            Weight item = new Weight();
            item.big = big;
            item.x = random.nextBoolean() ? -40 * d : w + 40 * d;
            item.y = Math.max(40 * d, ty - 260 * d);
            item.targetY = ty;
            float frames = 18f;
            item.vx = (tx - item.x) / frames;
            item.vy = (ty - item.y - 0.5f * 1.4f * d * frames * frames) / frames;
            item.spin = (item.x < tx ? 1 : -1) * (10 + random.nextFloat() * 10);
            item.size = (big ? 78 : 56 + random.nextFloat() * 16) * d;
            weights.add(item);
            if (weights.size() > 12) weights.remove(0);
            lastTick = SystemClock.uptimeMillis();
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            long now = SystemClock.uptimeMillis();
            float dt = lastTick == 0 ? 1f : Math.min(2.5f, Math.max(0.5f, (now - lastTick) / 16.6f));
            lastTick = now;

            for (int i = cracks.size() - 1; i >= 0; i--) {
                Crack c = cracks.get(i);
                float age = (now - c.born) / 1000f;
                if (age > 12f) {
                    cracks.remove(i);
                    continue;
                }
                float alpha = age > 9f ? (12f - age) / 3f : 1f;
                crackShadow.setColor(Color.argb(Math.round(130 * alpha), 20, 20, 24));
                crackLight.setColor(Color.argb(Math.round(230 * alpha), 245, 245, 250));
                for (float[] seg : c.lines) {
                    crackShadow.setStrokeWidth(seg[4] + 1.5f * d);
                    canvas.drawLine(seg[0] + d, seg[1] + d, seg[2] + d, seg[3] + d, crackShadow);
                    crackLight.setStrokeWidth(seg[4]);
                    canvas.drawLine(seg[0], seg[1], seg[2], seg[3], crackLight);
                }
            }

            for (int i = shards.size() - 1; i >= 0; i--) {
                Shard s = shards.get(i);
                s.x += s.vx * dt;
                s.y += s.vy * dt;
                s.vy += 0.45f * d * dt;
                s.life -= 0.03f * dt;
                if (s.life <= 0) {
                    shards.remove(i);
                    continue;
                }
                shardPaint.setColor(Color.argb(Math.round(220 * s.life), 235, 235, 242));
                canvas.drawCircle(s.x, s.y, s.size, shardPaint);
            }

            int wView = getWidth() > 0 ? getWidth() : 1080;
            int h = getHeight() > 0 ? getHeight() : 2200;
            boolean floor = isFloorOn(getContext());
            for (int i = weights.size() - 1; i >= 0; i--) {
                Weight w = weights.get(i);
                w.x += w.vx * dt;
                w.y += w.vy * dt;
                w.vy += 1.4f * d * dt;
                if (floor && w.hit) {
                    w.vx = w.vx * 0.96f + tiltX * 0.35f * d * dt;
                    w.spin = w.vx * 1.4f;
                }
                w.angle += w.spin * dt;

                if (!w.hit && w.vy > 0 && w.y >= w.targetY) {
                    w.hit = true;
                    w.vy = -Math.abs(w.vy) * 0.42f;
                    w.vx *= 0.6f;
                    addHit(getContext());
                    cracks.add(new Crack(w.x, w.y, d, w.big, random));
                    if (cracks.size() > 8) cracks.remove(0);
                    for (int k = 0; k < 14; k++) {
                        Shard sh = new Shard();
                        double a = random.nextFloat() * Math.PI * 2;
                        float sp = (2 + random.nextFloat() * 7) * d;
                        sh.x = w.x;
                        sh.y = w.y;
                        sh.vx = (float) Math.cos(a) * sp;
                        sh.vy = (float) Math.sin(a) * sp - 2 * d;
                        sh.life = 1f;
                        sh.size = (1.5f + random.nextFloat() * 2.5f) * d;
                        shards.add(sh);
                    }
                    performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                }

                if (floor && w.hit) {
                    float floorY = h - w.size * 0.55f;
                    if (w.y > floorY) {
                        w.y = floorY;
                        w.vy = Math.abs(w.vy) > 3f * d ? -Math.abs(w.vy) * 0.45f : 0f;
                    }
                    float pad = w.size * 0.45f;
                    if (w.x < pad) { w.x = pad; w.vx = Math.abs(w.vx) * 0.5f; }
                    if (w.x > wView - pad) { w.x = wView - pad; w.vx = -Math.abs(w.vx) * 0.5f; }
                } else if (w.y > h + 120 * d) {
                    weights.remove(i);
                    continue;
                }

                canvas.save();
                canvas.translate(w.x, w.y);
                canvas.rotate(w.angle);
                Bitmap bmp = w.big ? loadBig(getContext()) : null;
                if (bmp != null) {
                    src.set(0, 0, bmp.getWidth(), bmp.getHeight());
                    float half = w.size * 0.55f;
                    box.set(-half, -half, half, half);
                    canvas.drawBitmap(bmp, src, box, bmpPaint);
                } else {
                    drawWeightGlyph(canvas, weightPaint, w.size, box);
                }
                canvas.restore();
            }

            if (!weights.isEmpty() || !cracks.isEmpty() || !shards.isEmpty()) {
                postInvalidateOnAnimation();
            }
        }
    }
}
