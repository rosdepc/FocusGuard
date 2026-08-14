package com.focusguard.app;

import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

final class BlockedCycleRegistry {
    private BlockedCycleRegistry() {}

    static void mark(Map<String, String> values, String packageName, String cycleKey) {
        if (values == null || packageName == null || packageName.isEmpty()
                || cycleKey == null || cycleKey.isEmpty()) return;
        values.put(packageName, cycleKey);
    }

    static boolean isBlocked(Map<String, String> values,
                             String packageName, String cycleKey) {
        if (values == null || packageName == null || cycleKey == null) return false;
        return cycleKey.equals(values.get(packageName));
    }

    static Set<String> packagesForCycle(Map<String, String> values, String cycleKey) {
        if (values == null || values.isEmpty() || cycleKey == null) {
            return Collections.emptySet();
        }
        Set<String> result = new HashSet<>();
        for (Map.Entry<String, String> entry : values.entrySet()) {
            if (cycleKey.equals(entry.getValue())) result.add(entry.getKey());
        }
        return result;
    }

    static void retainCycle(Map<String, String> values, String cycleKey) {
        if (values == null) return;
        values.entrySet().removeIf(entry -> !cycleKey.equals(entry.getValue()));
    }

    static void clear(Map<String, String> values, String packageName) {
        if (values == null || packageName == null) return;
        values.remove(packageName);
    }
}
