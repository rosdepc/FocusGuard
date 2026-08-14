package com.focusguard.app;

final class GuardRuntimePolicy {
    private GuardRuntimePolicy() {}

    static boolean shouldRun(boolean sessionActive, int limitCount) {
        return sessionActive || limitCount > 0;
    }

    static boolean shouldExcludeTaskFromRecents(boolean sessionActive) {
        return sessionActive;
    }
}
