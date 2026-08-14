package com.focusguard.app;

import java.time.ZonedDateTime;
import java.util.TimeZone;

public final class LimitCycleTest {
    private static int checks;
    private static final TimeZone SHANGHAI = TimeZone.getTimeZone("Asia/Shanghai");

    public static void main(String[] args) {
        beforeResetBelongsToPreviousCycle();
        exactResetStartsNewCycle();
        afterResetBelongsToCurrentCycle();
        nextResetUsesNextLocalDay();
        keyChangesWithResetTime();
        keyChangesWithTimeZone();
        resetMinuteIsClampedToOneDay();
        System.out.println("LimitCycleTest: " + checks + " checks passed");
    }

    private static void beforeResetBelongsToPreviousCycle() {
        long now = millis("2026-08-14T03:59:59+08:00[Asia/Shanghai]");
        check(LimitCycle.startMillis(now, 240, SHANGHAI)
                        == millis("2026-08-13T04:00:00+08:00[Asia/Shanghai]"),
                "time before reset must remain in the previous limit cycle");
    }

    private static void exactResetStartsNewCycle() {
        long now = millis("2026-08-14T04:00:00+08:00[Asia/Shanghai]");
        check(LimitCycle.startMillis(now, 240, SHANGHAI) == now,
                "the exact reset instant must start a new limit cycle");
    }

    private static void afterResetBelongsToCurrentCycle() {
        long now = millis("2026-08-14T21:30:00+08:00[Asia/Shanghai]");
        check(LimitCycle.startMillis(now, 240, SHANGHAI)
                        == millis("2026-08-14T04:00:00+08:00[Asia/Shanghai]"),
                "time after reset must use today's reset boundary");
    }

    private static void nextResetUsesNextLocalDay() {
        long now = millis("2026-08-14T04:00:00+08:00[Asia/Shanghai]");
        check(LimitCycle.nextResetMillis(now, 240, SHANGHAI)
                        == millis("2026-08-15T04:00:00+08:00[Asia/Shanghai]"),
                "next reset must be the next local calendar day");
    }

    private static void keyChangesWithResetTime() {
        long now = millis("2026-08-14T12:00:00+08:00[Asia/Shanghai]");
        check(!LimitCycle.key(now, 0, SHANGHAI)
                        .equals(LimitCycle.key(now, 240, SHANGHAI)),
                "changing the global reset minute must invalidate old block keys");
    }

    private static void keyChangesWithTimeZone() {
        long now = millis("2026-08-14T12:00:00+08:00[Asia/Shanghai]");
        check(!LimitCycle.key(now, 240, SHANGHAI)
                        .equals(LimitCycle.key(now, 240, TimeZone.getTimeZone("UTC"))),
                "changing time zone must invalidate old block keys");
    }

    private static void resetMinuteIsClampedToOneDay() {
        check(LimitCycle.clampResetMinute(-1) == 0,
                "negative reset minutes must become midnight");
        check(LimitCycle.clampResetMinute(1440) == 1439,
                "reset minutes beyond the day must become 23:59");
    }

    private static long millis(String value) {
        return ZonedDateTime.parse(value).toInstant().toEpochMilli();
    }

    private static void check(boolean condition, String message) {
        checks++;
        if (!condition) throw new AssertionError(message);
    }
}
