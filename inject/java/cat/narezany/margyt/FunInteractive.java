package cat.narezany.margyt;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.lang.ref.WeakReference;
import java.util.Random;

/**
 * Интерактивные приколюшки GramM:
 * - Кнопка паники (босс-кнопка)
 * - Фейк-капча «Ты не бот?»
 * - Охота на гирьку
 * - Живая муха на экране
 * - Убегающие кнопки
 * - Замок экрана от случайных нажатий
 * - Шторка «От чужих глаз»
 * - Детектор кринжа
 */
final class FunInteractive {

    private FunInteractive() {}

    static final String KEY_PANIC = "fun_panic";
    static final String KEY_CAPTCHA = "fun_captcha";
    static final String KEY_HUNT = "fun_hunt";
    static final String KEY_HUNT_SCORE = "fun_hunt_score";
    static final String KEY_FLY = "fun_fly";
    static final String KEY_RUNAWAY = "fun_runaway";
    static final String KEY_TOUCH_LOCK = "fun_touch_lock";
    static final String KEY_PRIVACY_CURTAIN = "fun_privacy_curtain";
    static final String KEY_CRINGE = "fun_cringe";

    private static final int TAG_PANIC_BTN = 0x47524950; // "GRIP"
    private static final int TAG_PANIC_COVER = 0x47524943; // "GRIC"
    private static final int TAG_FLY = 0x47524946; // "GRIF"
    private static final int TAG_HUNT = 0x47524948; // "GRIH"
    private static final int TAG_LOCK_BTN = 0x47524C42; // "GRLB"
    private static final int TAG_LOCK_COVER = 0x47524C43; // "GRLC"
    private static final int TAG_CURTAIN_BTN = 0x47524342; // "GRCB"
    private static final int TAG_CURTAIN_COVER = 0x47524343; // "GRCC"
    private static final int TAG_CRINGE_BTN = 0x47524352; // "GRCR"

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Random RND = new Random();
    private static WeakReference<Activity> current = new WeakReference<>(null);
    private static WeakReference<Dialog> openCaptcha = new WeakReference<>(null);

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
        if (!on && KEY_CAPTCHA.equals(key)) MAIN.removeCallbacks(CAPTCHA_TASK);
        if (!on && KEY_HUNT.equals(key)) MAIN.removeCallbacks(HUNT_TASK);
        if (!on && KEY_RUNAWAY.equals(key)) MAIN.removeCallbacks(RUNAWAY_TASK);
        if (c instanceof Activity) resumed((Activity) c);
    }

    static int huntScore(Context c) {
        if (c == null) return 0;
        try { return c.getSharedPreferences(Margy.PREFS, Context.MODE_PRIVATE).getInt(KEY_HUNT_SCORE, 0); }
        catch (Throwable ignored) { return 0; }
    }

    private static void addHuntScore(Context c) {
        if (c == null) return;
        try {
            c.getSharedPreferences(Margy.PREFS, Context.MODE_PRIVATE)
                    .edit().putInt(KEY_HUNT_SCORE, huntScore(c) + 1).apply();
        } catch (Throwable ignored) {}
    }

    static void resumed(Activity activity) {
        if (activity == null || activity.isFinishing()) return;
        if (activity.getClass().getName().startsWith("cat.narezany.margyt.")) return;
        current = new WeakReference<>(activity);

        syncPanic(activity);
        syncLock(activity);
        syncCurtain(activity);
        syncCringe(activity);
        syncFly(activity);

        MAIN.removeCallbacks(CAPTCHA_TASK);
        if (isOn(activity, KEY_CAPTCHA)) {
            MAIN.postDelayed(CAPTCHA_TASK, 85_000L + RND.nextInt(60_000));
        }

        MAIN.removeCallbacks(HUNT_TASK);
        if (isOn(activity, KEY_HUNT)) {
            MAIN.postDelayed(HUNT_TASK, 18_000L + RND.nextInt(25_000));
        }

        MAIN.removeCallbacks(RUNAWAY_TASK);
        if (isOn(activity, KEY_RUNAWAY)) {
            MAIN.postDelayed(RUNAWAY_TASK, 2500L);
        }
    }

    static void paused(Activity activity) {
        MAIN.removeCallbacks(CAPTCHA_TASK);
        MAIN.removeCallbacks(HUNT_TASK);
        MAIN.removeCallbacks(RUNAWAY_TASK);
        if (activity == null) return;
        try {
            ViewGroup decor = (ViewGroup) activity.getWindow().getDecorView();
            if (decor != null) {
                View fly = decor.findViewWithTag(TAG_FLY);
                if (fly instanceof FlyView) ((FlyView) fly).stop();
            }
        } catch (Throwable ignored) {}
    }

    private static TextView makeCornerBtn(Activity a, int tag, String label, int topDp) {
        float d = a.getResources().getDisplayMetrics().density;
        TextView pill = new TextView(a);
        pill.setTag(tag);
        pill.setText(label);
        pill.setTextColor(0xFFFFFFFF);
        pill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        pill.setTypeface(Typeface.DEFAULT_BOLD);
        pill.setGravity(Gravity.CENTER);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(0x881C1C1E);
        bg.setStroke(Math.round(1.5f * d), 0x888E8E93);
        pill.setBackground(bg);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                Math.round(32 * d), Math.round(32 * d), Gravity.TOP | Gravity.END);
        lp.topMargin = Math.round(topDp * d);
        lp.rightMargin = Math.round(12 * d);
        pill.setLayoutParams(lp);
        return pill;
    }

    // --------------------------------------------------------- 1. Кнопка паники

    private static void syncPanic(Activity activity) {
        try {
            ViewGroup decor = (ViewGroup) activity.getWindow().getDecorView();
            if (decor == null) return;
            View btn = decor.findViewWithTag(TAG_PANIC_BTN);
            if (!isOn(activity, KEY_PANIC)) {
                if (btn != null) decor.removeView(btn);
                View cover = decor.findViewWithTag(TAG_PANIC_COVER);
                if (cover != null) decor.removeView(cover);
                return;
            }
            if (btn == null) {
                TextView pill = makeCornerBtn(activity, TAG_PANIC_BTN, "!", 92);
                pill.setOnClickListener(v -> togglePanicCover(activity));
                decor.addView(pill);
            }
        } catch (Throwable ignored) {}
    }

    private static void togglePanicCover(Activity activity) {
        try {
            ViewGroup decor = (ViewGroup) activity.getWindow().getDecorView();
            if (decor == null) return;
            View existing = decor.findViewWithTag(TAG_PANIC_COVER);
            if (existing != null) {
                decor.removeView(existing);
                return;
            }
            float d = activity.getResources().getDisplayMetrics().density;
            LinearLayout cover = new LinearLayout(activity);
            cover.setTag(TAG_PANIC_COVER);
            cover.setOrientation(LinearLayout.VERTICAL);
            cover.setGravity(Gravity.CENTER);
            cover.setBackgroundColor(0xFF121212);
            cover.setPadding(Math.round(32 * d), 0, Math.round(32 * d), 0);
            cover.setClickable(true);

            TextView title = new TextView(activity);
            title.setText("Обновление системы Android");
            title.setTextColor(0xFFF2F2F7);
            title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19);
            title.setTypeface(Typeface.DEFAULT_BOLD);
            title.setGravity(Gravity.CENTER);
            cover.addView(title);

            TextView sub = new TextView(activity);
            sub.setText("Оптимизация приложений: 47%\nНе выключайте устройство.\n\n(Нажми на экран, чтобы вернуться)");
            sub.setTextColor(0xFF8E8E93);
            sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            sub.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.topMargin = Math.round(14 * d);
            cover.addView(sub, lp);

            cover.setOnClickListener(v -> decor.removeView(cover));
            decor.addView(cover, new FrameLayout.LayoutParams(-1, -1));
            cover.bringToFront();
        } catch (Throwable ignored) {}
    }

    // --------------------------------------------------------- 2. Замок экрана (анти-тап)

    private static void syncLock(Activity activity) {
        try {
            ViewGroup decor = (ViewGroup) activity.getWindow().getDecorView();
            if (decor == null) return;
            View btn = decor.findViewWithTag(TAG_LOCK_BTN);
            if (!isOn(activity, KEY_TOUCH_LOCK)) {
                if (btn != null) decor.removeView(btn);
                View cover = decor.findViewWithTag(TAG_LOCK_COVER);
                if (cover != null) decor.removeView(cover);
                return;
            }
            if (btn == null) {
                TextView pill = makeCornerBtn(activity, TAG_LOCK_BTN, "🔒", 132);
                pill.setOnClickListener(v -> enableTouchLock(activity));
                decor.addView(pill);
            }
        } catch (Throwable ignored) {}
    }

    private static void enableTouchLock(Activity activity) {
        try {
            ViewGroup decor = (ViewGroup) activity.getWindow().getDecorView();
            if (decor == null || decor.findViewWithTag(TAG_LOCK_COVER) != null) return;
            float d = activity.getResources().getDisplayMetrics().density;
            FrameLayout cover = new FrameLayout(activity);
            cover.setTag(TAG_LOCK_COVER);
            cover.setClickable(true);
            cover.setBackgroundColor(0x18000000);

            TextView badge = new TextView(activity);
            badge.setText("🔒 Экран заблокирован · удерживай кнопку");
            badge.setTextColor(0xFFF2F2F7);
            badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            badge.setPadding(Math.round(14 * d), Math.round(8 * d), Math.round(14 * d), Math.round(8 * d));
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(0xCC1C1C1E);
            bg.setCornerRadius(Math.round(16 * d));
            badge.setBackground(bg);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            lp.bottomMargin = Math.round(84 * d);
            cover.addView(badge, lp);

            badge.setOnLongClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                decor.removeView(cover);
                return true;
            });
            cover.setOnLongClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                decor.removeView(cover);
                return true;
            });

            decor.addView(cover, new FrameLayout.LayoutParams(-1, -1));
            cover.bringToFront();
        } catch (Throwable ignored) {}
    }

    // --------------------------------------------------------- 3. Шторка от чужих глаз

    private static void syncCurtain(Activity activity) {
        try {
            ViewGroup decor = (ViewGroup) activity.getWindow().getDecorView();
            if (decor == null) return;
            View btn = decor.findViewWithTag(TAG_CURTAIN_BTN);
            if (!isOn(activity, KEY_PRIVACY_CURTAIN)) {
                if (btn != null) decor.removeView(btn);
                View cover = decor.findViewWithTag(TAG_CURTAIN_COVER);
                if (cover != null) decor.removeView(cover);
                return;
            }
            if (btn == null) {
                TextView pill = makeCornerBtn(activity, TAG_CURTAIN_BTN, "👁", 172);
                pill.setOnClickListener(v -> toggleCurtainCover(activity));
                decor.addView(pill);
            }
        } catch (Throwable ignored) {}
    }

    private static void toggleCurtainCover(Activity activity) {
        try {
            ViewGroup decor = (ViewGroup) activity.getWindow().getDecorView();
            if (decor == null) return;
            View existing = decor.findViewWithTag(TAG_CURTAIN_COVER);
            if (existing != null) {
                decor.removeView(existing);
                return;
            }
            LinearLayout cover = new LinearLayout(activity);
            cover.setTag(TAG_CURTAIN_COVER);
            cover.setOrientation(LinearLayout.VERTICAL);
            cover.setGravity(Gravity.CENTER);
            cover.setBackgroundColor(0xFA0B0B0D);
            cover.setClickable(true);

            TextView txt = new TextView(activity);
            txt.setText("GramM · Скрыто от чужих глаз\n(нажми, чтобы вернуться)");
            txt.setTextColor(0xFF8E8E93);
            txt.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            txt.setGravity(Gravity.CENTER);
            cover.addView(txt);
            cover.setOnClickListener(v -> decor.removeView(cover));

            decor.addView(cover, new FrameLayout.LayoutParams(-1, -1));
            cover.bringToFront();
        } catch (Throwable ignored) {}
    }

    // --------------------------------------------------------- 4. Детектор кринжа

    private static void syncCringe(Activity activity) {
        try {
            ViewGroup decor = (ViewGroup) activity.getWindow().getDecorView();
            if (decor == null) return;
            View btn = decor.findViewWithTag(TAG_CRINGE_BTN);
            if (!isOn(activity, KEY_CRINGE)) {
                if (btn != null) decor.removeView(btn);
                return;
            }
            if (btn == null) {
                TextView pill = makeCornerBtn(activity, TAG_CRINGE_BTN, "%", 212);
                pill.setOnClickListener(v -> {
                    v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                    int pct = RND.nextInt(101);
                    String verdict = pct >= 80 ? "Критическая доза кринжа"
                            : pct >= 45 ? "Терпимо, но на грани"
                            : "Одобрено Килькой";
                    Toast.makeText(activity, "Детектор кринжа: " + pct + "% · " + verdict, Toast.LENGTH_SHORT).show();
                });
                decor.addView(pill);
            }
        } catch (Throwable ignored) {}
    }

    // --------------------------------------------------------- 5. Фейк-капча

    private static final Runnable CAPTCHA_TASK = () -> {
        Activity a = current.get();
        if (a == null || a.isFinishing() || !isOn(a, KEY_CAPTCHA)) return;
        if (a.hasWindowFocus()) showCaptchaNow(a);
        MAIN.postDelayed(FunInteractive.CAPTCHA_TASK, 90_000L + RND.nextInt(90_000));
    };

    static void showCaptchaNow(Activity a) {
        if (a == null || a.isFinishing()) return;
        Dialog prev = openCaptcha.get();
        if (prev != null && prev.isShowing()) return;
        try {
            Dialog d = new Dialog(a);
            d.requestWindowFeature(Window.FEATURE_NO_TITLE);
            d.setCancelable(false);
            Window w = d.getWindow();
            if (w != null) w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            float u = a.getResources().getDisplayMetrics().density;

            LinearLayout box = new LinearLayout(a);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setPadding(Math.round(20 * u), Math.round(18 * u), Math.round(20 * u), Math.round(18 * u));
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(0xFF1C1C1E);
            bg.setCornerRadius(Math.round(16 * u));
            bg.setStroke(Math.round(1 * u), 0xFF3A3A3C);
            box.setBackground(bg);

            TextView head = new TextView(a);
            head.setText("Проверка на бота");
            head.setTextColor(0xFFF2F2F7);
            head.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
            head.setTypeface(Typeface.DEFAULT_BOLD);
            box.addView(head);

            TextView desc = new TextView(a);
            desc.setText("Ты листаешь слишком быстро. Нажми на гирьку 3 раза, чтобы доказать, что ты человек.");
            desc.setTextColor(0xFFAEAEB2);
            desc.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(-1, -2);
            dlp.topMargin = Math.round(8 * u);
            box.addView(desc, dlp);

            final int[] left = {3};
            TextView btn = new TextView(a);
            btn.setText("🏋️ Нажать (осталось 3)");
            btn.setTextColor(0xFF1C1C1E);
            btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            btn.setTypeface(Typeface.DEFAULT_BOLD);
            btn.setGravity(Gravity.CENTER);
            btn.setPadding(0, Math.round(12 * u), 0, Math.round(12 * u));
            GradientDrawable pill = new GradientDrawable();
            pill.setColor(0xFFE5E5EA);
            pill.setCornerRadius(Math.round(10 * u));
            btn.setBackground(pill);
            btn.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                left[0]--;
                if (left[0] <= 0) {
                    d.dismiss();
                } else {
                    btn.setText("🏋️ Нажать (осталось " + left[0] + ")");
                }
            });
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-1, -2);
            blp.topMargin = Math.round(14 * u);
            box.addView(btn, blp);

            d.setContentView(box);
            openCaptcha = new WeakReference<>(d);
            d.show();
        } catch (Throwable ignored) {}
    }

    // --------------------------------------------------------- 6. Охота на гирьку

    private static final Runnable HUNT_TASK = () -> {
        Activity a = current.get();
        if (a == null || a.isFinishing() || !isOn(a, KEY_HUNT)) return;
        if (a.hasWindowFocus()) spawnHuntTarget(a);
        MAIN.postDelayed(FunInteractive.HUNT_TASK, 25_000L + RND.nextInt(35_000));
    };

    private static void spawnHuntTarget(Activity a) {
        try {
            ViewGroup decor = (ViewGroup) a.getWindow().getDecorView();
            if (decor == null || decor.findViewWithTag(TAG_HUNT) != null) return;
            float d = a.getResources().getDisplayMetrics().density;
            int w = decor.getWidth() > 0 ? decor.getWidth() : a.getResources().getDisplayMetrics().widthPixels;
            int h = decor.getHeight() > 0 ? decor.getHeight() : a.getResources().getDisplayMetrics().heightPixels;

            TextView target = new TextView(a);
            target.setTag(TAG_HUNT);
            target.setText("🏋️");
            target.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26);
            target.setGravity(Gravity.CENTER);
            int size = Math.round(48 * d);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(size, size);
            boolean fromLeft = RND.nextBoolean();
            target.setX(fromLeft ? -size : w + size);
            target.setY(h * (0.22f + RND.nextFloat() * 0.5f));
            decor.addView(target, lp);

            target.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                addHuntScore(a);
                Toast.makeText(a, "+1 гирька! Всего поймано: " + huntScore(a), Toast.LENGTH_SHORT).show();
                decor.removeView(target);
            });

            target.animate()
                    .x(fromLeft ? w + size : -size)
                    .setDuration(2600L)
                    .withEndAction(() -> {
                        try { decor.removeView(target); } catch (Throwable ignored) {}
                    })
                    .start();
        } catch (Throwable ignored) {}
    }

    // --------------------------------------------------------- 7. Живая муха

    private static void syncFly(Activity a) {
        try {
            ViewGroup decor = (ViewGroup) a.getWindow().getDecorView();
            if (decor == null) return;
            View existing = decor.findViewWithTag(TAG_FLY);
            if (!isOn(a, KEY_FLY)) {
                if (existing instanceof FlyView) ((FlyView) existing).stop();
                if (existing != null) decor.removeView(existing);
                return;
            }
            if (existing instanceof FlyView) {
                ((FlyView) existing).start();
            } else {
                FlyView fly = new FlyView(a);
                fly.setTag(TAG_FLY);
                decor.addView(fly, new FrameLayout.LayoutParams(-1, -1));
                fly.bringToFront();
                fly.start();
            }
        } catch (Throwable ignored) {}
    }

    private static final class FlyView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Handler h = new Handler(Looper.getMainLooper());
        private float fx = 200f, fy = 400f, angle = 0f;
        private long squashedUntil;
        private boolean active;

        FlyView(Context c) {
            super(c);
        }

        private final Runnable step = new Runnable() {
            @Override
            public void run() {
                if (!active) return;
                int w = getWidth(), height = getHeight();
                if (w > 0 && height > 0 && SystemClock.uptimeMillis() > squashedUntil) {
                    float d = getResources().getDisplayMetrics().density;
                    angle += (RND.nextFloat() - 0.5f) * 0.65f;
                    fx += (float) Math.cos(angle) * 4.2f * d;
                    fy += (float) Math.sin(angle) * 4.2f * d;
                    if (fx < 20 * d || fx > w - 20 * d) angle = (float) Math.PI - angle;
                    if (fy < 40 * d || fy > height - 40 * d) angle = -angle;
                    fx = Math.max(20 * d, Math.min(w - 20 * d, fx));
                    fy = Math.max(40 * d, Math.min(height - 40 * d, fy));
                }
                invalidate();
                h.postDelayed(this, 33L);
            }
        };

        void start() {
            if (active) return;
            active = true;
            h.post(step);
        }

        void stop() {
            active = false;
            h.removeCallbacks(step);
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            if (event != null && event.getAction() == MotionEvent.ACTION_DOWN) {
                float d = getResources().getDisplayMetrics().density;
                float dx = event.getX() - fx, dy = event.getY() - fy;
                if (dx * dx + dy * dy < (34f * d) * (34f * d)) {
                    squashedUntil = SystemClock.uptimeMillis() + 2000L;
                    performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                    invalidate();
                    return true;
                }
            }
            return false;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float d = getResources().getDisplayMetrics().density;
            canvas.save();
            canvas.translate(fx, fy);
            canvas.rotate((float) Math.toDegrees(angle) + 90f);
            boolean squashed = SystemClock.uptimeMillis() <= squashedUntil;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(squashed ? 0xAA8E8E93 : 0xCCFFFFFF);
            canvas.drawOval(-6 * d, -2 * d, -1 * d, 4 * d, paint);
            canvas.drawOval(1 * d, -2 * d, 6 * d, 4 * d, paint);
            paint.setColor(0xFF1C1C1E);
            canvas.drawOval(-2.6f * d, -5 * d, 2.6f * d, 5 * d, paint);
            canvas.restore();
        }
    }

    // --------------------------------------------------------- 8. Убегающие кнопки

    private static final Runnable RUNAWAY_TASK = new Runnable() {
        @Override
        public void run() {
            Activity a = current.get();
            if (a == null || a.isFinishing() || !isOn(a, KEY_RUNAWAY)) return;
            try {
                View content = a.findViewById(android.R.id.content);
                if (content != null) nudgeButtons(content, a.getResources().getDisplayMetrics().density, 0);
            } catch (Throwable ignored) {}
            MAIN.postDelayed(this, 2200L);
        }
    };

    private static void nudgeButtons(View v, float d, int depth) {
        if (v == null || depth > 7) return;
        if (depth >= 3 && v.isClickable() && v.getVisibility() == View.VISIBLE
                && v.getWidth() > 0 && v.getWidth() < 120 * d) {
            float tx = (RND.nextFloat() - 0.5f) * 26f * d;
            float ty = (RND.nextFloat() - 0.5f) * 20f * d;
            v.animate().translationX(tx).translationY(ty).setDuration(260L).start();
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) nudgeButtons(g.getChildAt(i), d, depth + 1);
        }
    }
}
