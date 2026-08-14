package com.focusguard.app;

import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Space;
import android.widget.TextView;

public class BlockActivity extends android.app.Activity {
    static final String EXTRA_PACKAGE = "package";
    static final String EXTRA_LABEL = "label";
    private String packageName;
    private String blockedDay;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        blockedDay = Prefs.dayKey();
        readIntent(getIntent());
        buildScreen();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        blockedDay = Prefs.dayKey();
        readIntent(intent);
        buildScreen();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!blockedDay.equals(Prefs.dayKey()) || Prefs.findLimit(this, packageName) == null) {
            finish();
        }
    }

    @Override
    public void onBackPressed() {
        goHome();
    }

    private void readIntent(Intent intent) {
        packageName = intent == null ? "" : intent.getStringExtra(EXTRA_PACKAGE);
        if (packageName == null) packageName = "";
    }

    private void buildScreen() {
        Prefs.AppLimit limit = Prefs.findLimit(this, packageName);
        String label = getIntent() == null ? null : getIntent().getStringExtra(EXTRA_LABEL);
        if (label == null || label.isEmpty()) label = limit == null ? "该应用" : limit.label;

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(Ui.dp(this, 28), Ui.dp(this, 52), Ui.dp(this, 28), Ui.dp(this, 32));
        root.setBackgroundColor(Color.rgb(32, 24, 25));

        ImageView icon = new ImageView(this);
        try {
            Drawable drawable = getPackageManager().getApplicationIcon(packageName);
            icon.setImageDrawable(drawable);
        } catch (Exception ignored) {
            icon.setImageResource(android.R.drawable.ic_lock_lock);
        }
        root.addView(icon, new LinearLayout.LayoutParams(Ui.dp(this, 84), Ui.dp(this, 84)));

        TextView badge = Ui.badge(this, "今日限额已用完", Color.rgb(91, 42, 43), Color.rgb(255, 218, 214));
        root.addView(badge, Ui.matchWrap(this, 24));

        TextView title = Ui.text(this, label + " 已暂停", 28, Color.WHITE, true);
        title.setGravity(Gravity.CENTER);
        root.addView(title, Ui.matchWrap(this, 22));

        long used = UsageAccess.getTodayForegroundMillis(this, packageName);
        int minutes = limit == null ? 0 : limit.minutes;
        TextView usage = Ui.text(this,
                "今日已使用 " + UsageAccess.formatMinutes(used) + "\n设定限额 " + minutes + " 分钟",
                16, Color.rgb(226, 191, 188), false);
        usage.setGravity(Gravity.CENTER);
        root.addView(usage, Ui.matchWrap(this, 16));

        Space flexible = new Space(this);
        root.addView(flexible, new LinearLayout.LayoutParams(1, 0, 1));

        LinearLayout messageCard = Ui.card(this);
        messageCard.setBackgroundColor(Color.rgb(56, 44, 45));
        TextView message = Ui.text(this,
                "今日无法解锁\n\n限额将在明日 00:00 自动重置。修改系统时间不会在应用内提供解锁入口。",
                15, Color.WHITE, true);
        message.setGravity(Gravity.CENTER);
        messageCard.addView(message);
        root.addView(messageCard, Ui.matchWrap(this, 16));

        Button home = Ui.button(this, "返回桌面", Color.rgb(255, 218, 214), Color.rgb(65, 14, 11));
        home.setOnClickListener(v -> goHome());
        root.addView(home, Ui.matchWrap(this, 16));

        setContentView(root);
    }

    private void goHome() {
        Intent home = new Intent(Intent.ACTION_MAIN);
        home.addCategory(Intent.CATEGORY_HOME);
        home.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(home);
        finish();
    }
}
