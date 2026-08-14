package com.focusguard.app;

import android.content.Context;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Space;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

final class LimitOverlayController {
    private static final String TAG = "FocusGuardOverlay";
    private static final String WINDOW_TITLE = "FocusGuardLimitOverlay";

    private final Context context;
    private final WindowManager windowManager;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Runnable goHome;

    private View root;
    private volatile String shownPackage;

    LimitOverlayController(Context context, Runnable goHome) {
        this.context = context.getApplicationContext();
        this.windowManager = (WindowManager)
                this.context.getSystemService(Context.WINDOW_SERVICE);
        this.goHome = goHome;
    }

    void show(Prefs.AppLimit limit, long usedMillis, long nextResetMillis) {
        if (limit == null) return;
        mainHandler.post(() -> showOnMain(limit, usedMillis, nextResetMillis));
    }

    void hide() {
        mainHandler.post(this::hideOnMain);
    }

    boolean isShowing() {
        return shownPackage != null && !shownPackage.isEmpty();
    }

    String shownPackage() {
        return shownPackage;
    }

    void destroy() {
        mainHandler.removeCallbacksAndMessages(null);
        if (Looper.myLooper() == Looper.getMainLooper()) hideOnMain();
        else mainHandler.post(this::hideOnMain);
    }

    private void showOnMain(Prefs.AppLimit limit, long usedMillis, long nextResetMillis) {
        if (!Settings.canDrawOverlays(context) || windowManager == null) {
            Log.w(TAG, "Overlay permission unavailable for " + limit.packageName);
            hideOnMain();
            return;
        }
        if (root != null) hideOnMain();
        View overlay = buildView(limit, usedMillis, nextResetMillis);
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.START;
        params.setTitle(WINDOW_TITLE);
        try {
            windowManager.addView(overlay, params);
            root = overlay;
            shownPackage = limit.packageName;
            overlay.requestFocus();
        } catch (RuntimeException exception) {
            root = null;
            shownPackage = null;
            Log.e(TAG, "Unable to add limit overlay for " + limit.packageName, exception);
        }
    }

    private View buildView(Prefs.AppLimit limit, long usedMillis, long nextResetMillis) {
        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setGravity(Gravity.CENTER_HORIZONTAL);
        content.setPadding(Ui.dp(context, 28), Ui.dp(context, 52),
                Ui.dp(context, 28), Ui.dp(context, 32));
        content.setBackgroundColor(Color.rgb(32, 24, 25));
        content.setClickable(true);
        content.setFocusable(true);
        content.setFocusableInTouchMode(true);
        content.setOnKeyListener((view, keyCode, event) -> {
            if (keyCode == KeyEvent.KEYCODE_BACK && event.getAction() == KeyEvent.ACTION_UP) {
                returnHome();
                return true;
            }
            return false;
        });

        ImageView icon = new ImageView(context);
        try {
            Drawable drawable = context.getPackageManager()
                    .getApplicationIcon(limit.packageName);
            icon.setImageDrawable(drawable);
        } catch (Exception ignored) {
            icon.setImageResource(android.R.drawable.ic_lock_lock);
        }
        content.addView(icon, new LinearLayout.LayoutParams(
                Ui.dp(context, 84), Ui.dp(context, 84)));

        TextView badge = Ui.badge(context, "今日限额已用完",
                Color.rgb(91, 42, 43), Color.rgb(255, 218, 214));
        content.addView(badge, Ui.matchWrap(context, 24));

        TextView title = Ui.text(context, limit.label + " 已暂停",
                28, Color.WHITE, true);
        title.setGravity(Gravity.CENTER);
        content.addView(title, Ui.matchWrap(context, 22));

        TextView usage = Ui.text(context,
                "本周期已使用 " + UsageAccess.formatMinutes(usedMillis)
                        + "\n设定限额 " + limit.minutes + " 分钟",
                16, Color.rgb(226, 191, 188), false);
        usage.setGravity(Gravity.CENTER);
        content.addView(usage, Ui.matchWrap(context, 16));

        Space flexible = new Space(context);
        content.addView(flexible, new LinearLayout.LayoutParams(1, 0, 1));

        LinearLayout messageCard = Ui.card(context);
        messageCard.setBackgroundColor(Color.rgb(56, 44, 45));
        String reset = new SimpleDateFormat("MM月dd日 HH:mm", Locale.getDefault())
                .format(new Date(nextResetMillis));
        TextView message = Ui.text(context,
                "本周期无法解锁\n\n将在 " + reset + " 自动重置。",
                15, Color.WHITE, true);
        message.setGravity(Gravity.CENTER);
        messageCard.addView(message);
        content.addView(messageCard, Ui.matchWrap(context, 16));

        Button home = Ui.button(context, "返回桌面",
                Color.rgb(255, 218, 214), Color.rgb(65, 14, 11));
        home.setOnClickListener(view -> returnHome());
        content.addView(home, Ui.matchWrap(context, 16));
        return content;
    }

    private void returnHome() {
        if (goHome != null) goHome.run();
        mainHandler.postDelayed(this::hideOnMain, 120L);
    }

    private void hideOnMain() {
        View current = root;
        root = null;
        shownPackage = null;
        if (current == null || windowManager == null) return;
        try {
            windowManager.removeViewImmediate(current);
        } catch (RuntimeException exception) {
            Log.w(TAG, "Unable to remove limit overlay", exception);
        }
    }
}
