package com.focusguard.app;

public final class LimitProtectionHealthTest {
    private static int checks;

    public static void main(String[] args) {
        allPermissionsAreRequired();
        readyStateUsesRunningNotification();
        missingStateUsesRepairNotification();
        System.out.println("LimitProtectionHealthTest: " + checks + " checks passed");
    }

    private static void allPermissionsAreRequired() {
        check(LimitProtectionHealth.isReady(true, true, true),
                "all three protection permissions must be ready");
        check(!LimitProtectionHealth.isReady(false, true, true),
                "usage access is required");
        check(!LimitProtectionHealth.isReady(true, false, true),
                "accessibility connection is required");
        check(!LimitProtectionHealth.isReady(true, true, false),
                "overlay permission is required");
    }

    private static void readyStateUsesRunningNotification() {
        check("应用限额保护运行中".equals(LimitProtectionHealth.notificationText(true)),
                "healthy protection must report that limits are running");
    }

    private static void missingStateUsesRepairNotification() {
        check("保护权限失效，点击修复".equals(LimitProtectionHealth.notificationText(false)),
                "missing protection permissions must request repair");
    }

    private static void check(boolean condition, String message) {
        checks++;
        if (!condition) throw new AssertionError(message);
    }
}
