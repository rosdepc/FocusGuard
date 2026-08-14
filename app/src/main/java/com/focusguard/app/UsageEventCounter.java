package com.focusguard.app;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

final class UsageEventCounter {
    static final int RESUMED = 1;
    static final int PAUSED = 2;

    private UsageEventCounter() {}

    static final class EventPoint {
        final long timestamp;
        final int type;
        final String token;

        EventPoint(long timestamp, int type, String token) {
            this.timestamp = timestamp;
            this.type = type;
            this.token = token == null ? "" : token;
        }
    }

    static long countSince(List<EventPoint> events, long windowStart, long now) {
        if (events == null || now <= windowStart) return 0L;
        Set<String> active = new HashSet<>();
        long activeSince = -1L;
        long total = 0L;

        for (EventPoint event : events) {
            if (event == null || event.timestamp > now) continue;
            if (event.type == RESUMED) {
                if (active.isEmpty()) activeSince = event.timestamp;
                active.add(event.token);
            } else if (event.type == PAUSED && active.remove(event.token)
                    && active.isEmpty() && activeSince >= 0L) {
                total += overlap(activeSince, event.timestamp, windowStart, now);
                activeSince = -1L;
            }
        }

        if (!active.isEmpty() && activeSince >= 0L) {
            total += overlap(activeSince, now, windowStart, now);
        }
        return Math.max(0L, total);
    }

    private static long overlap(long start, long end, long windowStart, long now) {
        long clippedStart = Math.max(start, windowStart);
        long clippedEnd = Math.min(end, now);
        return Math.max(0L, clippedEnd - clippedStart);
    }
}
