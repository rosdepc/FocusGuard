package com.focusguard.app;

import android.app.Activity;
import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ResolveInfo;
import android.net.Uri;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TimeZone;

final class DevicePolicyHelper {
    private DevicePolicyHelper() {}

    static ComponentName admin(Context context) {
        return new ComponentName(context, FocusDeviceAdminReceiver.class);
    }

    static boolean isDeviceOwner(Context context) {
        DevicePolicyManager manager = manager(context);
        return manager != null && manager.isDeviceOwnerApp(context.getPackageName());
    }

    static void ensureOwnerPolicies(Context context) {
        if (!isDeviceOwner(context)) return;
        DevicePolicyManager manager = manager(context);
        if (manager == null) return;
        try {
            List<String> allowed = new ArrayList<>();
            allowed.add(context.getPackageName());
            Intent dial = new Intent(Intent.ACTION_DIAL, Uri.parse("tel:"));
            ResolveInfo dialer = context.getPackageManager().resolveActivity(dial, 0);
            if (dialer != null && dialer.activityInfo != null) {
                String dialerPackage = dialer.activityInfo.packageName;
                if (!allowed.contains(dialerPackage)) allowed.add(dialerPackage);
            }
            manager.setLockTaskPackages(admin(context), allowed.toArray(new String[0]));
        } catch (RuntimeException ignored) {
            // OEM policy implementations can reject optional packages.
        }
    }

    static void enterLockTask(Activity activity) {
        if (!isDeviceOwner(activity)) return;
        ensureOwnerPolicies(activity);
        try {
            activity.startLockTask();
        } catch (RuntimeException ignored) {
            // Accessibility enforcement remains the fallback.
        }
    }

    static void exitLockTask(Activity activity) {
        if (!isDeviceOwner(activity)) return;
        try {
            activity.stopLockTask();
        } catch (RuntimeException ignored) {
        }
    }

    static void setPackageSuspended(Context context, String packageName, boolean suspended) {
        if (!isDeviceOwner(context) || packageName == null
                || isSafetyExempt(context, packageName)) return;
        DevicePolicyManager manager = manager(context);
        if (manager == null) return;
        try {
            if (manager.isPackageSuspended(admin(context), packageName) != suspended) {
                manager.setPackagesSuspended(admin(context), new String[]{packageName}, suspended);
            }
        } catch (android.content.pm.PackageManager.NameNotFoundException | RuntimeException ignored) {
            // Some protected/system packages cannot be suspended.
        }
    }

    static void reconcileDailyLimits(Context context) {
        if (!isDeviceOwner(context) || !UsageAccess.isGranted(context)) return;
        long now = System.currentTimeMillis();
        long periodStart = LimitCycle.startMillis(now,
                Prefs.getResetMinuteOfDay(context), TimeZone.getDefault());
        for (Prefs.AppLimit limit : Prefs.getLimits(context)) {
            long used = UsageAccess.getForegroundMillis(
                    context, limit.packageName, periodStart, now);
            setPackageSuspended(context, limit.packageName,
                    PolicyRules.isDailyLimitReached(used, limit.minutes));
        }
    }

    static boolean isSafetyExempt(Context context, String packageName) {
        if (packageName == null || packageName.equals(context.getPackageName())) return true;
        Set<String> fixed = new HashSet<>(Arrays.asList(
                "com.android.systemui",
                "com.android.settings",
                "com.android.permissioncontroller",
                "com.google.android.permissioncontroller",
                "com.android.server.telecom",
                "com.android.phone"
        ));
        if (fixed.contains(packageName)) return true;

        Intent home = new Intent(Intent.ACTION_MAIN);
        home.addCategory(Intent.CATEGORY_HOME);
        ResolveInfo homeInfo = context.getPackageManager().resolveActivity(home, 0);
        if (homeInfo != null && homeInfo.activityInfo != null
                && packageName.equals(homeInfo.activityInfo.packageName)) return true;

        return isDefaultDialer(context, packageName);
    }

    static boolean isFocusExempt(Context context, String packageName) {
        if (packageName == null || packageName.equals(context.getPackageName())) return true;
        Set<String> emergencyPackages = new HashSet<>(Arrays.asList(
                "com.android.systemui",
                "com.android.dialer",
                "com.google.android.dialer",
                "com.android.server.telecom",
                "com.samsung.android.dialer",
                "com.huawei.contacts",
                "com.android.phone"
        ));
        return emergencyPackages.contains(packageName)
                || isDefaultDialer(context, packageName);
    }

    static boolean isDefaultDialer(Context context, String packageName) {
        if (packageName == null) return false;
        Intent dial = new Intent(Intent.ACTION_DIAL, Uri.parse("tel:"));
        ResolveInfo dialInfo = context.getPackageManager().resolveActivity(dial, 0);
        return dialInfo != null && dialInfo.activityInfo != null
                && packageName.equals(dialInfo.activityInfo.packageName);
    }

    private static DevicePolicyManager manager(Context context) {
        return (DevicePolicyManager) context.getSystemService(Context.DEVICE_POLICY_SERVICE);
    }
}
