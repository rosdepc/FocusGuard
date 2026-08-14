package com.focusguard.app;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.Context;
import android.os.Build;

final class TaskVisibility {
    private TaskVisibility() {}

    static void setExcludedFromRecents(Activity activity, boolean excluded) {
        ActivityManager manager = (ActivityManager)
                activity.getSystemService(Context.ACTIVITY_SERVICE);
        if (manager == null) return;
        try {
            for (ActivityManager.AppTask task : manager.getAppTasks()) {
                ActivityManager.RecentTaskInfo info = task.getTaskInfo();
                int taskId = info == null ? -1
                        : Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ? info.taskId : info.id;
                if (taskId == activity.getTaskId()) {
                    task.setExcludeFromRecents(excluded);
                    return;
                }
            }
        } catch (RuntimeException ignored) {
            // Some OEM task managers can reject changes while Recents is animating.
        }
    }
}
