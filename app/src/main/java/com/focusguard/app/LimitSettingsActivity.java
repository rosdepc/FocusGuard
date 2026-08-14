package com.focusguard.app;

import android.app.AlertDialog;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.text.Collator;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class LimitSettingsActivity extends android.app.Activity {
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final List<AppEntry> allApps = new ArrayList<>();
    private final List<AppEntry> visibleApps = new ArrayList<>();
    private AppAdapter adapter;
    private ProgressBar progress;
    private TextView permissionNotice;
    private Button resetTimeButton;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(Ui.SURFACE);
        getWindow().setNavigationBarColor(Ui.SURFACE);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        buildScreen();
        loadApps();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (permissionNotice != null) {
            boolean ready = protectionReady();
            permissionNotice.setText(ready
                    ? "限额保护权限已就绪。"
                    : missingProtectionText() + " 点击此处修复。");
            permissionNotice.setTextColor(ready ? Ui.SUCCESS : Ui.DANGER);
        }
        if (resetTimeButton != null) resetTimeButton.setText(resetTimeText());
        if (adapter != null) adapter.notifyDataSetChanged();
    }

    @Override
    protected void onDestroy() {
        executor.shutdownNow();
        super.onDestroy();
    }

    private void buildScreen() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(Ui.dp(this, 20), Ui.dp(this, 20), Ui.dp(this, 20), Ui.dp(this, 12));
        root.setBackgroundColor(Ui.SURFACE);

        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        Button back = Ui.button(this, "‹", Color.rgb(245, 242, 247), Ui.TEXT);
        back.setTextSize(30);
        back.setMinWidth(Ui.dp(this, 52));
        back.setOnClickListener(v -> finish());
        titleRow.addView(back, new LinearLayout.LayoutParams(Ui.dp(this, 52), Ui.dp(this, 52)));
        TextView title = Ui.text(this, "每日应用限额", 26, Ui.TEXT, true);
        LinearLayout.LayoutParams titleParams = Ui.weighted(1);
        titleParams.leftMargin = Ui.dp(this, 12);
        titleRow.addView(title, titleParams);
        root.addView(titleRow);

        TextView description = Ui.text(this,
                "达到限额后，本周期无法解锁；到达统一重置时间后自动恢复。",
                14, Ui.MUTED, false);
        root.addView(description, Ui.matchWrap(this, 14));

        resetTimeButton = Ui.button(this, resetTimeText(),
                Color.rgb(245, 242, 247), Ui.BRAND_DARK);
        resetTimeButton.setOnClickListener(v -> showResetTimePicker());
        root.addView(resetTimeButton, Ui.matchWrap(this, 12));

        permissionNotice = Ui.text(this, "", 13, Ui.DANGER, true);
        permissionNotice.setPadding(Ui.dp(this, 14), Ui.dp(this, 11), Ui.dp(this, 14), Ui.dp(this, 11));
        permissionNotice.setBackgroundColor(Color.rgb(255, 244, 244));
        permissionNotice.setOnClickListener(v -> openMissingProtectionSetting());
        root.addView(permissionNotice, Ui.matchWrap(this, 14));

        EditText search = new EditText(this);
        search.setSingleLine(true);
        search.setHint("搜索应用");
        search.setTextSize(16);
        search.setCompoundDrawablePadding(Ui.dp(this, 8));
        root.addView(search, Ui.matchWrap(this, 12));

        progress = new ProgressBar(this);
        LinearLayout.LayoutParams progressParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        progressParams.gravity = Gravity.CENTER_HORIZONTAL;
        progressParams.topMargin = Ui.dp(this, 28);
        root.addView(progress, progressParams);

        ListView list = new ListView(this);
        list.setDividerHeight(0);
        list.setClipToPadding(false);
        list.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 24));
        adapter = new AppAdapter();
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent, view, position, id) -> showLimitDialog(visibleApps.get(position)));
        root.addView(list, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                filter(s == null ? "" : s.toString());
            }
            @Override public void afterTextChanged(Editable s) {}
        });

        setContentView(root);
    }

    private void loadApps() {
        executor.execute(() -> {
            Intent launcherIntent = new Intent(Intent.ACTION_MAIN);
            launcherIntent.addCategory(Intent.CATEGORY_LAUNCHER);
            PackageManager packageManager = getPackageManager();
            List<ResolveInfo> resolved = packageManager.queryIntentActivities(launcherIntent, 0);
            Set<String> seen = new HashSet<>();
            List<AppEntry> loaded = new ArrayList<>();
            Set<String> limited = new HashSet<>();
            for (Prefs.AppLimit limit : Prefs.getLimits(this)) limited.add(limit.packageName);

            for (ResolveInfo info : resolved) {
                if (info.activityInfo == null) continue;
                String packageName = info.activityInfo.packageName;
                if (DevicePolicyHelper.isSafetyExempt(this, packageName)
                        || !seen.add(packageName)) continue;
                CharSequence rawLabel = info.loadLabel(packageManager);
                String label = rawLabel == null ? packageName : rawLabel.toString();
                Drawable icon = info.loadIcon(packageManager);
                loaded.add(new AppEntry(packageName, label, icon));
            }

            Collator collator = Collator.getInstance(Locale.CHINA);
            loaded.sort((left, right) -> {
                boolean leftLimited = limited.contains(left.packageName);
                boolean rightLimited = limited.contains(right.packageName);
                if (leftLimited != rightLimited) return leftLimited ? -1 : 1;
                return collator.compare(left.label, right.label);
            });

            runOnUiThread(() -> {
                allApps.clear();
                allApps.addAll(loaded);
                visibleApps.clear();
                visibleApps.addAll(loaded);
                progress.setVisibility(View.GONE);
                adapter.notifyDataSetChanged();
            });
        });
    }

    private void filter(String query) {
        String normalized = query.trim().toLowerCase(Locale.getDefault());
        visibleApps.clear();
        for (AppEntry entry : allApps) {
            if (normalized.isEmpty()
                    || entry.label.toLowerCase(Locale.getDefault()).contains(normalized)
                    || entry.packageName.toLowerCase(Locale.ROOT).contains(normalized)) {
                visibleApps.add(entry);
            }
        }
        adapter.notifyDataSetChanged();
    }

    private void showLimitDialog(AppEntry entry) {
        Prefs.AppLimit current = Prefs.findLimit(this, entry.packageName);
        EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setSingleLine(true);
        input.setHint("1–1440");
        input.setText(current == null ? "60" : String.valueOf(current.minutes));
        input.setSelectAllOnFocus(true);
        int padding = Ui.dp(this, 24);
        input.setPadding(padding, Ui.dp(this, 8), padding, 0);

        String usageText = UsageAccess.isGranted(this)
                ? "本周期已用 " + UsageAccess.formatMinutes(currentCycleUsage(entry.packageName))
                : "尚未授权使用情况访问";

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(entry.label)
                .setMessage(usageText + "\n设置每日可用分钟数：")
                .setView(input)
                .setPositiveButton("保存", null)
                .setNeutralButton(current == null ? "取消限额" : "移除限额", null)
                .setNegativeButton("返回", null)
                .create();
        dialog.setOnShowListener(ignored -> {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                int minutes;
                try {
                    minutes = Integer.parseInt(input.getText().toString().trim());
                } catch (NumberFormatException exception) {
                    minutes = 0;
                }
                if (minutes < 1 || minutes > 1440) {
                    Toast.makeText(this, "请输入 1–1440 分钟", Toast.LENGTH_SHORT).show();
                    return;
                }
                Prefs.saveLimit(this, new Prefs.AppLimit(entry.packageName, entry.label, minutes));
                ProtectionService.sync(this);
                DevicePolicyHelper.reconcileDailyLimits(this);
                dialog.dismiss();
                adapter.notifyDataSetChanged();
                Toast.makeText(this, "已保存每日限额", Toast.LENGTH_SHORT).show();
            });
            Button neutral = dialog.getButton(AlertDialog.BUTTON_NEUTRAL);
            neutral.setEnabled(current != null);
            neutral.setOnClickListener(v -> {
                DevicePolicyHelper.setPackageSuspended(this, entry.packageName, false);
                Prefs.removeLimit(this, entry.packageName);
                ProtectionService.sync(this);
                dialog.dismiss();
                adapter.notifyDataSetChanged();
            });
        });
        dialog.show();
    }

    private static final class AppEntry {
        final String packageName;
        final String label;
        final Drawable icon;

        AppEntry(String packageName, String label, Drawable icon) {
            this.packageName = packageName;
            this.label = label;
            this.icon = icon;
        }
    }

    private final class AppAdapter extends BaseAdapter {
        @Override public int getCount() { return visibleApps.size(); }
        @Override public AppEntry getItem(int position) { return visibleApps.get(position); }
        @Override public long getItemId(int position) { return position; }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            Holder holder;
            if (convertView == null) {
                LinearLayout row = new LinearLayout(LimitSettingsActivity.this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(Ui.dp(LimitSettingsActivity.this, 12),
                        Ui.dp(LimitSettingsActivity.this, 12),
                        Ui.dp(LimitSettingsActivity.this, 12),
                        Ui.dp(LimitSettingsActivity.this, 12));
                row.setBackgroundColor(Color.WHITE);

                ImageView icon = new ImageView(LimitSettingsActivity.this);
                row.addView(icon, new LinearLayout.LayoutParams(
                        Ui.dp(LimitSettingsActivity.this, 48), Ui.dp(LimitSettingsActivity.this, 48)));

                LinearLayout column = new LinearLayout(LimitSettingsActivity.this);
                column.setOrientation(LinearLayout.VERTICAL);
                TextView title = Ui.text(LimitSettingsActivity.this, "", 16, Ui.TEXT, true);
                TextView detail = Ui.text(LimitSettingsActivity.this, "", 12, Ui.MUTED, false);
                column.addView(title);
                column.addView(detail, Ui.matchWrap(LimitSettingsActivity.this, 4));
                LinearLayout.LayoutParams columnParams = Ui.weighted(1);
                columnParams.leftMargin = Ui.dp(LimitSettingsActivity.this, 14);
                row.addView(column, columnParams);

                TextView state = Ui.badge(LimitSettingsActivity.this, "设置",
                        Color.rgb(245, 242, 247), Ui.MUTED);
                row.addView(state);
                holder = new Holder(icon, title, detail, state);
                row.setTag(holder);
                convertView = row;
            } else {
                holder = (Holder) convertView.getTag();
            }

            AppEntry entry = getItem(position);
            holder.icon.setImageDrawable(entry.icon);
            holder.title.setText(entry.label);
            Prefs.AppLimit limit = Prefs.findLimit(LimitSettingsActivity.this, entry.packageName);
            if (limit == null) {
                holder.detail.setText(entry.packageName);
                holder.state.setText("设置");
                holder.state.setTextColor(Ui.MUTED);
                holder.state.setBackgroundColor(Color.rgb(245, 242, 247));
            } else {
                long used = currentCycleUsage(entry.packageName);
                holder.detail.setText("本周期 " + UsageAccess.formatMinutes(used)
                        + " / " + limit.minutes + "分钟");
                LimitStatus status = LimitStatus.resolve(
                        true, used, limit.minutes, protectionReady());
                holder.state.setText(status.label);
                if (status == LimitStatus.PERMISSION_MISSING
                        || status == LimitStatus.USED_UP) {
                    holder.state.setTextColor(Ui.DANGER);
                    holder.state.setBackgroundColor(Color.rgb(255, 235, 235));
                } else {
                    holder.state.setTextColor(Ui.SUCCESS);
                    holder.state.setBackgroundColor(Color.rgb(232, 245, 233));
                }
            }
            return convertView;
        }
    }

    private void showResetTimePicker() {
        int current = Prefs.getResetMinuteOfDay(this);
        new TimePickerDialog(this, (view, hourOfDay, minute) ->
                confirmResetTime(hourOfDay * 60 + minute),
                current / 60, current % 60, true).show();
    }

    private void confirmResetTime(int selectedMinute) {
        if (selectedMinute == Prefs.getResetMinuteOfDay(this)) return;
        new AlertDialog.Builder(this)
                .setTitle("修改每日重置时间？")
                .setMessage("修改后将立即按新时间重新计算当前限额周期，"
                        + "部分应用可能解除封锁或立即达到限额。")
                .setPositiveButton("确认修改", (dialog, which) -> {
                    Prefs.setResetMinuteOfDay(this, selectedMinute);
                    long now = System.currentTimeMillis();
                    String cycleKey = LimitCycle.key(now, selectedMinute,
                            TimeZone.getDefault());
                    Prefs.retainBlockedCycle(this, cycleKey);
                    DevicePolicyHelper.reconcileDailyLimits(this);
                    ProtectionService.sync(this);
                    ProtectionService.requestImmediatePoll();
                    resetTimeButton.setText(resetTimeText());
                    adapter.notifyDataSetChanged();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private String resetTimeText() {
        int reset = Prefs.getResetMinuteOfDay(this);
        return String.format(Locale.getDefault(),
                "每日重置时间  %02d:%02d", reset / 60, reset % 60);
    }

    private long currentCycleUsage(String packageName) {
        long now = System.currentTimeMillis();
        long start = LimitCycle.startMillis(now,
                Prefs.getResetMinuteOfDay(this), TimeZone.getDefault());
        return UsageAccess.getForegroundMillis(this, packageName, start, now);
    }

    private boolean protectionReady() {
        return LimitProtectionHealth.isReady(UsageAccess.isGranted(this),
                AccessibilityAccess.currentState(this) == AccessibilityServiceHealth.State.RUNNING,
                Settings.canDrawOverlays(this));
    }

    private String missingProtectionText() {
        if (!UsageAccess.isGranted(this)) return "需要“使用情况访问”";
        AccessibilityServiceHealth.State state = AccessibilityAccess.currentState(this);
        if (state == AccessibilityServiceHealth.State.DISABLED) {
            return "需要开启“应用拦截服务”";
        }
        if (state == AccessibilityServiceHealth.State.DISCONNECTED) {
            return "“应用拦截服务”已开启但未运行，请关闭后重新开启";
        }
        if (!Settings.canDrawOverlays(this)) return "需要开启“显示在其他应用上层”";
        return "限额保护权限异常";
    }

    private void openMissingProtectionSetting() {
        Intent intent;
        if (!UsageAccess.isGranted(this)) {
            intent = new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS);
        } else if (AccessibilityAccess.currentState(this)
                != AccessibilityServiceHealth.State.RUNNING) {
            intent = new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS);
        } else if (!Settings.canDrawOverlays(this)) {
            intent = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    android.net.Uri.parse("package:" + getPackageName()));
        } else {
            return;
        }
        try {
            startActivity(intent);
        } catch (RuntimeException exception) {
            startActivity(new Intent(Settings.ACTION_SETTINGS));
        }
    }

    private static final class Holder {
        final ImageView icon;
        final TextView title;
        final TextView detail;
        final TextView state;

        Holder(ImageView icon, TextView title, TextView detail, TextView state) {
            this.icon = icon;
            this.title = title;
            this.detail = detail;
            this.state = state;
        }
    }
}
