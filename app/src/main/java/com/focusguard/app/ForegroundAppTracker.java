package com.focusguard.app;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

final class ForegroundAppTracker {
    static final int RESUMED = 1;
    static final int PAUSED = 2;

    static final class EventPoint {
        final long timestamp;
        final int type;
        final String packageName;
        final String token;

        EventPoint(long timestamp, int type, String packageName, String token) {
            this.timestamp = timestamp;
            this.type = type;
            this.packageName = packageName;
            this.token = token;
        }
    }

    private static final class PackageState {
        final Set<String> activeTokens = new HashSet<>();
        long lastResumedAt;
    }

    private final Map<String, PackageState> packages = new HashMap<>();

    synchronized void apply(EventPoint event) {
        if (event == null || event.packageName == null || event.packageName.isEmpty()) return;
        PackageState state = packages.computeIfAbsent(event.packageName,
                ignored -> new PackageState());
        String token = event.token == null || event.token.isEmpty()
                ? event.packageName : event.token;
        if (event.type == RESUMED) {
            state.activeTokens.add(token);
            state.lastResumedAt = Math.max(state.lastResumedAt, event.timestamp);
        } else if (event.type == PAUSED) {
            state.activeTokens.remove(token);
        }
    }

    synchronized String currentPackage() {
        String result = null;
        long latest = Long.MIN_VALUE;
        for (Map.Entry<String, PackageState> entry : packages.entrySet()) {
            PackageState state = entry.getValue();
            if (!state.activeTokens.isEmpty() && state.lastResumedAt > latest) {
                result = entry.getKey();
                latest = state.lastResumedAt;
            }
        }
        return result;
    }
}
