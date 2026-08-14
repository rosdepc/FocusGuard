package com.focusguard.app;

import android.content.ComponentName;
import android.content.Context;
import android.provider.Settings;
import android.text.TextUtils;

final class AccessibilityAccess {
    private AccessibilityAccess() {}

    static AccessibilityServiceHealth.State currentState(Context context) {
        return AccessibilityServiceHealth.evaluate(
                isEnabledInSettings(context), FocusAccessibilityService.isConnected());
    }

    static boolean isEnabledInSettings(Context context) {
        String raw = Settings.Secure.getString(context.getContentResolver(),
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (TextUtils.isEmpty(raw)) return false;
        ComponentName expected = new ComponentName(context, FocusAccessibilityService.class);
        TextUtils.SimpleStringSplitter splitter = new TextUtils.SimpleStringSplitter(':');
        splitter.setString(raw);
        while (splitter.hasNext()) {
            ComponentName candidate = ComponentName.unflattenFromString(splitter.next());
            if (expected.equals(candidate)) return true;
        }
        return false;
    }
}
