package com.focusguard.app;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

public final class LimitInterceptionPolicyTest {
    private static int checks;

    public static void main(String[] args) {
        showsForBlockedForegroundPackage();
        hidesWhenUserMovesToAnotherApp();
        keepsOneOverlayForSameBlockedPackage();
        keepsHiddenWhenProtectionIsUnavailable();
        hidesExistingOverlayWhenProtectionBecomesUnavailable();
        keepsCurrentOverlayDuringUnknownTransition();
        showsTheNewBlockedPackageAfterSwitching();
        System.out.println("LimitInterceptionPolicyTest: " + checks + " checks passed");
    }

    private static void showsForBlockedForegroundPackage() {
        check(decide("com.target", null, set("com.target"), true)
                        == LimitInterceptionPolicy.Action.SHOW,
                "a blocked foreground package must show the overlay");
    }

    private static void hidesWhenUserMovesToAnotherApp() {
        check(decide("com.other", "com.target", set("com.target"), true)
                        == LimitInterceptionPolicy.Action.HIDE,
                "moving to an unblocked app must remove the overlay");
    }

    private static void keepsOneOverlayForSameBlockedPackage() {
        check(decide("com.target", "com.target", set("com.target"), true)
                        == LimitInterceptionPolicy.Action.KEEP,
                "the same blocked package must not stack another overlay");
    }

    private static void keepsHiddenWhenProtectionIsUnavailable() {
        check(decide("com.target", null, set("com.target"), false)
                        == LimitInterceptionPolicy.Action.KEEP,
                "missing permissions must not claim a successful new block");
    }

    private static void hidesExistingOverlayWhenProtectionBecomesUnavailable() {
        check(decide("com.target", "com.target", set("com.target"), false)
                        == LimitInterceptionPolicy.Action.HIDE,
                "an overlay must be removed when its protection permissions are lost");
    }

    private static void keepsCurrentOverlayDuringUnknownTransition() {
        check(decide(null, "com.target", set("com.target"), true)
                        == LimitInterceptionPolicy.Action.KEEP,
                "an unknown transient foreground must not flash-hide the overlay");
    }

    private static void showsTheNewBlockedPackageAfterSwitching() {
        check(decide("com.second", "com.target", set("com.target", "com.second"), true)
                        == LimitInterceptionPolicy.Action.SHOW,
                "switching between blocked apps must update the overlay content");
    }

    private static LimitInterceptionPolicy.Action decide(
            String foreground, String shown, Set<String> blocked, boolean ready) {
        return LimitInterceptionPolicy.decide(foreground, shown, blocked, ready);
    }

    private static Set<String> set(String... values) {
        if (values.length == 0) return Collections.emptySet();
        return new HashSet<>(Arrays.asList(values));
    }

    private static void check(boolean condition, String message) {
        checks++;
        if (!condition) throw new AssertionError(message);
    }
}
