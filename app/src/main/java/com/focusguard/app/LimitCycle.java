package com.focusguard.app;

import java.util.Calendar;
import java.util.TimeZone;

final class LimitCycle {
    static final int DEFAULT_RESET_MINUTE = 0;

    private LimitCycle() {}

    static int clampResetMinute(int minute) {
        return Math.max(0, Math.min(1439, minute));
    }

    static long startMillis(long now, int resetMinuteOfDay, TimeZone zone) {
        TimeZone actualZone = zone == null ? TimeZone.getDefault() : zone;
        int resetMinute = clampResetMinute(resetMinuteOfDay);
        Calendar current = Calendar.getInstance(actualZone);
        current.setTimeInMillis(now);
        Calendar boundary = (Calendar) current.clone();
        boundary.set(Calendar.HOUR_OF_DAY, resetMinute / 60);
        boundary.set(Calendar.MINUTE, resetMinute % 60);
        boundary.set(Calendar.SECOND, 0);
        boundary.set(Calendar.MILLISECOND, 0);
        if (current.before(boundary)) boundary.add(Calendar.DAY_OF_MONTH, -1);
        return boundary.getTimeInMillis();
    }

    static long nextResetMillis(long now, int resetMinuteOfDay, TimeZone zone) {
        TimeZone actualZone = zone == null ? TimeZone.getDefault() : zone;
        Calendar next = Calendar.getInstance(actualZone);
        next.setTimeInMillis(startMillis(now, resetMinuteOfDay, actualZone));
        next.add(Calendar.DAY_OF_MONTH, 1);
        return next.getTimeInMillis();
    }

    static String key(long now, int resetMinuteOfDay, TimeZone zone) {
        TimeZone actualZone = zone == null ? TimeZone.getDefault() : zone;
        int resetMinute = clampResetMinute(resetMinuteOfDay);
        return resetMinute + ":" + actualZone.getID() + ":"
                + startMillis(now, resetMinute, actualZone);
    }
}
