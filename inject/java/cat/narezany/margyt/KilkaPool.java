package cat.narezany.margyt;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import java.io.InputStream;
import java.util.Random;

/**
 * Аквариум GramM внизу экрана: плавные волны водички, пузырьки и плавающие Кильки.
 */
final class KilkaPool {

    private KilkaPool() {}

    static final String KEY = "fun_kilka_pool";
    private static final int TAG = 0x47524B50; // "GRKP"

    private static volatile Boolean cached;
    private static volatile Bitmap kilkaBmp;

    static boolean isOn(Context c) {
        Boolean k = cached;
        if (k != null) return k;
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
        if (c instanceof Activity) resumed((Activity) c);
    }

    static void resumed(Activity activity) {
        if (activity == null || activity.isFinishing()) return;
        if (activity.getClass().getName().startsWith("cat.narezany.margyt.")) return;
        try {
            ViewGroup decor = (ViewGroup) activity.getWindow().getDecorView();
            if (decor == null) return;
            View existing = decor.findViewWithTag(TAG);
            if (!isOn(activity)) {
                if (existing instanceof PoolView) ((PoolView) existing).stop();
                if (existing != null) decor.removeView(existing);
                return;
            }
            if (existing instanceof PoolView) {
                existing.bringToFront();
                ((PoolView) existing).start();
            } else {
                float d = activity.getResources().getDisplayMetrics().density;
                PoolView view = new PoolView(activity);
                view.setTag(TAG);
                FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, Math.round(92 * d), Gravity.BOTTOM);
                decor.addView(view, lp);
                view.bringToFront();
                view.start();
            }
        } catch (Throwable ignored) {}
    }

    static void paused(Activity activity) {
        if (activity == null) return;
        try {
            ViewGroup decor = (ViewGroup) activity.getWindow().getDecorView();
            if (decor == null) return;
            View existing = decor.findViewWithTag(TAG);
            if (existing instanceof PoolView) ((PoolView) existing).stop();
        } catch (Throwable ignored) {}
    }

    private static Bitmap bitmap(Context c) {
        if (kilkaBmp != null) return kilkaBmp;
        try (InputStream in = c.getAssets().open("margyt/kilka.png")) {
            Bitmap raw = BitmapFactory.decodeStream(in);
            if (raw != null) {
                float d = c.getResources().getDisplayMetrics().density;
                int targetW = Math.round(54 * d);
                int targetH = Math.max(1, Math.round(raw.getHeight() * (targetW / (float) raw.getWidth())));
                kilkaBmp = Bitmap.createScaledBitmap(raw, targetW, targetH, true);
            }
        } catch (Throwable ignored) {}
        return kilkaBmp;
    }

    private static final class PoolView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path wavePath = new Path();
        private final Matrix mat = new Matrix();
        private final Handler handler = new Handler(Looper.getMainLooper());
        private final Random rnd = new Random();
        private boolean running;

        private final float[] fx = new float[4];
        private final float[] fy = new float[4];
        private final float[] fvx = new float[4];
        private final float[] fscale = {1.0f, 0.82f, 0.92f, 0.72f};
        private final float[] bx = new float[10];
        private final float[] by = new float[10];
        private final float[] bv = new float[10];
        private boolean init;

        PoolView(Context context) {
            super(context);
            setClickable(false);
            setFocusable(false);
        }

        private final Runnable tick = new Runnable() {
            @Override
            public void run() {
                if (!running) return;
                invalidate();
                handler.postDelayed(this, 33L);
            }
        };

        void start() {
            if (running) return;
            running = true;
            handler.post(tick);
        }

        void stop() {
            running = false;
            handler.removeCallbacks(tick);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            float d = getResources().getDisplayMetrics().density;
            float t = (SystemClock.uptimeMillis() % 100_000L) / 1000f;

            if (!init) {
                init = true;
                for (int i = 0; i < fx.length; i++) {
                    fx[i] = rnd.nextFloat() * w;
                    fy[i] = h * (0.45f + rnd.nextFloat() * 0.35f);
                    fvx[i] = (rnd.nextBoolean() ? 1 : -1) * (1.2f + rnd.nextFloat() * 1.4f) * d;
                }
                for (int i = 0; i < bx.length; i++) {
                    bx[i] = rnd.nextFloat() * w;
                    by[i] = h * rnd.nextFloat();
                    bv[i] = (0.7f + rnd.nextFloat() * 1.1f) * d;
                }
            }

            // Задняя волна
            drawWave(canvas, w, h, d, t * 1.6f, 0.28f, 0x3A8E8E93, 5f * d);
            // Передняя волна
            drawWave(canvas, w, h, d, -t * 2.1f + 1.5f, 0.34f, 0x4D7C9EB2, 4f * d);

            // Кильки в воде
            Bitmap bmp = bitmap(getContext());
            if (bmp != null) {
                for (int i = 0; i < fx.length; i++) {
                    fx[i] += fvx[i];
                    if (fx[i] < 16 * d) {
                        fx[i] = 16 * d;
                        fvx[i] = Math.abs(fvx[i]);
                    } else if (fx[i] > w - 16 * d) {
                        fx[i] = w - 16 * d;
                        fvx[i] = -Math.abs(fvx[i]);
                    }
                    float bob = (float) Math.sin(t * 2.6f + i * 1.3f) * 3.2f * d;
                    mat.reset();
                    float sc = fscale[i];
                    // В оригинале килька смотрит головой влево; если плывёт вправо, зеркалим по X
                    float sx = fvx[i] > 0 ? -sc : sc;
                    mat.postTranslate(-bmp.getWidth() / 2f, -bmp.getHeight() / 2f);
                    mat.postScale(sx, sc);
                    mat.postRotate((float) Math.sin(t * 3.0f + i) * 4f);
                    mat.postTranslate(fx[i], fy[i] + bob);
                    paint.setAlpha(235);
                    canvas.drawBitmap(bmp, mat, paint);
                }
                paint.setAlpha(255);
            }

            // Пузырьки воздуха
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.2f * d);
            paint.setColor(0x88FFFFFF);
            for (int i = 0; i < bx.length; i++) {
                by[i] -= bv[i];
                bx[i] += (float) Math.sin(by[i] / (14f * d) + i) * 0.4f * d;
                if (by[i] < h * 0.28f) {
                    by[i] = h - 4 * d;
                    bx[i] = rnd.nextFloat() * w;
                }
                canvas.drawCircle(bx[i], by[i], (1.8f + (i % 3) * 0.9f) * d, paint);
            }
        }

        private void drawWave(Canvas canvas, int w, int h, float d, float phase, float baseRatio, int color, float amp) {
            wavePath.rewind();
            float baseY = h * baseRatio;
            wavePath.moveTo(0, h);
            wavePath.lineTo(0, baseY);
            float step = Math.max(8f, w / 24f);
            for (float x = 0; x <= w + step; x += step) {
                float y = baseY + (float) Math.sin(x / (48f * d) + phase) * amp;
                wavePath.lineTo(x, y);
            }
            wavePath.lineTo(w, h);
            wavePath.close();
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(color);
            canvas.drawPath(wavePath, paint);
        }
    }
}
