package com.focusguard.app;

enum LimitStatus {
    NOT_CONFIGURED("未设置"),
    PROTECTING("保护中"),
    USED_UP("今日已用完"),
    PERMISSION_MISSING("权限失效");

    final String label;

    LimitStatus(String label) {
        this.label = label;
    }

    static LimitStatus resolve(boolean configured, long usedMillis,
                               int limitMinutes, boolean protectionReady) {
        if (!configured) return NOT_CONFIGURED;
        if (!protectionReady) return PERMISSION_MISSING;
        return PolicyRules.isDailyLimitReached(usedMillis, limitMinutes)
                ? USED_UP : PROTECTING;
    }
}
