package com.focusguard.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

public class BootReceiver extends BroadcastReceiver {
    private static final String TAG = "FocusGuardBoot";

    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent == null ? null : intent.getAction();
        if (!Intent.ACTION_BOOT_COMPLETED.equals(action)
                && !Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) return;
        try {
            DevicePolicyHelper.ensureOwnerPolicies(context);
            DevicePolicyHelper.reconcileDailyLimits(context);
            ProtectionService.sync(context);
            if (DevicePolicyHelper.isDeviceOwner(context) && Prefs.isSessionActive(context)) {
                Intent focus = new Intent(context, FocusSessionActivity.class);
                focus.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_CLEAR_TOP
                        | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                context.startActivity(focus);
            }
        } catch (RuntimeException exception) {
            Log.e(TAG, "Unable to restore protection after " + action, exception);
        }
    }
}
