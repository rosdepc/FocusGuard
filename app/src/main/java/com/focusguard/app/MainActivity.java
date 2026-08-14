package com.focusguard.app;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.NumberPicker;
import android.widget.ScrollView;
import android.widget.Space;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;

public class MainActivity extends android.app.Activity {
    private static final long ACCESSIBILITY_RECHECK_DELAY_MILLIS = 1_000L;

    private LinearLayout root;
    private int selectedMinutes = 25;
    private EditText taskInput;
    private TextView durationLabel;
    private String taskDraft = "";
    private final Handler accessibilityStatusHandler = new Handler(Looper.getMainLooper());
    private final Runnable accessibilityStatusRefresh = () -> {
        if (!isFinishing() && !isDestroyed()) render();
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(Ui.SURFACE);
        getWindow().setNavigationBarColor(Ui.SURFACE);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(Ui.SURFACE);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(Ui.dp(this, 20), Ui.dp(this, 24), Ui.dp(this, 20), Ui.dp(this, 36));
        scroll.addView(root, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(scroll);
    }

    @Override
    protected void onResume() {
        super.onResume();
        ProtectionService.sync(this);
        if (Prefs.isSessionActive(this)) {
            Intent intent = new Intent(this, FocusSessionActivity.class);
            startActivity(intent);
            return;
        }
        TaskVisibility.setExcludedFromRecents(this, false);
        render();
        accessibilityStatusHandler.removeCallbacks(accessibilityStatusRefresh);
        if (AccessibilityAccess.currentState(this)
                == AccessibilityServiceHealth.State.DISCONNECTED) {
            accessibilityStatusHandler.postDelayed(
                    accessibilityStatusRefresh, ACCESSIBILITY_RECHECK_DELAY_MILLIS);
        }
        DevicePolicyHelper.ensureOwnerPolicies(this);
        DevicePolicyHelper.reconcileDailyLimits(this);
    }

    @Override
    protected void onPause() {
        accessibilityStatusHandler.removeCallbacks(accessibilityStatusRefresh);
        super.onPause();
    }

    private void render() {
        if (taskInput != null) taskDraft = taskInput.getText().toString();
        root.removeAllViews();

        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = Ui.text(this, "专注度卫士", 30, Ui.TEXT, true);
        titleRow.addView(title, Ui.weighted(1));
        TextView badge = Ui.badge(this,
                DevicePolicyHelper.isDeviceOwner(this) ? "严格模式" : "本机模式",
                DevicePolicyHelper.isDeviceOwner(this) ? Ui.BRAND_SOFT : Color.rgb(232, 245, 233),
                DevicePolicyHelper.isDeviceOwner(this) ? Ui.BRAND_DARK : Ui.SUCCESS);
        titleRow.addView(badge);
        root.addView(titleRow);

        TextView subtitle = Ui.text(this, "把注意力留给真正重要的事。", 15, Ui.MUTED, false);
        root.addView(subtitle, Ui.matchWrap(this, 6));

        root.addView(buildStartCard(), Ui.matchWrap(this, 24));
        root.addView(buildLimitCard(), Ui.matchWrap(this, 16));
        root.addView(buildPermissionCard(), Ui.matchWrap(this, 16));
        root.addView(buildBoundaryCard(), Ui.matchWrap(this, 16));
    }

    private View buildStartCard() {
        LinearLayout card = Ui.card(this);
        card.addView(Ui.badge(this, "深度专注", Ui.BRAND_SOFT, Ui.BRAND_DARK),
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView heading = Ui.text(this, "开始一次锁机", 23, Ui.TEXT, true);
        card.addView(heading, Ui.matchWrap(this, 16));
        TextView note = Ui.text(this,
                "锁机期间离开应用会被自动带回。每月仅有 3 次提前结束机会。",
                14, Ui.MUTED, false);
        card.addView(note, Ui.matchWrap(this, 6));

        taskInput = new EditText(this);
        taskInput.setHint("这次要完成什么？（可选）");
        taskInput.setSingleLine(true);
        taskInput.setText(taskDraft);
        taskInput.setTextSize(16);
        taskInput.setTextColor(Ui.TEXT);
        taskInput.setHintTextColor(Color.rgb(121, 116, 126));
        taskInput.setBackgroundTintList(ColorStateList.valueOf(Ui.BRAND));
        card.addView(taskInput, Ui.matchWrap(this, 16));

        durationLabel = Ui.text(this, durationText(), 38, Ui.BRAND_DARK, true);
        durationLabel.setGravity(Gravity.CENTER);
        card.addView(durationLabel, Ui.matchWrap(this, 18));

        HorizontalScrollView durationScroll = new HorizontalScrollView(this);
        durationScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout choices = new LinearLayout(this);
        choices.setOrientation(LinearLayout.HORIZONTAL);
        int[] values = {25, 45, 60, 90};
        for (int value : values) {
            Button chip = Ui.button(this, value + " 分钟",
                    value == selectedMinutes ? Ui.BRAND_SOFT : Color.rgb(245, 242, 247),
                    value == selectedMinutes ? Ui.BRAND_DARK : Ui.TEXT);
            chip.setMinWidth(Ui.dp(this, 92));
            chip.setOnClickListener(v -> {
                selectedMinutes = value;
                render();
            });
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            params.rightMargin = Ui.dp(this, 8);
            choices.addView(chip, params);
        }
        Button custom = Ui.button(this, "自定义", Color.rgb(245, 242, 247), Ui.TEXT);
        custom.setMinWidth(Ui.dp(this, 92));
        custom.setOnClickListener(v -> showDurationPicker());
        choices.addView(custom);
        durationScroll.addView(choices);
        card.addView(durationScroll, Ui.matchWrap(this, 12));

        int remaining = Prefs.getUnlocksRemaining(this);
        TextView quota = Ui.text(this,
                "本月中途解锁：剩余 " + remaining + " / " + Prefs.MONTHLY_EARLY_UNLOCK_LIMIT + " 次",
                14, remaining == 0 ? Ui.DANGER : Ui.MUTED, remaining == 0);
        card.addView(quota, Ui.matchWrap(this, 14));

        Button start = Ui.button(this, "开始锁机", Ui.BRAND, Color.WHITE);
        start.setOnClickListener(v -> requestStart());
        card.addView(start, Ui.matchWrap(this, 16));
        return card;
    }

    private View buildLimitCard() {
        LinearLayout card = Ui.card(this);
        LinearLayout headingRow = new LinearLayout(this);
        headingRow.setOrientation(LinearLayout.HORIZONTAL);
        headingRow.setGravity(Gravity.CENTER_VERTICAL);
        headingRow.addView(Ui.text(this, "应用每日限额", 22, Ui.TEXT, true), Ui.weighted(1));
        int count = Prefs.getLimits(this).size();
        headingRow.addView(Ui.badge(this, count + " 个应用", Color.rgb(232, 245, 233), Ui.SUCCESS));
        card.addView(headingRow);

        TextView note = Ui.text(this,
                "达到限额后立即拦截；每日 " + resetTimeText()
                        + " 统一重置，没有当期解锁入口。",
                14, Ui.MUTED, false);
        card.addView(note, Ui.matchWrap(this, 8));

        if (count > 0 && !limitProtectionReady()) {
            TextView warning = Ui.text(this, "限额保护权限不完整，请在下方完成必要授权。",
                    13, Ui.DANGER, true);
            card.addView(warning, Ui.matchWrap(this, 10));
        }

        Button manage = Ui.button(this, count == 0 ? "添加受限应用" : "管理限额",
                Color.rgb(245, 242, 247), Ui.BRAND_DARK);
        manage.setOnClickListener(v -> startActivity(new Intent(this, LimitSettingsActivity.class)));
        card.addView(manage, Ui.matchWrap(this, 14));
        return card;
    }

    private View buildPermissionCard() {
        LinearLayout card = Ui.card(this);
        card.addView(Ui.text(this, "必要授权", 22, Ui.TEXT, true));
        card.addView(Ui.text(this, "所有统计与规则只保存在本机。", 14, Ui.MUTED, false),
                Ui.matchWrap(this, 6));

        addPermissionRow(card, "使用情况访问", "统计各应用今日前台时长",
                UsageAccess.isGranted(this), v -> openUsageAccess());
        addAccessibilityPermissionRow(card);
        addPermissionRow(card, "显示在其他应用上层", "超限时显示全屏专注度卫士页面",
                Settings.canDrawOverlays(this), v -> openOverlayAccess());
        addPermissionRow(card, "系统级严格模式", "专用设备可启用锁定任务与应用暂停",
                DevicePolicyHelper.isDeviceOwner(this), v -> showOwnerInstructions());
        Button accessibilityHelp = Ui.button(this, "服务显示故障？查看开启步骤",
                Color.rgb(245, 242, 247), Ui.BRAND_DARK);
        accessibilityHelp.setOnClickListener(v -> showAccessibilityRepairHelp());
        card.addView(accessibilityHelp, Ui.matchWrap(this, 12));
        Button backgroundHelp = Ui.button(this, "自启动与后台保护设置",
                Color.rgb(245, 242, 247), Ui.BRAND_DARK);
        backgroundHelp.setOnClickListener(v -> showBackgroundProtectionHelp());
        card.addView(backgroundHelp, Ui.matchWrap(this, 10));
        return card;
    }

    private View buildBoundaryCard() {
        LinearLayout card = Ui.card(this);
        card.addView(Ui.text(this, "使用边界", 18, Ui.TEXT, true));
        TextView body = Ui.text(this,
                "普通模式依赖你保留使用情况、无障碍和悬浮窗授权。"
                        + "从最近任务上划删除本应用不会停止限额保护；"
                        + "系统强行停止、撤销权限、清除数据或卸载仍可使保护失效。"
                        + "系统级严格模式仅适用于全新或专用设备，不建议在主力手机上配置。",
                13, Ui.MUTED, false);
        card.addView(body, Ui.matchWrap(this, 8));
        return card;
    }

    private void addPermissionRow(LinearLayout parent, String title, String detail,
                                  boolean granted, View.OnClickListener listener) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout textColumn = new LinearLayout(this);
        textColumn.setOrientation(LinearLayout.VERTICAL);
        textColumn.addView(Ui.text(this, title, 16, Ui.TEXT, true));
        textColumn.addView(Ui.text(this, detail, 12, Ui.MUTED, false), Ui.matchWrap(this, 3));
        row.addView(textColumn, Ui.weighted(1));
        Button action = Ui.button(this, granted ? "已开启" : "去开启",
                granted ? Color.rgb(232, 245, 233) : Ui.BRAND_SOFT,
                granted ? Ui.SUCCESS : Ui.BRAND_DARK);
        action.setMinWidth(Ui.dp(this, 86));
        action.setEnabled(!granted || title.equals("系统级严格模式"));
        action.setOnClickListener(listener);
        row.addView(action);
        parent.addView(row, Ui.matchWrap(this, 18));
    }

    private void addAccessibilityPermissionRow(LinearLayout parent) {
        AccessibilityServiceHealth.State state = AccessibilityAccess.currentState(this);
        String status;
        String detail;
        String actionLabel;
        int background;
        int foreground;
        if (state == AccessibilityServiceHealth.State.RUNNING) {
            status = "已运行";
            detail = "识别前台应用并显示拦截页";
            actionLabel = "已运行";
            background = Color.rgb(232, 245, 233);
            foreground = Ui.SUCCESS;
        } else if (state == AccessibilityServiceHealth.State.DISCONNECTED) {
            status = "已开启但未运行";
            detail = "系统开关仍开启，请关闭后重新开启";
            actionLabel = "修复";
            background = Color.rgb(255, 235, 238);
            foreground = Ui.DANGER;
        } else {
            status = "未开启";
            detail = "开启后才能识别并拦截受限应用";
            actionLabel = "去开启";
            background = Ui.BRAND_SOFT;
            foreground = Ui.BRAND_DARK;
        }

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout textColumn = new LinearLayout(this);
        textColumn.setOrientation(LinearLayout.VERTICAL);
        textColumn.addView(Ui.text(this, "应用拦截服务", 16, Ui.TEXT, true));
        textColumn.addView(Ui.text(this, status + " · " + detail, 12, Ui.MUTED, false),
                Ui.matchWrap(this, 3));
        row.addView(textColumn, Ui.weighted(1));
        Button action = Ui.button(this, actionLabel, background, foreground);
        action.setMinWidth(Ui.dp(this, 86));
        action.setEnabled(state.needsUserAction());
        action.setOnClickListener(v -> {
            if (state == AccessibilityServiceHealth.State.DISABLED) {
                showAccessibilityDisclosure();
            } else if (state == AccessibilityServiceHealth.State.DISCONNECTED) {
                showAccessibilityRepairHelp();
            }
        });
        row.addView(action);
        parent.addView(row, Ui.matchWrap(this, 18));
    }

    private void requestStart() {
        if (selectedMinutes <= 0) return;
        AccessibilityServiceHealth.State state = AccessibilityAccess.currentState(this);
        if (state != AccessibilityServiceHealth.State.RUNNING
                && !DevicePolicyHelper.isDeviceOwner(this)) {
            new AlertDialog.Builder(this)
                    .setTitle("先开启应用拦截服务")
                    .setMessage(state == AccessibilityServiceHealth.State.DISCONNECTED
                            ? "应用拦截服务已开启但尚未运行，请关闭后重新开启。"
                            : "未开启时只能显示计时页，按 Home 键仍可离开。开启后，锁机期间会自动回到专注页。")
                    .setPositiveButton(state == AccessibilityServiceHealth.State.DISCONNECTED
                                    ? "修复" : "去开启",
                            (dialog, which) -> {
                                if (state == AccessibilityServiceHealth.State.DISCONNECTED) {
                                    showAccessibilityRepairHelp();
                                } else {
                                    showAccessibilityDisclosure();
                                }
                            })
                    .setNeutralButton("软锁体验", (dialog, which) -> beginSession())
                    .setNegativeButton("取消", null)
                    .show();
            return;
        }
        beginSession();
    }

    private void beginSession() {
        String label = taskInput == null ? "" : taskInput.getText().toString();
        Prefs.startSession(this, selectedMinutes * 60_000L, label);
        ProtectionService.sync(this);
        Intent intent = new Intent(this, FocusSessionActivity.class);
        startActivity(intent);
    }

    private void showDurationPicker() {
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.HORIZONTAL);
        content.setGravity(Gravity.CENTER);
        content.setPadding(Ui.dp(this, 24), Ui.dp(this, 12), Ui.dp(this, 24), 0);

        NumberPicker hours = new NumberPicker(this);
        hours.setMinValue(0);
        hours.setMaxValue(168);
        hours.setValue(selectedMinutes / 60);
        NumberPicker minutes = new NumberPicker(this);
        minutes.setMinValue(0);
        minutes.setMaxValue(59);
        minutes.setValue(selectedMinutes % 60);

        LinearLayout hourColumn = pickerColumn("小时", hours);
        LinearLayout minuteColumn = pickerColumn("分钟", minutes);
        content.addView(hourColumn, Ui.weighted(1));
        content.addView(minuteColumn, Ui.weighted(1));

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("自定义锁机时间")
                .setView(content)
                .setPositiveButton("确定", null)
                .setNegativeButton("取消", null)
                .create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> {
                    int value = hours.getValue() * 60 + minutes.getValue();
                    if (value < 1) {
                        Toast.makeText(this, "锁机时间至少 1 分钟", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    selectedMinutes = value;
                    dialog.dismiss();
                    render();
                }));
        dialog.show();
    }

    private LinearLayout pickerColumn(String label, NumberPicker picker) {
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setGravity(Gravity.CENTER_HORIZONTAL);
        column.addView(picker);
        TextView caption = Ui.text(this, label, 13, Ui.MUTED, false);
        caption.setGravity(Gravity.CENTER);
        column.addView(caption);
        return column;
    }

    private String durationText() {
        int hours = selectedMinutes / 60;
        int minutes = selectedMinutes % 60;
        if (hours == 0) return minutes + " 分钟";
        if (minutes == 0) return hours + " 小时";
        return hours + " 小时 " + minutes + " 分钟";
    }

    private void openUsageAccess() {
        try {
            Intent intent = new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS);
            startActivity(intent);
        } catch (RuntimeException exception) {
            startActivity(new Intent(Settings.ACTION_SETTINGS));
        }
    }

    private void openOverlayAccess() {
        try {
            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName())));
        } catch (RuntimeException exception) {
            startActivity(new Intent(Settings.ACTION_SETTINGS));
        }
    }

    private void showBackgroundProtectionHelp() {
        new AlertDialog.Builder(this)
                .setTitle("保持限额保护运行")
                .setMessage("专注度卫士已经使用前台保护服务，正常从最近任务上划删除不会停止限额。\n\n"
                        + "部分手机还需要在系统应用管理中允许：\n"
                        + "• 自启动或关联启动\n"
                        + "• 后台运行\n"
                        + "• 电池使用设为“不限制”\n\n"
                        + "这些选项由手机厂商管理，专注度卫士无法可靠读取其开关状态。")
                .setPositiveButton("打开应用信息", (dialog, which) ->
                        startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.parse("package:" + getPackageName()))))
                .setNegativeButton("关闭", null)
                .show();
    }

    private boolean limitProtectionReady() {
        return LimitProtectionHealth.isReady(UsageAccess.isGranted(this),
                AccessibilityAccess.currentState(this) == AccessibilityServiceHealth.State.RUNNING,
                Settings.canDrawOverlays(this));
    }

    private String resetTimeText() {
        int reset = Prefs.getResetMinuteOfDay(this);
        return String.format(Locale.getDefault(), "%02d:%02d", reset / 60, reset % 60);
    }

    private void showAccessibilityRepairHelp() {
        new AlertDialog.Builder(this)
                .setTitle("应用拦截服务无法运行？")
                .setMessage("如果这是手动安装的 APK，Android 13 及以上版本可能先限制无障碍授权。\n\n"
                        + "请依次操作：\n"
                        + "1. 打开本应用的“应用信息”；\n"
                        + "2. 点击右上角菜单，选择“允许受限设置”；\n"
                        + "3. 返回“无障碍”设置，重新开启“专注度卫士 · 应用拦截服务”。\n\n"
                        + "不同品牌的菜单名称可能略有差异。")
                .setPositiveButton("打开应用信息", (dialog, which) -> {
                    Intent details = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse("package:" + getPackageName()));
                    startActivity(details);
                })
                .setNegativeButton("稍后", null)
                .show();
    }

    private void showAccessibilityDisclosure() {
        new AlertDialog.Builder(this)
                .setTitle("应用拦截服务说明")
                .setMessage("专注度卫士会识别当前打开的是哪个应用，用于在锁机期间带回专注页，或在每日限额用完时显示拦截页。"
                        + "\n\n不会读取页面文字、输入内容或通知，也不会上传应用使用记录。你可以随时在系统设置中关闭。")
                .setPositiveButton("同意并去开启", (dialog, which) -> {
                    try {
                        startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                    } catch (RuntimeException exception) {
                        startActivity(new Intent(Settings.ACTION_SETTINGS));
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void showOwnerInstructions() {
        String command = "adb shell dpm set-device-owner com.focusguard.app/.FocusDeviceAdminReceiver";
        new AlertDialog.Builder(this)
                .setTitle(DevicePolicyHelper.isDeviceOwner(this) ? "严格模式已开启" : "系统级严格模式")
                .setMessage((DevicePolicyHelper.isDeviceOwner(this)
                        ? "当前设备已由专注度卫士管理。锁机将使用系统锁定任务，超额应用会被系统暂停。"
                        : "仅在全新模拟器或已恢复出厂、未添加账号的专用设备上使用。安装调试版后，通过电脑执行：\n\n" + command)
                        + "\n\n设备所有者配置可能需要恢复出厂才能撤销，请勿在主力手机上尝试。")
                .setPositiveButton(DevicePolicyHelper.isDeviceOwner(this) ? "知道了" : "复制命令", (dialog, which) -> {
                    if (!DevicePolicyHelper.isDeviceOwner(this)) {
                        ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                        if (clipboard != null) {
                            clipboard.setPrimaryClip(ClipData.newPlainText("adb command", command));
                            Toast.makeText(this, "命令已复制", Toast.LENGTH_SHORT).show();
                        }
                    }
                })
                .setNegativeButton("关闭", null)
                .show();
    }

}
