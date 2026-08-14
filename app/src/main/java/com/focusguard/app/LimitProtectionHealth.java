package com.focusguard.app;

final class LimitProtectionHealth {
    private LimitProtectionHealth() {}

    static boolean isReady(boolean usageAccess, boolean accessibility,
                           boolean overlayPermission) {
        return usageAccess && accessibility && overlayPermission;
    }

    static String notificationText(boolean ready) {
        return ready ? "应用限额保护运行中" : "保护权限失效，点击修复";
    }
}
