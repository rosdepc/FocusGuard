package com.focusguard.app;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

public final class BlockedCycleRegistryTest {
    private static int checks;

    public static void main(String[] args) {
        markAssociatesPackageWithExactCycle();
        packagesForCycleExcludesOldCycles();
        retainCycleRemovesOldEntries();
        clearRemovesOnlySelectedPackage();
        invalidValuesAreIgnored();
        System.out.println("BlockedCycleRegistryTest: " + checks + " checks passed");
    }

    private static void markAssociatesPackageWithExactCycle() {
        Map<String, String> values = new HashMap<>();
        BlockedCycleRegistry.mark(values, "com.video", "cycle-a");
        check(BlockedCycleRegistry.isBlocked(values, "com.video", "cycle-a"),
                "mark must block the package only for the supplied cycle");
        check(!BlockedCycleRegistry.isBlocked(values, "com.video", "cycle-b"),
                "a block must never leak into another reset cycle");
    }

    private static void packagesForCycleExcludesOldCycles() {
        Map<String, String> values = new HashMap<>();
        values.put("com.video", "cycle-a");
        values.put("com.social", "cycle-b");
        Set<String> actual = BlockedCycleRegistry.packagesForCycle(values, "cycle-b");
        check(actual.size() == 1 && actual.contains("com.social"),
                "cycle package set must exclude packages blocked in older cycles");
    }

    private static void retainCycleRemovesOldEntries() {
        Map<String, String> values = new HashMap<>();
        values.put("com.video", "cycle-a");
        values.put("com.social", "cycle-b");
        BlockedCycleRegistry.retainCycle(values, "cycle-b");
        check(!values.containsKey("com.video") && values.containsKey("com.social"),
                "cycle rollover must delete stale block entries");
    }

    private static void clearRemovesOnlySelectedPackage() {
        Map<String, String> values = new HashMap<>();
        values.put("com.video", "cycle-a");
        values.put("com.social", "cycle-a");
        BlockedCycleRegistry.clear(values, "com.video");
        check(!values.containsKey("com.video") && values.containsKey("com.social"),
                "changing one limit must not clear another app's block");
    }

    private static void invalidValuesAreIgnored() {
        Map<String, String> values = new HashMap<>();
        BlockedCycleRegistry.mark(values, "", "cycle-a");
        BlockedCycleRegistry.mark(values, "com.video", "");
        check(values.isEmpty(), "empty package or cycle keys must not be persisted");
    }

    private static void check(boolean condition, String message) {
        checks++;
        if (!condition) throw new AssertionError(message);
    }
}
