package com.focusguard.app;

import java.util.Set;

final class LimitInterceptionPolicy {
    enum Action {
        SHOW,
        HIDE,
        KEEP
    }

    private LimitInterceptionPolicy() {}

    static Action decide(String foregroundPackage, String shownPackage,
                         Set<String> blockedPackages, boolean protectionReady) {
        boolean overlayVisible = shownPackage != null && !shownPackage.isEmpty();
        if (!protectionReady) return overlayVisible ? Action.HIDE : Action.KEEP;
        if (foregroundPackage == null || foregroundPackage.isEmpty()) return Action.KEEP;
        boolean foregroundBlocked = blockedPackages != null
                && blockedPackages.contains(foregroundPackage);
        if (foregroundBlocked) {
            return foregroundPackage.equals(shownPackage) ? Action.KEEP : Action.SHOW;
        }
        return overlayVisible ? Action.HIDE : Action.KEEP;
    }
}
