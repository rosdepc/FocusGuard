package com.focusguard.app;

public final class LimitStatusTest {
    private static int checks;

    public static void main(String[] args) {
        noLimitIsNotConfigured();
        missingProtectionTakesPrecedence();
        configuredLimitIsProtectingBeforeThreshold();
        reachedLimitIsUsedUp();
        System.out.println("LimitStatusTest: " + checks + " checks passed");
    }

    private static void noLimitIsNotConfigured() {
        check(LimitStatus.resolve(false, 0L, 0, false) == LimitStatus.NOT_CONFIGURED,
                "an app without a limit must show 未设置");
    }

    private static void missingProtectionTakesPrecedence() {
        check(LimitStatus.resolve(true, 60_000L, 1, false)
                        == LimitStatus.PERMISSION_MISSING,
                "a configured app must report missing protection before claiming a block");
    }

    private static void configuredLimitIsProtectingBeforeThreshold() {
        check(LimitStatus.resolve(true, 59_999L, 1, true) == LimitStatus.PROTECTING,
                "usage below the limit must show 保护中");
    }

    private static void reachedLimitIsUsedUp() {
        check(LimitStatus.resolve(true, 60_000L, 1, true) == LimitStatus.USED_UP,
                "usage at the exact threshold must show 今日已用完");
    }

    private static void check(boolean condition, String message) {
        checks++;
        if (!condition) throw new AssertionError(message);
    }
}
