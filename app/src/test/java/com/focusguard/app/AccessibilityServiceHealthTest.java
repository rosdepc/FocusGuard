package com.focusguard.app;

public final class AccessibilityServiceHealthTest {
    private static int checks;

    public static void main(String[] args) {
        mapsPersistedAndLiveSignals();
        runningIsTheOnlyActionFreeState();
        System.out.println("AccessibilityServiceHealthTest: " + checks + " checks passed");
    }

    private static void mapsPersistedAndLiveSignals() {
        check(AccessibilityServiceHealth.evaluate(false, false)
                        == AccessibilityServiceHealth.State.DISABLED,
                "off and disconnected must be disabled");
        check(AccessibilityServiceHealth.evaluate(true, false)
                        == AccessibilityServiceHealth.State.DISCONNECTED,
                "enabled without a live binding must be disconnected");
        check(AccessibilityServiceHealth.evaluate(true, true)
                        == AccessibilityServiceHealth.State.RUNNING,
                "enabled and connected must be running");
        check(AccessibilityServiceHealth.evaluate(false, true)
                        == AccessibilityServiceHealth.State.RUNNING,
                "a live binding must win over a stale settings snapshot");
    }

    private static void runningIsTheOnlyActionFreeState() {
        check(AccessibilityServiceHealth.State.DISABLED.needsUserAction(),
                "disabled state needs user action");
        check(AccessibilityServiceHealth.State.DISCONNECTED.needsUserAction(),
                "disconnected state needs user action");
        check(!AccessibilityServiceHealth.State.RUNNING.needsUserAction(),
                "running state needs no user action");
    }

    private static void check(boolean condition, String message) {
        checks++;
        if (!condition) throw new AssertionError(message);
    }
}
