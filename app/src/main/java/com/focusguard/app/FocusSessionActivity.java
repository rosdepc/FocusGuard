package com.focusguard.app;

import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.Space;
import android.widget.TextView;
import android.widget.Toast;

public class FocusSessionActivity extends android.app.Activity {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private TextView countdown;
    private TextView quota;
    private ProgressBar progress;
    private Button unlockButton;
    private boolean completed;

    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            updateCountdown();
            if (!completed) handler.postDelayed(this, 500L);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                | WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        hideSystemUi();
        if (!Prefs.isSessionActive(this)) {
            returnToDashboard();
            return;
        }
        TaskVisibility.setExcludedFromRecents(this, true);
        ProtectionService.sync(this);
        buildScreen();
        DevicePolicyHelper.enterLockTask(this);
        handler.post(ticker);
    }

    @Override
    protected void onResume() {
        super.onResume();
        hideSystemUi();
        TaskVisibility.setExcludedFromRecents(this,
                GuardRuntimePolicy.shouldExcludeTaskFromRecents(Prefs.isSessionActive(this)));
        ProtectionService.sync(this);
        if (!Prefs.isSessionActive(this) && !completed) returnToDashboard();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        // Deliberately ignored while the session is active.
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideSystemUi();
    }

    private void buildScreen() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(Ui.dp(this, 28), Ui.dp(this, 42), Ui.dp(this, 28), Ui.dp(this, 30));
        root.setBackgroundColor(Color.rgb(22, 18, 31));

        root.addView(Ui.badge(this, "锁机进行中", Color.rgb(64, 53, 84), Color.rgb(234, 221, 255)),
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));

        String label = Prefs.getSessionLabel(this);
        TextView task = Ui.text(this, label.isEmpty() ? "保持专注" : label,
                24, Color.WHITE, true);
        task.setGravity(Gravity.CENTER);
        root.addView(task, Ui.matchWrap(this, 28));

        TextView hint = Ui.text(this, "距离重新获得完整使用权还有", 14,
                Color.rgb(202, 196, 208), false);
        hint.setGravity(Gravity.CENTER);
        root.addView(hint, Ui.matchWrap(this, 10));

        countdown = Ui.text(this, "00:00:00", 54, Color.WHITE, true);
        countdown.setGravity(Gravity.CENTER);
        countdown.setLetterSpacing(0.04f);
        root.addView(countdown, Ui.matchWrap(this, 10));

        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(1000);
        progress.setProgressTintList(android.content.res.ColorStateList.valueOf(Color.rgb(208, 188, 255)));
        progress.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.rgb(61, 56, 69)));
        root.addView(progress, Ui.matchWrap(this, 22));

        Space flexible = new Space(this);
        root.addView(flexible, new LinearLayout.LayoutParams(1, 0, 1));

        LinearLayout quotaCard = Ui.card(this);
        quotaCard.setBackgroundColor(Color.rgb(42, 37, 50));
        TextView quotaTitle = Ui.text(this, "提前结束额度", 16, Color.WHITE, true);
        quotaCard.addView(quotaTitle);
        quota = Ui.text(this, "", 13, Color.rgb(202, 196, 208), false);
        quotaCard.addView(quota, Ui.matchWrap(this, 6));
        root.addView(quotaCard, Ui.matchWrap(this, 20));

        unlockButton = Ui.button(this, "", Ui.DANGER, Color.WHITE);
        unlockButton.setOnClickListener(v -> confirmEarlyUnlock());
        root.addView(unlockButton, Ui.matchWrap(this, 14));

        Button emergency = Ui.button(this, "紧急呼叫", Color.rgb(64, 53, 84), Color.WHITE);
        emergency.setOnClickListener(v -> openEmergencyDialer());
        root.addView(emergency, Ui.matchWrap(this, 10));

        TextView footer = Ui.text(this,
                DevicePolicyHelper.isDeviceOwner(this)
                        ? "系统级严格模式 · Home 与最近任务已锁定"
                        : "本机拦截模式 · 请勿关闭应用拦截服务",
                12, Color.rgb(166, 160, 170), false);
        footer.setGravity(Gravity.CENTER);
        root.addView(footer, Ui.matchWrap(this, 18));

        setContentView(root);
        updateQuota();
    }

    private void updateCountdown() {
        long now = System.currentTimeMillis();
        long end = Prefs.getSessionEnd(this);
        long remaining = end - now;
        if (remaining <= 0L) {
            completed = true;
            Prefs.endSession(this);
            ProtectionService.sync(this);
            TaskVisibility.setExcludedFromRecents(this, false);
            DevicePolicyHelper.exitLockTask(this);
            Toast.makeText(this, "专注完成", Toast.LENGTH_SHORT).show();
            returnToDashboard();
            return;
        }
        countdown.setText(UsageAccess.formatCountdown(remaining));
        long start = Prefs.getSessionStart(this);
        long duration = Math.max(1L, end - start);
        long elapsed = Math.max(0L, Math.min(duration, now - start));
        progress.setProgress((int) (elapsed * 1000L / duration));
    }

    private void updateQuota() {
        int remaining = Prefs.getUnlocksRemaining(this);
        quota.setText("本月剩余 " + remaining + " / " + Prefs.MONTHLY_EARLY_UNLOCK_LIMIT
                + " 次。提前结束将立即消耗 1 次，无法撤销。");
        unlockButton.setEnabled(remaining > 0);
        unlockButton.setText(remaining > 0 ? "使用 1 次额度并提前结束" : "本月提前结束额度已用完");
        unlockButton.setBackgroundTintList(android.content.res.ColorStateList.valueOf(
                remaining > 0 ? Ui.DANGER : Color.rgb(90, 84, 94)));
    }

    private void confirmEarlyUnlock() {
        int remaining = Prefs.getUnlocksRemaining(this);
        if (remaining <= 0) {
            updateQuota();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("确定提前结束？")
                .setMessage("本月当前剩余 " + remaining + " 次。确认后将消耗 1 次，并立即结束本次锁机。")
                .setPositiveButton("消耗 1 次并结束", (dialog, which) -> {
                    if (Prefs.consumeEarlyUnlock(this)) {
                        completed = true;
                        ProtectionService.sync(this);
                        TaskVisibility.setExcludedFromRecents(this, false);
                        DevicePolicyHelper.exitLockTask(this);
                        returnToDashboard();
                    } else {
                        updateQuota();
                    }
                })
                .setNegativeButton("继续专注", null)
                .show();
    }

    private void openEmergencyDialer() {
        try {
            startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:112")));
        } catch (RuntimeException exception) {
            Toast.makeText(this, "无法打开系统拨号界面", Toast.LENGTH_SHORT).show();
        }
    }

    private void returnToDashboard() {
        handler.removeCallbacksAndMessages(null);
        if (!Prefs.isSessionActive(this)) {
            TaskVisibility.setExcludedFromRecents(this, false);
        }
        Intent intent = new Intent(this, MainActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(intent);
        finish();
    }

    private void hideSystemUi() {
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }
}
