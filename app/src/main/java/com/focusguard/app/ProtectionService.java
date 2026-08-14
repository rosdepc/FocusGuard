package com.focusguard.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import android.provider.Settings;
import android.util.Log;

import java.util.List;
import java.util.Set;
import java.util.TimeZone;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

public final class ProtectionService extends Service {
    private static final String TAG = "FocusGuardProtection";
    private static final String CHANNEL_ID = "focus_guard_protection";
    private static final int NOTIFICATION_ID = 4101;
    private static final long POLL_INTERVAL_MILLIS = 1_000L;
    private static final long EVENT_OVERLAP_MILLIS = 2_000L;
    private static final long ACCESSIBILITY_HINT_TTL_MILLIS = 5_000L;

    private static volatile ProtectionService instance;
    private static volatile ForegroundHint foregroundHint;

    private final ForegroundAppTracker foregroundTracker = new ForegroundAppTracker();
    private ScheduledExecutorService worker;
    private long lastEventQueryEnd;
    private long lastOwnerReconcileAt;
    private long lastActivityLaunchAt;
    private LimitOverlayController overlay;
    private Boolean lastNotificationReady;

    static void sync(Context context) {
        Context app = context.getApplicationContext();
        boolean shouldRun = GuardRuntimePolicy.shouldRun(
                Prefs.isSessionActive(app), Prefs.getLimits(app).size());
        Intent intent = new Intent(app, ProtectionService.class);
        try {
            if (shouldRun) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    app.startForegroundService(intent);
                } else {
                    app.startService(intent);
                }
            } else {
                app.stopService(intent);
            }
        } catch (RuntimeException exception) {
            Log.w(TAG, "Unable to synchronize protection service", exception);
        }
    }

    static void noteForegroundPackage(String packageName) {
        if (packageName == null || packageName.isEmpty()) return;
        ProtectionService service = instance;
        if (service != null && ("com.android.systemui".equals(packageName)
                || (packageName.equals(service.getPackageName())
                && service.overlay != null && service.overlay.isShowing()))) {
            service.requestImmediateCheck();
            return;
        }
        foregroundHint = new ForegroundHint(packageName, System.currentTimeMillis());
        if (service != null) service.requestImmediateCheck();
    }

    static void requestImmediatePoll() {
        ProtectionService service = instance;
        if (service != null) service.requestImmediateCheck();
    }

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        overlay = new LimitOverlayController(this, this::goHomeFromOverlay);
        promoteToForeground();
        startWorker();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        promoteToForeground();
        startWorker();
        return START_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onDestroy() {
        if (instance == this) instance = null;
        ScheduledExecutorService current = worker;
        worker = null;
        if (current != null) current.shutdownNow();
        LimitOverlayController currentOverlay = overlay;
        overlay = null;
        if (currentOverlay != null) currentOverlay.destroy();
        foregroundHint = null;
        super.onDestroy();
    }

    private synchronized void startWorker() {
        if (worker != null && !worker.isShutdown()) return;
        worker = Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, "focus-guard-monitor");
            thread.setDaemon(true);
            return thread;
        });
        worker.scheduleWithFixedDelay(this::pollSafely,
                0L, POLL_INTERVAL_MILLIS, TimeUnit.MILLISECONDS);
    }

    private void requestImmediateCheck() {
        ScheduledExecutorService current = worker;
        if (current != null && !current.isShutdown()) current.execute(this::pollSafely);
    }

    private void pollSafely() {
        try {
            poll();
        } catch (RuntimeException exception) {
            Log.e(TAG, "Protection poll failed; the next poll will retry", exception);
        }
    }

    private void poll() {
        boolean sessionActive = Prefs.isSessionActive(this);
        List<Prefs.AppLimit> limits = Prefs.getLimits(this);
        if (!GuardRuntimePolicy.shouldRun(sessionActive, limits.size())) {
            if (overlay != null) overlay.hide();
            stopSelf();
            return;
        }

        long now = System.currentTimeMillis();
        int resetMinute = Prefs.getResetMinuteOfDay(this);
        TimeZone zone = TimeZone.getDefault();
        long periodStart = LimitCycle.startMillis(now, resetMinute, zone);
        long initialLookback = Math.max(0L,
                periodStart - 24L * 60L * 60L * 1000L);
        long begin = lastEventQueryEnd == 0L
                ? initialLookback
                : Math.max(initialLookback, lastEventQueryEnd - EVENT_OVERLAP_MILLIS);
        UsageAccess.applyForegroundEvents(this, foregroundTracker, begin, now);
        lastEventQueryEnd = now;

        String foregroundPackage = foregroundTracker.currentPackage();
        ForegroundHint hint = foregroundHint;
        if (hint != null && now - hint.recordedAt <= ACCESSIBILITY_HINT_TTL_MILLIS) {
            foregroundPackage = hint.packageName;
        }

        if (now - lastOwnerReconcileAt >= 60_000L) {
            DevicePolicyHelper.reconcileDailyLimits(this);
            lastOwnerReconcileAt = now;
        }
        boolean limitProtectionReady = LimitProtectionHealth.isReady(
                UsageAccess.isGranted(this), FocusAccessibilityService.isConnected(),
                Settings.canDrawOverlays(this));
        updateNotification(limits.isEmpty() || limitProtectionReady);

        if (sessionActive) {
            if (overlay != null) overlay.hide();
            if (foregroundPackage != null && !foregroundPackage.isEmpty()
                    && !DevicePolicyHelper.isFocusExempt(this, foregroundPackage)) {
                showFocusScreen();
            }
            return;
        }
        enforceLimit(foregroundPackage, now, periodStart,
                LimitCycle.key(now, resetMinute, zone),
                LimitCycle.nextResetMillis(now, resetMinute, zone),
                limitProtectionReady);
    }

    private void enforceLimit(String packageName, long now, long periodStart,
                              String cycleKey, long nextResetMillis,
                              boolean protectionReady) {
        Prefs.retainBlockedCycle(this, cycleKey);
        if (!protectionReady) {
            if (overlay != null) overlay.hide();
            return;
        }

        long used = 0L;
        Prefs.AppLimit limit = Prefs.findLimit(this, packageName);
        if (limit != null && !DevicePolicyHelper.isSafetyExempt(this, packageName)) {
            used = UsageAccess.getForegroundMillis(this, packageName, periodStart, now);
            if (PolicyRules.isDailyLimitReached(used, limit.minutes)) {
                Prefs.markBlocked(this, packageName, cycleKey);
                DevicePolicyHelper.setPackageSuspended(this, packageName, true);
            }
        }

        Set<String> blocked = Prefs.blockedPackages(this, cycleKey);
        String shownPackage = overlay == null ? null : overlay.shownPackage();
        LimitInterceptionPolicy.Action action = LimitInterceptionPolicy.decide(
                packageName, shownPackage, blocked, true);
        if (action == LimitInterceptionPolicy.Action.HIDE) {
            if (overlay != null) overlay.hide();
        } else if (action == LimitInterceptionPolicy.Action.SHOW) {
            Prefs.AppLimit blockedLimit = Prefs.findLimit(this, packageName);
            if (blockedLimit == null) {
                Prefs.clearBlocked(this, packageName);
                if (overlay != null) overlay.hide();
                return;
            }
            if (used == 0L) {
                used = UsageAccess.getForegroundMillis(
                        this, packageName, periodStart, now);
            }
            if (overlay != null) overlay.show(blockedLimit, used, nextResetMillis);
        }
    }

    private void goHomeFromOverlay() {
        if (FocusAccessibilityService.goHome()) return;
        Intent home = new Intent(Intent.ACTION_MAIN);
        home.addCategory(Intent.CATEGORY_HOME);
        home.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(home);
        } catch (RuntimeException exception) {
            Log.e(TAG, "Unable to return home from limit overlay", exception);
        }
    }

    private void showFocusScreen() {
        if (!canLaunch()) return;
        if (!FocusAccessibilityService.requestFocusScreen()) {
            Intent intent = new Intent(this, FocusSessionActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_CLEAR_TOP
                    | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            try {
                startActivity(intent);
            } catch (RuntimeException exception) {
                Log.w(TAG, "Background focus screen launch was rejected", exception);
                return;
            }
        }
        lastActivityLaunchAt = System.currentTimeMillis();
    }

    private boolean canLaunch() {
        return System.currentTimeMillis() - lastActivityLaunchAt >= 1_200L;
    }

    private Notification buildNotification(boolean ready) {
        NotificationManager manager = (NotificationManager)
                getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID, "专注与限额保护", NotificationManager.IMPORTANCE_LOW);
            channel.setDescription("保持锁机和每日应用限额监控运行");
            channel.setShowBadge(false);
            manager.createNotificationChannel(channel);
        }

        PendingIntent openApp = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle("专注度卫士保护运行中")
                .setContentText(LimitProtectionHealth.notificationText(ready))
                .setContentIntent(openApp)
                .setCategory(Notification.CATEGORY_SERVICE)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .build();
    }

    private void promoteToForeground() {
        boolean ready = Prefs.getLimits(this).isEmpty() || LimitProtectionHealth.isReady(
                UsageAccess.isGranted(this), FocusAccessibilityService.isConnected(),
                Settings.canDrawOverlays(this));
        Notification notification = buildNotification(ready);
        lastNotificationReady = ready;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }
    }

    private void updateNotification(boolean ready) {
        if (lastNotificationReady != null && lastNotificationReady == ready) return;
        NotificationManager manager = (NotificationManager)
                getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager != null) manager.notify(NOTIFICATION_ID, buildNotification(ready));
        lastNotificationReady = ready;
    }

    private static final class ForegroundHint {
        final String packageName;
        final long recordedAt;

        ForegroundHint(String packageName, long recordedAt) {
            this.packageName = packageName;
            this.recordedAt = recordedAt;
        }
    }
}
