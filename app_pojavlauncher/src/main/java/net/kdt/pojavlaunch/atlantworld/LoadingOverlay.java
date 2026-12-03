package net.kdt.pojavlaunch.atlantworld;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import net.kdt.pojavlaunch.Logger;
import net.kdt.pojavlaunch.R;

import java.util.regex.Pattern;

/**
 * AtlantWorld loading screen shown over the game until Minecraft is ready: full-screen pictures
 * that slowly pan and change, the logo, tips, and the current loading step read from the game log.
 * Covers the black window and the vanilla loading screen.
 */
@SuppressLint("ViewConstructor")
public class LoadingOverlay extends FrameLayout implements Logger.eventLogListener {
    // AtlantWorld screenshots from the project owner
    private static final int[] PICTURES = {R.drawable.aw_load_1, R.drawable.aw_load_2, R.drawable.aw_load_3, R.drawable.aw_load_4,
            R.drawable.aw_load_5, R.drawable.aw_load_6, R.drawable.aw_load_7, R.drawable.aw_load_8, R.drawable.aw_load_9,
            R.drawable.aw_load_10, R.drawable.aw_load_11, R.drawable.aw_load_12, R.drawable.aw_load_13, R.drawable.aw_load_14};
    private static final String[] TIPS = {
            "Команда /gps — лучший способ навигации: показывает путь до нужного места.",
            "Чтобы вступить во фракцию, дождитесь набора в гос. волну или подайте заявку в Discord фракции.",
            "Медицинскую карту можно получить у врача в больнице.",
            "Лицензию на оружие можно получить у игрока с должностью Лицензиар.",
            "Водительские права и образование — самое важное для старта.",
            "Оранжевая кнопка с буквой F справа: завести транспорт, сесть в него и другие действия на сервере.",
            "Кнопка «Команды» вверху слева открывает список: /sit — сесть, /lay — лечь.",
            "Кнопка с микрофоном справа включает голосовой чат, кнопка с зачёркнутым микрофоном под ней выключает ваш микрофон.",
            "Кнопка со смайликом вверху открывает колесо эмоций.",
            "Кнопка с мечом делает удар (как левая кнопка мыши). Кнопка с мишенью делает прицел, лук, щит, еду (как правая).",
            "Кнопка с человечком открывает меню игрока, на которого вы смотрите.",
            "Кнопка с тремя точками у хотбара открывает инвентарь, кнопка с двумя полосками вверху ставит паузу.",
            "Кнопка «Ещё» вверху слева: обзор F5, список игроков, выбросить предмет, клавиатура.",
            "Схему управления можно сменить в лаунчере: кнопка «Управление» на главном экране.",
            "Первый запуск дольше обычного: игра готовит моды и ресурспак.",
            "Это неофициальный порт. Поддержка: Discord kirillburnside.",
    };
    public static final String PREF_GAME_READY = "atlantworld_game_ready";
    private static final long SLIDE_MS = 7000;
    private static final long SKIP_AFTER_MS = 45_000;
    private static final long QUIET_HIDE_MS = 2500;
    private static final Pattern MODS_LOADED = Pattern.compile("Loading \\d+ mods");

    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final ImageView[] mSlides = new ImageView[2];
    private final TextView mStep, mTip, mPercent;
    private final View mBar;
    private final Button mSkip;
    private final long mStart = SystemClock.elapsedRealtime();
    private int mSlide = (int) (Math.random() * PICTURES.length), mTipIndex, mProgress = 5;
    private boolean mAlmostDone, mHidden;
    private long mLastLog;

    /** Views kept invisible (alpha 0) while loading, e.g. the touch buttons. */
    private View[] mCovered = new View[0];

    public static LoadingOverlay attach(Activity activity, View... covered) {
        LoadingOverlay overlay = new LoadingOverlay(activity);
        overlay.mCovered = covered;
        for (View v : covered) if (v != null) v.setAlpha(0f);
        ((ViewGroup) activity.getWindow().getDecorView()).addView(overlay,
                new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        Logger.addLogListener(overlay);
        // Cleared until the game reports it is ready, the launcher reads it on the next start.
        net.kdt.pojavlaunch.prefs.LauncherPreferences.DEFAULT_PREF.edit().putBoolean(PREF_GAME_READY, false).commit();
        return overlay;
    }

    private LoadingOverlay(Context ctx) {
        super(ctx);
        setBackgroundColor(Color.BLACK);
        setClickable(true); // the game below must not get touches while loading
        setElevation(dp(100));

        for (int i = 0; i < 2; i++) {
            ImageView v = new ImageView(ctx);
            v.setScaleType(ImageView.ScaleType.CENTER_CROP);
            v.setAlpha(0f);
            mSlides[i] = v;
            addView(v, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        }

        View shade = new View(ctx);
        shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP,
                new int[]{0xE6000000, 0x66000000, 0x00000000}));
        addView(shade, new LayoutParams(LayoutParams.MATCH_PARENT, dp(190), Gravity.BOTTOM));

        TextView badge = text(ctx, "Неофициальный порт", 11, 0xCCFFFFFF, false);
        badge.setPadding(dp(10), dp(4), dp(10), dp(4));
        GradientDrawable badgeBg = new GradientDrawable();
        badgeBg.setColor(0x80000000);
        badgeBg.setCornerRadius(dp(10));
        badge.setBackground(badgeBg);
        LayoutParams badgeLp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.START);
        badgeLp.setMargins(dp(16), dp(14), 0, 0);
        addView(badge, badgeLp);

        // Bottom left: logo, title, tip
        LinearLayout left = new LinearLayout(ctx);
        left.setOrientation(LinearLayout.HORIZONTAL);
        left.setGravity(Gravity.CENTER_VERTICAL);
        ImageView logo = new ImageView(ctx);
        logo.setImageResource(R.drawable.aw_logo);
        left.addView(logo, new LinearLayout.LayoutParams(dp(64), dp(64)));
        LinearLayout texts = new LinearLayout(ctx);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setPadding(dp(12), 0, 0, 0);
        texts.addView(text(ctx, "ATLANTWORLD", 26, Color.WHITE, true));
        mTip = text(ctx, TIPS[0], 13, 0xDDFFFFFF, false);
        mTip.setMaxWidth(dp(420));
        texts.addView(mTip);
        left.addView(texts);
        LayoutParams leftLp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.START);
        leftLp.setMargins(dp(24), 0, 0, dp(26));
        addView(left, leftLp);

        // Bottom right: spinner and current step, like GTA's corner loader
        LinearLayout right = new LinearLayout(ctx);
        right.setOrientation(LinearLayout.HORIZONTAL);
        right.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        LinearLayout stepBox = new LinearLayout(ctx);
        stepBox.setOrientation(LinearLayout.VERTICAL);
        stepBox.setGravity(Gravity.END);
        mStep = text(ctx, "Запуск игры", 14, Color.WHITE, true);
        mStep.setGravity(Gravity.END);
        mStep.setMaxWidth(dp(300));
        mPercent = text(ctx, "5%", 12, 0xFFF97316, true);
        stepBox.addView(mStep);
        stepBox.addView(mPercent);
        right.addView(stepBox);
        ProgressBar spinner = new ProgressBar(ctx);
        spinner.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(0xFFF97316));
        LinearLayout.LayoutParams spLp = new LinearLayout.LayoutParams(dp(34), dp(34));
        spLp.setMargins(dp(12), 0, 0, 0);
        right.addView(spinner, spLp);
        LayoutParams rightLp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.END);
        rightLp.setMargins(0, 0, dp(24), dp(30));
        addView(right, rightLp);

        mBar = new View(ctx);
        mBar.setBackgroundColor(0xFFF97316);
        mBar.setPivotX(0);
        mBar.setScaleX(0.05f);
        addView(mBar, new LayoutParams(LayoutParams.MATCH_PARENT, dp(3), Gravity.BOTTOM));

        mSkip = new Button(ctx);
        mSkip.setText("Скрыть загрузку");
        mSkip.setAllCaps(false);
        mSkip.setTextColor(Color.WHITE);
        mSkip.setTextSize(12);
        GradientDrawable skipBg = new GradientDrawable();
        skipBg.setColor(0x99000000);
        skipBg.setStroke(dp(1), 0x66FFFFFF);
        skipBg.setCornerRadius(dp(16));
        mSkip.setBackground(skipBg);
        mSkip.setVisibility(GONE);
        mSkip.setOnClickListener(v -> hide());
        LayoutParams skipLp = new LayoutParams(LayoutParams.WRAP_CONTENT, dp(34), Gravity.TOP | Gravity.END);
        skipLp.setMargins(0, dp(12), dp(16), 0);
        addView(mSkip, skipLp);

        showSlide();
        mHandler.postDelayed(mTick, 1000);
    }

    private final Runnable mTick = new Runnable() {
        @Override
        public void run() {
            if (mHidden) return;
            long now = SystemClock.elapsedRealtime();
            if (now - mStart > SKIP_AFTER_MS) mSkip.setVisibility(VISIBLE);
            if (mAlmostDone && now - mLastLog > QUIET_HIDE_MS) {
                hide();
                return;
            }
            mHandler.postDelayed(this, 500);
        }
    };

    private final Runnable mNextSlide = this::showSlide;

    /** Crossfade to the next picture with a slow zoom and pan. */
    private void showSlide() {
        if (mHidden) return;
        ImageView in = mSlides[mSlide % 2], out = mSlides[(mSlide + 1) % 2];
        in.setImageResource(PICTURES[mSlide % PICTURES.length]);
        boolean even = mSlide % 2 == 0;
        in.setScaleX(1.08f);
        in.setScaleY(1.08f);
        in.setTranslationX(even ? -dp(18) : dp(18));
        in.animate().alpha(1f).setDuration(900).start();
        in.animate().scaleX(1.18f).scaleY(1.18f).translationX(even ? dp(18) : -dp(18))
                .setDuration(SLIDE_MS + 1200).setStartDelay(0).start();
        out.animate().alpha(0f).setDuration(900).start();
        if (mSlide > 0) {
            mTipIndex = (mTipIndex + 1) % TIPS.length;
            mTip.setText(TIPS[mTipIndex]);
        }
        mSlide++;
        mHandler.postDelayed(mNextSlide, SLIDE_MS);
    }

    @Override
    public void onEventLogged(String line) {
        if (line == null) return;
        mHandler.post(() -> onLine(line));
    }

    private void onLine(String line) {
        if (mHidden) return;
        mLastLog = SystemClock.elapsedRealtime();
        if (line.contains("Crash Report") || line.contains("Incompatible mods found")
                || line.contains("Exception in thread \"Render thread\"")) {
            hide(); // let the player see the error
        } else if (line.contains("Fabric is preparing JARs")) {
            step("Первый запуск: подготовка модов, это дольше обычного", 15);
        } else if (line.contains("Loading Minecraft")) {
            step("Запуск Fabric", 10);
        } else if (MODS_LOADED.matcher(line).find()) {
            step("Загрузка модов", 25);
        } else if (line.contains("Backend library") || line.contains("Setting user")) {
            step("Создание окна игры", 40);
        } else if (line.contains("Reloading ResourceManager")) {
            step("Загрузка ресурспака AtlantWorld", 55);
        } else if (line.contains("Created:") && line.contains("atlas")) {
            step("Загрузка текстур", Math.min(90, Math.max(mProgress, 60) + 2));
        } else if (line.contains("Sound engine started")) {
            step("Почти готово", 95);
            mAlmostDone = true;
            net.kdt.pojavlaunch.prefs.LauncherPreferences.DEFAULT_PREF.edit().putBoolean(PREF_GAME_READY, true).apply();
        }
    }

    private void step(String text, int progress) {
        mStep.setText(text);
        if (progress > mProgress) mProgress = progress;
        mPercent.setText(mProgress + "%");
        mBar.animate().scaleX(mProgress / 100f).setDuration(400).start();
    }

    public void hide() {
        if (mHidden) return;
        mHidden = true;
        Logger.removeLogListener(this);
        mHandler.removeCallbacksAndMessages(null);
        for (View v : mCovered) if (v != null) v.animate().alpha(1f).setDuration(600).start();
        animate().alpha(0f).setDuration(600).withEndAction(() -> {
            if (getParent() instanceof ViewGroup) ((ViewGroup) getParent()).removeView(this);
        }).start();
    }

    private TextView text(Context ctx, String s, int sp, int color, boolean bold) {
        TextView t = new TextView(ctx);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setShadowLayer(dp(3), 0, dp(1), 0xAA000000);
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return t;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
