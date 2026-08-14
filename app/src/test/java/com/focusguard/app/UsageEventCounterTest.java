package com.focusguard.app;

import java.util.Arrays;
import java.util.Collections;

public final class UsageEventCounterTest {
    private static int checks;

    public static void main(String[] args) {
        countsAnOngoingForegroundInterval();
        countsACompletedForegroundInterval();
        keepsCountingAcrossOverlappingActivityHandoff();
        clipsAnIntervalThatStartedBeforeReset();
        ignoresCompletedIntervalsBeforeReset();
        ignoresPauseWithoutResume();
        duplicateResumeDoesNotRestartTheInterval();
        System.out.println("UsageEventCounterTest: " + checks + " checks passed");
    }

    private static void countsAnOngoingForegroundInterval() {
        long actual = UsageEventCounter.countSince(
                Collections.singletonList(resume(10_000L, "calendar#1")),
                0L, 130_000L);
        check(actual == 120_000L, "ongoing interval should include time through now");
    }

    private static void countsACompletedForegroundInterval() {
        long actual = UsageEventCounter.countSince(Arrays.asList(
                resume(10_000L, "calendar#1"),
                pause(70_000L, "calendar#1")), 0L, 130_000L);
        check(actual == 60_000L, "completed interval should stop at pause");
    }

    private static void keepsCountingAcrossOverlappingActivityHandoff() {
        long actual = UsageEventCounter.countSince(Arrays.asList(
                resume(10_000L, "calendar#1"),
                resume(50_000L, "calendar#2"),
                pause(51_000L, "calendar#1")), 0L, 130_000L);
        check(actual == 120_000L, "activity handoff must not close the package interval");
    }

    private static void clipsAnIntervalThatStartedBeforeReset() {
        long actual = UsageEventCounter.countSince(Arrays.asList(
                resume(10_000L, "calendar#1"),
                pause(80_000L, "calendar#1")), 50_000L, 100_000L);
        check(actual == 30_000L, "time before the requested reset must be excluded");
    }

    private static void ignoresCompletedIntervalsBeforeReset() {
        long actual = UsageEventCounter.countSince(Arrays.asList(
                resume(10_000L, "calendar#1"),
                pause(40_000L, "calendar#1")), 50_000L, 100_000L);
        check(actual == 0L, "a completed pre-cycle interval must not count");
    }

    private static void ignoresPauseWithoutResume() {
        long actual = UsageEventCounter.countSince(
                Collections.singletonList(pause(80_000L, "calendar#1")),
                50_000L, 100_000L);
        check(actual == 0L, "orphan pause must not invent foreground time");
    }

    private static void duplicateResumeDoesNotRestartTheInterval() {
        long actual = UsageEventCounter.countSince(Arrays.asList(
                resume(10_000L, "calendar#1"),
                resume(40_000L, "calendar#1"),
                pause(70_000L, "calendar#1")), 0L, 100_000L);
        check(actual == 60_000L, "duplicate resume must keep the original start time");
    }

    private static UsageEventCounter.EventPoint resume(long timestamp, String token) {
        return new UsageEventCounter.EventPoint(timestamp, UsageEventCounter.RESUMED, token);
    }

    private static UsageEventCounter.EventPoint pause(long timestamp, String token) {
        return new UsageEventCounter.EventPoint(timestamp, UsageEventCounter.PAUSED, token);
    }

    private static void check(boolean condition, String message) {
        checks++;
        if (!condition) throw new AssertionError(message);
    }
}
