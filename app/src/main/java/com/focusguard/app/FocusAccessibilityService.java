package com.focusguard.app;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.accessibility.AccessibilityEvent;

public class FocusAccessibilityService extends AccessibilityService {
    private static final String TAG = "FocusGuardAccessibility";
    private static volatile FocusAccessibilityService connectedService;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private long lastActivityLaunchAt;

    static boolean requestFocusScreen() {
        FocusAccessibilityService service = connectedService;
        if (service == null) return false;
        service.handler.post(service::launchFocusScreen);
        return true;
    }

    static boolean requestBlockScreen(Prefs.AppLimit limit) {
        FocusAccessibilityService service = connectedService;
        if (service == null || limit == null) return false;
        service.handler.post(() -> service.launchBlockScreen(limit));
        return true;
    }

    static boolean isConnected() {
        return connectedService != null;
    }

    static boolean goHome() {
        FocusAccessibilityService service = connectedService;
        return service != null && service.performGlobalAction(GLOBAL_ACTION_HOME);
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        connectedService = this;
        try {
            DevicePolicyHelper.ensureOwnerPolicies(this);
            ProtectionService.sync(this);
        } catch (RuntimeException exception) {
            Log.e(TAG, "Unable to initialize accessibility enforcement", exception);
        }
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        try {
            if (event == null || event.getPackageName() == null) return;
            String packageName = event.getPackageName().toString();
            ProtectionService.noteForegroundPackage(packageName);
            if (Prefs.isSessionActive(this)
                    && !DevicePolicyHelper.isFocusExempt(this, packageName)) {
                launchFocusScreen();
            }
        } catch (RuntimeException exception) {
            Log.e(TAG, "Accessibility event enforcement failed", exception);
        }
    }

    @Override
    public void onInterrupt() {
        // No spoken/haptic feedback to interrupt.
    }

    @Override
    public void onDestroy() {
        if (connectedService == this) connectedService = null;
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    private void launchFocusScreen() {
        if (!canLaunch()) return;
        Intent intent = new Intent(this, FocusSessionActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_CLEAR_TOP
                | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        try {
            startActivity(intent);
            lastActivityLaunchAt = System.currentTimeMillis();
        } catch (RuntimeException exception) {
            Log.e(TAG, "Unable to launch focus screen", exception);
        }
    }

    private void launchBlockScreen(Prefs.AppLimit limit) {
        if (!canLaunch()) return;
        Intent intent = new Intent(this, BlockActivity.class);
        intent.putExtra(BlockActivity.EXTRA_PACKAGE, limit.packageName);
        intent.putExtra(BlockActivity.EXTRA_LABEL, limit.label);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_CLEAR_TOP
                | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        try {
            startActivity(intent);
            lastActivityLaunchAt = System.currentTimeMillis();
        } catch (RuntimeException exception) {
            Log.e(TAG, "Unable to launch block screen", exception);
        }
    }

    private boolean canLaunch() {
        return System.currentTimeMillis() - lastActivityLaunchAt >= 1_200L;
    }
}
