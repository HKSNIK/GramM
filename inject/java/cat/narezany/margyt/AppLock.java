package cat.narezany.margyt;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.lang.reflect.Method;

/**
 * 4-значный PIN-код при входе в приложение TikTok / GramM.
 * Срабатывает при запуске приложения (а не при открытии настроек),
 * ставит видео на паузу и анимирует точки при неверном/верном вводе.
 */
final class AppLock {

    private AppLock() {}

    static final String KEY_ON = "app_lock_on";
    static final String KEY_PIN = "app_lock_pin";

    private static volatile boolean unlocked;
    private static volatile long lastPauseMs;
    private static volatile boolean showing;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final AudioManager.OnAudioFocusChangeListener FOCUS_LISTENER = focusChange -> {};

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(Margy.PREFS, Context.MODE_PRIVATE);
    }

    static boolean isOn(Context c) {
        if (c == null) return false;
        try { return prefs(c).getBoolean(KEY_ON, false); } catch (Throwable ignored) { return false; }
    }

    static void setOn(Context c, boolean on) {
        if (c == null) return;
        try { prefs(c).edit().putBoolean(KEY_ON, on).apply(); } catch (Throwable ignored) {}
        if (!on) unlocked = true;
    }

    static String pin(Context c) {
        if (c == null) return "";
        try { return prefs(c).getString(KEY_PIN, ""); } catch (Throwable ignored) { return ""; }
    }

    static boolean hasPin(Context c) {
        return pin(c).length() == 4;
    }

    static void setPin(Context c, String code) {
        if (c == null) return;
        try { prefs(c).edit().putString(KEY_PIN, code == null ? "" : code).apply(); } catch (Throwable ignored) {}
    }

    static void paused() {
        lastPauseMs = android.os.SystemClock.uptimeMillis();
    }

    static void check(final Activity activity) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        if (activity instanceof SettingsActivity) return;
        if (!isOn(activity) || !hasPin(activity)) return;
        if (unlocked && lastPauseMs > 0 && android.os.SystemClock.uptimeMillis() - lastPauseMs > 3000L) {
            unlocked = false;
        }
        if (unlocked || showing) return;
        View decor = activity.getWindow() == null ? null : activity.getWindow().getDecorView();
        if (decor != null) {
            decor.post(() -> {
                if (!activity.isFinishing() && !activity.isDestroyed() && !unlocked && !showing) {
                    showPad(activity, false, false, null);
                }
            });
        } else {
            showPad(activity, false, false, null);
        }
    }

    static void testNow(final Activity activity) {
        if (activity == null || activity.isFinishing()) return;
        if (!hasPin(activity)) {
            setupDialog(activity, null);
            return;
        }
        showPad(activity, false, true, null);
    }

    static void setupDialog(final Activity activity, final Runnable onSaved) {
        if (activity == null || activity.isFinishing()) return;
        showPad(activity, true, false, onSaved);
    }

    private static void pauseVideo(Context c) {
        try {
            AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
            if (am != null) {
                am.requestAudioFocus(FOCUS_LISTENER, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT);
            }
        } catch (Throwable ignored) {}
        try {
            Object mgr = PlayerTools.manager();
            if (mgr != null) {
                for (String mName : new String[]{"pause", "LJJJIL", "pauseMedia"}) {
                    try {
                        Method m = mgr.getClass().getMethod(mName);
                        m.invoke(mgr);
                        break;
                    } catch (Throwable ignored) {}
                }
            }
        } catch (Throwable ignored) {}
    }

    private static void resumeVideo(Context c) {
        try {
            AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
            if (am != null) am.abandonAudioFocus(FOCUS_LISTENER);
        } catch (Throwable ignored) {}
        try {
            Object mgr = PlayerTools.manager();
            if (mgr != null) {
                for (String mName : new String[]{"resume", "play", "resumeMedia"}) {
                    try {
                        Method m = mgr.getClass().getMethod(mName);
                        m.invoke(mgr);
                        break;
                    } catch (Throwable ignored) {}
                }
            }
        } catch (Throwable ignored) {}
    }

    private static void showPad(final Activity activity, final boolean setup, final boolean previewOnly, final Runnable onSaved) {
        showing = true;
        if (!setup) pauseVideo(activity);

        final boolean dark = Themes.isDark();
        final int bgCol = dark ? 0xFF1C1C1E : 0xFFF2F2F7;
        final int keyBg = dark ? 0xFF2C2C2E : 0xFFFFFFFF;
        final int keyBorder = dark ? 0xFF3A3A3C : 0xFFD1D1D6;
        final int textCol = dark ? 0xFFFFFFFF : 0xFF1C1C1E;
        final int mutedCol = dark ? 0xFF98989D : 0xFF636366;

        final Dialog dialog = new Dialog(activity, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        Window w = dialog.getWindow();
        if (w != null) {
            dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
            w.setBackgroundDrawable(new ColorDrawable(bgCol));
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            if (!setup && !previewOnly) {
                w.addFlags(WindowManager.LayoutParams.FLAG_SECURE);
            }
        }
        dialog.setCancelable(setup || previewOnly);
        dialog.setCanceledOnTouchOutside(false);

        final Runnable keepPaused = new Runnable() {
            @Override
            public void run() {
                if (!showing) return;
                if (!setup) pauseVideo(activity);
                MAIN.postDelayed(this, 350L);
            }
        };
        if (!setup) MAIN.postDelayed(keepPaused, 200L);

        dialog.setOnDismissListener(d -> {
            showing = false;
            MAIN.removeCallbacks(keepPaused);
            if (!setup) resumeVideo(activity);
        });

        final float d = activity.getResources().getDisplayMetrics().density;
        final LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setBackgroundColor(bgCol);
        root.setPadding(Math.round(28 * d), Math.round(36 * d), Math.round(28 * d), Math.round(32 * d));

        // Маленькая иконка гирьки сверху
        WeightBadge icon = new WeightBadge(activity, dark);
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(Math.round(56 * d), Math.round(56 * d));
        iconLp.bottomMargin = Math.round(14 * d);
        root.addView(icon, iconLp);

        TextView title = new TextView(activity);
        title.setText(setup ? Local.of("Новый PIN-код") : "GramM");
        title.setTextColor(textCol);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        title.setGravity(Gravity.CENTER);
        root.addView(title);

        final TextView status = new TextView(activity);
        status.setText(setup ? Local.of("Придумайте 4 цифры для входа") : Local.of("Введите PIN-код"));
        status.setTextColor(mutedCol);
        status.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        status.setGravity(Gravity.CENTER);
        status.setPadding(0, Math.round(6 * d), 0, Math.round(22 * d));
        root.addView(status);

        final DotsView dots = new DotsView(activity, textCol, mutedCol);
        LinearLayout.LayoutParams dotsLp = new LinearLayout.LayoutParams(Math.round(180 * d), Math.round(40 * d));
        dotsLp.bottomMargin = Math.round(28 * d);
        root.addView(dots, dotsLp);

        final StringBuilder entered = new StringBuilder();
        final boolean[] busy = {false};

        String[][] rows = {
                {"1", "2", "3"},
                {"4", "5", "6"},
                {"7", "8", "9"},
                {"", "0", "⌫"}
        };

        for (String[] rowKeys : rows) {
            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER);
            for (final String key : rowKeys) {
                TextView btn = new TextView(activity);
                btn.setText(key);
                btn.setTextColor(textCol);
                btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, "⌫".equals(key) ? 20 : 24);
                btn.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
                btn.setGravity(Gravity.CENTER);
                int sz = Math.round(68 * d);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(sz, sz);
                lp.setMargins(Math.round(10 * d), Math.round(7 * d), Math.round(10 * d), Math.round(7 * d));
                if (key.length() > 0) {
                    if (!"⌫".equals(key)) {
                        GradientDrawable kb = new GradientDrawable();
                        kb.setShape(GradientDrawable.OVAL);
                        kb.setColor(keyBg);
                        kb.setStroke(Math.max(1, Math.round(1 * d)), keyBorder);
                        btn.setBackground(kb);
                    }
                    btn.setOnClickListener(v -> {
                        if (busy[0]) return;
                        v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                        if ("⌫".equals(key)) {
                            if (entered.length() > 0) {
                                entered.deleteCharAt(entered.length() - 1);
                                dots.setCount(entered.length());
                            }
                            return;
                        }
                        if (entered.length() >= 4) return;
                        entered.append(key);
                        dots.setCount(entered.length());
                        if (entered.length() == 4) {
                            busy[0] = true;
                            String code = entered.toString();
                            if (setup) {
                                setPin(activity, code);
                                setOn(activity, true);
                                unlocked = true;
                                dots.playSuccess(() -> {
                                    Toast.makeText(activity, Local.of("PIN-код установлен"), Toast.LENGTH_SHORT).show();
                                    dialog.dismiss();
                                    if (onSaved != null) onSaved.run();
                                });
                            } else if (code.equals(pin(activity))) {
                                if (!previewOnly) unlocked = true;
                                dots.playSuccess(() -> {
                                    root.animate().alpha(0f).setDuration(180L).withEndAction(() -> {
                                        if (dialog.isShowing()) dialog.dismiss();
                                    }).start();
                                });
                            } else {
                                status.setText(Local.of("Неверный PIN-код"));
                                status.setTextColor(0xFFFF3B30);
                                dots.playError(() -> {
                                    entered.setLength(0);
                                    dots.setCount(0);
                                    status.setText(Local.of("Введите PIN-код"));
                                    status.setTextColor(mutedCol);
                                    busy[0] = false;
                                });
                            }
                        }
                    });
                }
                row.addView(btn, lp);
            }
            root.addView(row);
        }

        dialog.setContentView(root);
        dialog.show();
    }

    private static final class WeightBadge extends View {
        private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fg = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF box = new RectF();

        WeightBadge(Context c, boolean dark) {
            super(c);
            bg.setColor(dark ? 0xFF2C2C2E : 0xFFE5E5EA);
            fg.setColor(dark ? 0xFFE5E5EA : 0xFF2C2C2E);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float cx = getWidth() * 0.5f, cy = getHeight() * 0.5f;
            float r = Math.min(cx, cy);
            canvas.drawRoundRect(new RectF(0, 0, getWidth(), getHeight()), r * 0.45f, r * 0.45f, bg);
            canvas.save();
            canvas.translate(cx, cy);
            float half = r * 0.56f;
            box.set(-half * 0.72f, -half * 0.22f, half * 0.72f, half * 0.92f);
            canvas.drawRoundRect(box, half * 0.16f, half * 0.16f, fg);
            box.set(-half * 0.34f, -half * 0.52f, half * 0.34f, -half * 0.14f);
            canvas.drawRect(box, fg);
            box.set(-half * 0.54f, -half * 0.88f, half * 0.54f, -half * 0.44f);
            canvas.drawRoundRect(box, half * 0.32f, half * 0.32f, fg);
            canvas.restore();
        }
    }

    private static final class DotsView extends View {
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int normalCol;
        private final int emptyCol;
        private int count;
        private int state; // 0=normal, 1=error(red), 2=success(green+merge)
        private float merge; // 0..1
        private final float d;

        DotsView(Context c, int normalCol, int emptyCol) {
            super(c);
            this.normalCol = normalCol;
            this.emptyCol = emptyCol;
            this.d = c.getResources().getDisplayMetrics().density;
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeWidth(1.8f * d);
        }

        void setCount(int n) {
            this.count = n;
            this.state = 0;
            this.merge = 0f;
            invalidate();
        }

        void playError(final Runnable after) {
            state = 1;
            invalidate();
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            ObjectAnimator shake = ObjectAnimator.ofFloat(
                    this, "translationX",
                    0f, -16f * d, 16f * d, -12f * d, 12f * d, -6f * d, 6f * d, 0f);
            shake.setDuration(380L);
            shake.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    if (after != null) after.run();
                }
            });
            shake.start();
        }

        void playSuccess(final Runnable after) {
            state = 2;
            ValueAnimator anim = ValueAnimator.ofFloat(0f, 1f);
            anim.setDuration(280L);
            anim.setInterpolator(new DecelerateInterpolator());
            anim.addUpdateListener(a -> {
                merge = (Float) a.getAnimatedValue();
                invalidate();
            });
            anim.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    if (after != null) after.run();
                }
            });
            anim.start();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth(), cy = getHeight() * 0.5f;
            float gap = 32f * d;
            float startX = w * 0.5f - gap * 1.5f;
            float r = 7.5f * d;
            for (int i = 0; i < 4; i++) {
                float x = startX + i * gap;
                if (state == 2) {
                    x = x + (w * 0.5f - x) * merge;
                    fill.setColor(0xFF34C759);
                    float radius = r * (1f + 0.35f * merge);
                    canvas.drawCircle(x, cy, radius, fill);
                } else if (state == 1) {
                    fill.setColor(0xFFFF3B30);
                    canvas.drawCircle(x, cy, r, fill);
                } else if (i < count) {
                    fill.setColor(normalCol);
                    canvas.drawCircle(x, cy, r, fill);
                } else {
                    stroke.setColor((emptyCol & 0x00FFFFFF) | 0x88000000);
                    canvas.drawCircle(x, cy, r - stroke.getStrokeWidth() * 0.5f, stroke);
                }
            }
        }
    }
}
