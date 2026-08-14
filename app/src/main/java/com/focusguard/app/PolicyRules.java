package com.focusguard.app;

final class PolicyRules {
    static final int MONTHLY_UNLOCK_LIMIT = 3;
    static final int MIN_DAILY_LIMIT_MINUTES = 1;
    static final int MAX_DAILY_LIMIT_MINUTES = 1440;

    private PolicyRules() {}

    static boolean canConsumeEarlyUnlock(int used) {
        return used >= 0 && used < MONTHLY_UNLOCK_LIMIT;
    }

    static boolean isDailyLimitReached(long usedMillis, int limitMinutes) {
        if (limitMinutes < MIN_DAILY_LIMIT_MINUTES
                || limitMinutes > MAX_DAILY_LIMIT_MINUTES) return false;
        return Math.max(0L, usedMillis) >= limitMinutes * 60_000L;
    }

    static int clampDailyLimit(int minutes) {
        return Math.max(MIN_DAILY_LIMIT_MINUTES,
                Math.min(MAX_DAILY_LIMIT_MINUTES, minutes));
    }
}
