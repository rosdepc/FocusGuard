package com.focusguard.app;

public final class ProtectionRuntimeTest {
    private static int checks;

    public static void main(String[] args) {
        protectionRunsOnlyWhenThereIsWork();
        activeFocusSessionHidesItsTask();
        foregroundTrackerSurvivesActivityHandoffs();
        foregroundTrackerFallsBackToAnotherActivePackage();
        System.out.println("ProtectionRuntimeTest: " + checks + " checks passed");
    }

    private static void protectionRunsOnlyWhenThereIsWork() {
        check(!GuardRuntimePolicy.shouldRun(false, 0),
                "idle app must not keep a foreground service running");
        check(GuardRuntimePolicy.shouldRun(true, 0),
                "an active focus session must keep protection running");
        check(GuardRuntimePolicy.shouldRun(false, 1),
                "a configured daily limit must keep protection running");
    }

    private static void activeFocusSessionHidesItsTask() {
        check(GuardRuntimePolicy.shouldExcludeTaskFromRecents(true),
                "an active session must be absent from Recents");
        check(!GuardRuntimePolicy.shouldExcludeTaskFromRecents(false),
                "the dashboard may appear in Recents when no session is active");
    }

    private static void foregroundTrackerSurvivesActivityHandoffs() {
        ForegroundAppTracker tracker = new ForegroundAppTracker();
        tracker.apply(point(100, ForegroundAppTracker.RESUMED, "video.app", "Player"));
        tracker.apply(point(110, ForegroundAppTracker.RESUMED, "video.app", "Comments"));
        tracker.apply(point(120, ForegroundAppTracker.PAUSED, "video.app", "Player"));

        check("video.app".equals(tracker.currentPackage()),
                "pausing the old activity must not lose the package still in front");
    }

    private static void foregroundTrackerFallsBackToAnotherActivePackage() {
        ForegroundAppTracker tracker = new ForegroundAppTracker();
        tracker.apply(point(100, ForegroundAppTracker.RESUMED, "launcher", "Home"));
        tracker.apply(point(110, ForegroundAppTracker.RESUMED, "video.app", "Player"));
        check("video.app".equals(tracker.currentPackage()),
                "the most recently resumed active package must be foreground");

        tracker.apply(point(120, ForegroundAppTracker.PAUSED, "video.app", "Player"));
        check("launcher".equals(tracker.currentPackage()),
                "when the top package pauses, another active package must be restored");

        tracker.apply(point(130, ForegroundAppTracker.PAUSED, "launcher", "Home"));
        check(tracker.currentPackage() == null,
                "no package is foreground after every activity pauses");
    }

    private static ForegroundAppTracker.EventPoint point(
            long time, int type, String packageName, String token) {
        return new ForegroundAppTracker.EventPoint(time, type, packageName, token);
    }

    private static void check(boolean condition, String message) {
        checks++;
        if (!condition) throw new AssertionError(message);
    }
}
