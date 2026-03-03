package com.timing.game;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.WindowManager;
import android.view.animation.OvershootInterpolator;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.constraintlayout.widget.ConstraintLayout;
import androidx.core.content.ContextCompat;

import com.google.android.material.button.MaterialButton;

import java.util.Locale;
import java.util.Random;

public class MainActivity extends AppCompatActivity {

    private static final int STATE_IDLE    = 0;
    private static final int STATE_RUNNING = 1;
    private static final int STATE_STOPPED = 2;

    private static final long TICK_INTERVAL = 10L;

    // Hedef süreler (ms) — son index = RANDOM mod
    private static final long[] TARGETS    = {500L, 1000L, 2000L, 3000L, -1L};
    private static final int MODE_RANDOM   = 4;
    private static final long RANDOM_MIN   = 300L;
    private static final long RANDOM_MAX   = 5000L;

    private int gameState      = STATE_IDLE;
    private int selectedTarget = 1; // varsayılan: 1.0s
    private long targetMs      = TARGETS[1];
    private long randomTargetMs = 1000L; // random modda her oyun başında değişir

    private final Random rng = new Random();

    private long startTimeMs = 0L;
    private long elapsedMs   = 0L;

    private final Handler handler = new Handler(Looper.getMainLooper());

    // Views
    private TextView tvTimer, tvResult, tvBest, tvHint, tvTarget, tvPerfect;
    private TextView btnNewRandom;
    private MaterialButton btnTap;
    private View viewBarFill, viewBarBg, viewFlash;
    private TextView[] targetBtns;

    private SharedPreferences prefs;

    // ── Ticker ────────────────────────────────────────────────────────────────

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            if (gameState != STATE_RUNNING) return;
            elapsedMs = System.currentTimeMillis() - startTimeMs;
            updateTimerDisplay(elapsedMs);
            updateProgressBar(elapsedMs);
            handler.postDelayed(this, TICK_INTERVAL);
        }
    };

    // ── Lifecycle ─────────────────────────────────────────────────────────────

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(R.layout.activity_main);

        tvTimer      = findViewById(R.id.tvTimer);
        tvResult     = findViewById(R.id.tvResult);
        tvBest       = findViewById(R.id.tvBest);
        tvHint       = findViewById(R.id.tvHint);
        tvTarget     = findViewById(R.id.tvTarget);
        tvPerfect    = findViewById(R.id.tvPerfect);
        btnTap       = findViewById(R.id.btnTap);
        btnNewRandom = findViewById(R.id.btnNewRandom);
        viewBarFill  = findViewById(R.id.viewBarFill);
        viewBarBg    = findViewById(R.id.viewBarBg);
        viewFlash    = findViewById(R.id.viewFlash);

        targetBtns = new TextView[]{
            findViewById(R.id.btnTarget05),
            findViewById(R.id.btnTarget1),
            findViewById(R.id.btnTarget2),
            findViewById(R.id.btnTarget3),
            findViewById(R.id.btnTargetRandom)
        };

        prefs = getPreferences(MODE_PRIVATE);

        setupTargetButtons();
        refreshBestDisplay();
        setBarWidth(0);
        updateTargetDisplay();

        btnTap.setOnClickListener(v -> handleTap());

        btnNewRandom.setOnClickListener(v -> {
            pickNewRandomTarget();
            updateTargetDisplay();
            resetGame();
        });
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (gameState == STATE_RUNNING) {
            handler.removeCallbacks(ticker);
            elapsedMs = System.currentTimeMillis() - startTimeMs;
            gameState = STATE_STOPPED;
            showResult(elapsedMs);
        }
    }

    // ── Target seçimi ─────────────────────────────────────────────────────────

    private void setupTargetButtons() {
        for (int i = 0; i < targetBtns.length; i++) {
            final int idx = i;
            targetBtns[i].setOnClickListener(v -> {
                if (gameState == STATE_RUNNING) return;
                selectedTarget = idx;
                if (idx == MODE_RANDOM) {
                    pickNewRandomTarget(); // ilk hedefi hemen üret
                } else {
                    targetMs = TARGETS[idx];
                }
                updateTargetButtonStyles();
                updateTargetDisplay();
                resetGame();
            });
        }
        updateTargetButtonStyles();
    }

    private void pickNewRandomTarget() {
        // RANDOM_MIN ile RANDOM_MAX arası, 100ms adımlarla
        long range = (RANDOM_MAX - RANDOM_MIN) / 100;
        randomTargetMs = RANDOM_MIN + rng.nextInt((int) range) * 100L;
        targetMs = randomTargetMs;
    }

    private void updateTargetButtonStyles() {
        for (int i = 0; i < targetBtns.length; i++) {
            if (i == selectedTarget) {
                targetBtns[i].setBackgroundResource(R.drawable.bg_target_btn_active);
                targetBtns[i].setTextColor(ContextCompat.getColor(this, R.color.text_white));
            } else {
                targetBtns[i].setBackgroundResource(R.drawable.bg_target_btn);
                targetBtns[i].setTextColor(ContextCompat.getColor(this, R.color.text_dim));
            }
        }
    }

    private void updateTargetDisplay() {
        double sec = targetMs / 1000.0;
        tvTarget.setText(String.format(Locale.US, "%.2f", sec));
    }


    // ── Game logic ────────────────────────────────────────────────────────────

    private void handleTap() {
        switch (gameState) {
            case STATE_IDLE:    startGame();  break;
            case STATE_RUNNING: stopGame();   break;
            case STATE_STOPPED: resetGame();  break;
        }
    }

    private void startGame() {
        gameState   = STATE_RUNNING;
        startTimeMs = System.currentTimeMillis();
        elapsedMs   = 0L;

        tvResult.setText("");
        tvPerfect.setAlpha(0f);
        tvTimer.setTextColor(ContextCompat.getColor(this, R.color.text_white));
        tvTimer.setScaleX(1f);
        tvTimer.setScaleY(1f);
        tvHint.setText(R.string.hint_stop);
        animateButtonColor(R.color.btn_bg, R.color.accent_red);

        handler.post(ticker);
    }

    private void stopGame() {
        handler.removeCallbacks(ticker);
        elapsedMs = System.currentTimeMillis() - startTimeMs;
        gameState = STATE_STOPPED;

        updateTimerDisplay(elapsedMs);
        updateProgressBar(elapsedMs);
        showResult(elapsedMs);

        tvHint.setText(R.string.hint_restart);
        animateButtonColor(R.color.accent_red, R.color.btn_bg);
        btnTap.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);

        // RND modda "Yeni Hedef" butonu göster
        if (selectedTarget == MODE_RANDOM) {
            btnNewRandom.setVisibility(View.VISIBLE);
            btnNewRandom.setAlpha(0f);
            btnNewRandom.animate().alpha(1f).setDuration(300).start();
        }
    }

    private void resetGame() {
        gameState = STATE_IDLE;
        elapsedMs = 0L;

        tvTimer.setText("0.00");
        tvTimer.setTextColor(ContextCompat.getColor(this, R.color.text_white));
        tvTimer.setScaleX(1f);
        tvTimer.setScaleY(1f);
        tvResult.setText("");
        tvPerfect.setAlpha(0f);
        tvHint.setText(R.string.hint_start);
        btnNewRandom.setVisibility(View.GONE);
        setBarWidth(0);
        refreshBestDisplay();
    }

    // ── Display helpers ───────────────────────────────────────────────────────

    private void updateTimerDisplay(long ms) {
        double seconds = ms / 1000.0;
        tvTimer.setText(String.format(Locale.US, "%.2f", seconds));
    }

    private void updateProgressBar(long ms) {
        viewBarBg.post(() -> {
            int maxWidth = viewBarBg.getWidth();
            float ratio  = Math.min(1f, (float) ms / targetMs);
            setBarWidth(Math.round(maxWidth * ratio));
        });
    }

    private void setBarWidth(int px) {
        android.view.ViewGroup.LayoutParams lp = viewBarFill.getLayoutParams();
        lp.width = px;
        viewBarFill.setLayoutParams(lp);
    }

    // ── Sonuç & efektler ──────────────────────────────────────────────────────

    private void showResult(long ms) {
        double seconds = ms / 1000.0;
        double target  = targetMs / 1000.0;
        double diff    = Math.abs(seconds - target);
        String grade   = getGrade(diff);
        boolean isPerfect = diff <= 0.010;

        int timerColor = getAccuracyColor(diff);
        tvTimer.setTextColor(timerColor);

        if (isPerfect) {
            playPerfectEffect();
        } else {
            playNormalEffect();
        }

        String sign = (seconds - target) >= 0 ? "+" : "";
        String diffText = String.format(Locale.US, "%s  %s%.3f s", grade, sign, seconds - target);
        tvResult.setText(diffText);
        tvResult.setTextColor(timerColor);

        // Random modda best skor takip edilmez (hedef her seferinde farklı)
        if (selectedTarget == MODE_RANDOM) {
            tvBest.setText("");
            return;
        }

        String bestKey = "best_" + selectedTarget;
        double savedBest = Double.longBitsToDouble(
            prefs.getLong(bestKey, Double.doubleToLongBits(Double.MAX_VALUE)));

        if (diff < savedBest) {
            prefs.edit().putLong(bestKey, Double.doubleToLongBits(diff)).apply();
            refreshBestDisplay();
            tvBest.setTextColor(ContextCompat.getColor(this, R.color.accent_red));
        } else {
            tvBest.setTextColor(ContextCompat.getColor(this, R.color.text_dim));
        }
    }

    private void playPerfectEffect() {
        // 1. Timer büyüme animasyonu
        tvTimer.animate()
            .scaleX(1.25f).scaleY(1.25f)
            .setDuration(150)
            .withEndAction(() ->
                tvTimer.animate().scaleX(1f).scaleY(1f)
                    .setInterpolator(new OvershootInterpolator(3f))
                    .setDuration(400).start())
            .start();

        // 2. Ekran kırmızı flash
        viewFlash.setAlpha(0f);
        viewFlash.animate()
            .alpha(0.35f)
            .setDuration(80)
            .withEndAction(() ->
                viewFlash.animate().alpha(0f).setDuration(400).start())
            .start();

        // 3. "PERFECT!" yazısı belirip kaybolur
        tvPerfect.setAlpha(0f);
        tvPerfect.setScaleX(0.5f);
        tvPerfect.setScaleY(0.5f);
        tvPerfect.animate()
            .alpha(1f).scaleX(1f).scaleY(1f)
            .setDuration(200)
            .setInterpolator(new OvershootInterpolator(2f))
            .withEndAction(() ->
                tvPerfect.animate()
                    .alpha(0f)
                    .setStartDelay(800)
                    .setDuration(400)
                    .start())
            .start();

        // 4. Haptic feedback (güçlü)
        btnTap.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);

        // 5. Timer rengi kırmızı
        tvTimer.setTextColor(ContextCompat.getColor(this, R.color.accent_red));
    }

    private void playNormalEffect() {
        tvTimer.animate()
            .scaleX(1.08f).scaleY(1.08f)
            .setDuration(100)
            .withEndAction(() ->
                tvTimer.animate().scaleX(1f).scaleY(1f)
                    .setInterpolator(new OvershootInterpolator())
                    .setDuration(200).start())
            .start();
    }

    private void refreshBestDisplay() {
        if (selectedTarget == MODE_RANDOM) {
            tvBest.setText("");
            return;
        }
        String bestKey = "best_" + selectedTarget;
        double best = Double.longBitsToDouble(
            prefs.getLong(bestKey, Double.doubleToLongBits(Double.MAX_VALUE)));
        if (best < Double.MAX_VALUE) {
            tvBest.setText(String.format(Locale.US, "BEST  ±%.3f s", best));
        } else {
            tvBest.setText("");
        }
    }

    /**
     * Diff eşikleri (saniye cinsinden):
     *  ≤ 0.010 → PERFECT
     *  ≤ 0.030 → GREAT
     *  ≤ 0.060 → GOOD
     *  ≤ 0.120 → OK
     *  else    → MISS
     */
    private String getGrade(double diff) {
        if (diff <= 0.010) return "PERFECT";
        if (diff <= 0.030) return "GREAT";
        if (diff <= 0.060) return "GOOD";
        if (diff <= 0.120) return "OK";
        return "MISS";
    }

    private int getAccuracyColor(double diff) {
        if (diff <= 0.010) return ContextCompat.getColor(this, R.color.accent_red);
        if (diff <= 0.060) return ContextCompat.getColor(this, R.color.text_white);
        return ContextCompat.getColor(this, R.color.text_dim);
    }

    // ── Buton animasyonu ──────────────────────────────────────────────────────

    private void animateButtonColor(int fromRes, int toRes) {
        int from = ContextCompat.getColor(this, fromRes);
        int to   = ContextCompat.getColor(this, toRes);
        ValueAnimator anim = ValueAnimator.ofObject(new ArgbEvaluator(), from, to);
        anim.setDuration(200);
        anim.addUpdateListener(a ->
            btnTap.setBackgroundTintList(
                android.content.res.ColorStateList.valueOf((int) a.getAnimatedValue())));
        anim.start();
    }
}
