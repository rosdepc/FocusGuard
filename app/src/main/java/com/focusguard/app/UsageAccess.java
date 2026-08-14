package com.focusguard.app;

import android.app.AppOpsManager;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.os.Build;
import android.os.Process;

import java.util.Calendar;
import java.util.ArrayList;
import java.util.List;

final class UsageAccess {
    private UsageAccess() {}

    static boolean isGranted(Context context) {
        AppOpsManager appOps = (AppOpsManager) context.getSystemService(Context.APP_OPS_SERVICE);
        if (appOps == null) return false;
        int mode;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            mode = appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(), context.getPackageName());
        } else {
            mode = appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(), context.getPackageName());
        }
        return mode == AppOpsManager.MODE_ALLOWED;
    }

    static long getTodayForegroundMillis(Context context, String packageName) {
        long now = System.currentTimeMillis();
        return getForegroundMillis(context, packageName, startOfTodayMillis(), now);
    }

    static long getForegroundMillis(Context context, String packageName,
                                    long periodStart, long now) {
        if (!isGranted(context) || packageName == null || now <= periodStart) return 0L;
        UsageStatsManager manager = (UsageStatsManager)
                context.getSystemService(Context.USAGE_STATS_SERVICE);
        if (manager == null) return 0L;

        List<UsageEventCounter.EventPoint> points = new ArrayList<>();
        long lookback = Math.max(0L, periodStart - 24L * 60L * 60L * 1000L);
        UsageEvents events = manager.queryEvents(lookback, now);
        if (events != null) {
            UsageEvents.Event event = new UsageEvents.Event();
            while (events.getNextEvent(event)) {
                if (!packageName.equals(event.getPackageName())) continue;
                int eventType = event.getEventType();
                int counterType;
                if (eventType == UsageEvents.Event.ACTIVITY_RESUMED
                        || eventType == UsageEvents.Event.MOVE_TO_FOREGROUND) {
                    counterType = UsageEventCounter.RESUMED;
                } else if (eventType == UsageEvents.Event.ACTIVITY_PAUSED
                        || eventType == UsageEvents.Event.ACTIVITY_STOPPED
                        || eventType == UsageEvents.Event.MOVE_TO_BACKGROUND) {
                    counterType = UsageEventCounter.PAUSED;
                } else {
                    continue;
                }
                String token;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    token = String.valueOf(event.getClassName());
                } else {
                    token = packageName;
                }
                points.add(new UsageEventCounter.EventPoint(
                        event.getTimeStamp(), counterType, token));
            }
        }
        return UsageEventCounter.countSince(points, periodStart, now);
    }

    static long startOfTodayMillis() {
        Calendar start = Calendar.getInstance();
        start.set(Calendar.HOUR_OF_DAY, 0);
        start.set(Calendar.MINUTE, 0);
        start.set(Calendar.SECOND, 0);
        start.set(Calendar.MILLISECOND, 0);
        return start.getTimeInMillis();
    }

    static void applyForegroundEvents(Context context, ForegroundAppTracker tracker,
                                      long begin, long end) {
        if (tracker == null || !isGranted(context) || end < begin) return;
        UsageStatsManager manager = (UsageStatsManager)
                context.getSystemService(Context.USAGE_STATS_SERVICE);
        if (manager == null) return;

        UsageEvents events = manager.queryEvents(begin, end);
        if (events == null) return;
        UsageEvents.Event event = new UsageEvents.Event();
        while (events.getNextEvent(event)) {
            int eventType = event.getEventType();
            int trackerType;
            if (eventType == UsageEvents.Event.ACTIVITY_RESUMED
                    || eventType == UsageEvents.Event.MOVE_TO_FOREGROUND) {
                trackerType = ForegroundAppTracker.RESUMED;
            } else if (eventType == UsageEvents.Event.ACTIVITY_PAUSED
                    || eventType == UsageEvents.Event.ACTIVITY_STOPPED
                    || eventType == UsageEvents.Event.MOVE_TO_BACKGROUND) {
                trackerType = ForegroundAppTracker.PAUSED;
            } else {
                continue;
            }
            String packageName = event.getPackageName();
            String token = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                    ? String.valueOf(event.getClassName()) : packageName;
            tracker.apply(new ForegroundAppTracker.EventPoint(
                    event.getTimeStamp(), trackerType, packageName, token));
        }
    }

    static String formatMinutes(long millis) {
        long totalMinutes = Math.max(0L, millis / 60_000L);
        long hours = totalMinutes / 60L;
        long minutes = totalMinutes % 60L;
        if (hours > 0) return hours + "小时" + minutes + "分钟";
        return totalMinutes + "分钟";
    }

    static String formatCountdown(long millis) {
        long totalSeconds = Math.max(0L, (millis + 999L) / 1000L);
        long hours = totalSeconds / 3600L;
        long minutes = (totalSeconds % 3600L) / 60L;
        long seconds = totalSeconds % 60L;
        return String.format(java.util.Locale.getDefault(), "%02d:%02d:%02d", hours, minutes, seconds);
    }
}
