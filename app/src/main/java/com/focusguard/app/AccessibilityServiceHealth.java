package com.focusguard.app;

final class AccessibilityServiceHealth {
    private AccessibilityServiceHealth() {}

    enum State {
        DISABLED(true),
        DISCONNECTED(true),
        RUNNING(false);

        private final boolean needsUserAction;

        State(boolean needsUserAction) {
            this.needsUserAction = needsUserAction;
        }

        boolean needsUserAction() {
            return needsUserAction;
        }
    }

    static State evaluate(boolean enabledInSettings, boolean connected) {
        if (connected) return State.RUNNING;
        return enabledInSettings ? State.DISCONNECTED : State.DISABLED;
    }
}
