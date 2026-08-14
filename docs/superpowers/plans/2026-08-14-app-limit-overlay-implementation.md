# App Limit Overlay Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Make daily app limits reliably show a non-bypassable-in-normal-use FocusGuard overlay whenever a limited app reaches its allowance, while all other apps remain usable and a configurable global reset time defines the usage cycle.

**Architecture:** `UsageAccess` measures foreground time inside a cycle calculated by a new pure-Java `LimitCycle`. `FocusAccessibilityService` and `UsageEvents` feed the current foreground package to `ProtectionService`, which persists cycle-scoped blocks and asks a main-thread `LimitOverlayController` to show or hide one full-screen `TYPE_APPLICATION_OVERLAY` window. The foreground service is independent of the recent-task card, resumes after process recreation or boot when Android permits, and reports missing permissions instead of claiming a false successful block.

**Tech Stack:** Java 17 source, Android API 26–35, `UsageStatsManager`, `AccessibilityService`, `WindowManager`, foreground service type `specialUse`, Gradle 8.9, custom pure-Java test mains, ADB emulator verification.

## Global Constraints

- Minimum SDK remains 26; target and compile SDK remain 35.
- Version advances from `1.1.0`/code `2` to `1.2.0`/code `3`.
- All limited apps share one reset minute; default is exactly `00:00`.
- The limit overlay has exactly one action: `返回桌面`; there is no same-cycle unlock path.
- Removing FocusGuard from recent tasks must not stop app-limit enforcement.
- Other unblocked apps, the launcher, System UI, Settings, default dialer, and emergency phone flows remain usable.
- Normal mode does not claim to survive force-stop, permission revocation, clear data, uninstall, or OEM policy that explicitly stops the app.
- No new third-party dependency is introduced.
- The project is not a Git repository; do not initialize one. Replace commit checkpoints with documented verification checkpoints.

---

## File Map

**Create**

- `app/src/main/java/com/focusguard/app/LimitCycle.java` — pure calculation of cycle start, key, and next reset.
- `app/src/main/java/com/focusguard/app/LimitInterceptionPolicy.java` — pure decision logic for showing, hiding, or keeping the limit overlay.
- `app/src/main/java/com/focusguard/app/LimitOverlayController.java` — owns one full-screen `TYPE_APPLICATION_OVERLAY` window on the main thread.
- `app/src/test/java/com/focusguard/app/LimitCycleTest.java` — boundary and timezone tests.
- `app/src/test/java/com/focusguard/app/LimitInterceptionPolicyTest.java` — foreground-switch and permission-state tests.

**Modify**

- `app/src/main/java/com/focusguard/app/Prefs.java` — global reset minute and cycle-scoped blocked-package persistence.
- `app/src/main/java/com/focusguard/app/UsageAccess.java` — arbitrary-cycle usage query instead of natural-day-only query.
- `app/src/main/java/com/focusguard/app/ProtectionService.java` — cycle evaluation, overlay orchestration, permission health, lifecycle cleanup.
- `app/src/main/java/com/focusguard/app/FocusAccessibilityService.java` — connected-state query, HOME action, fast limit poll trigger, non-fatal logging.
- `app/src/main/java/com/focusguard/app/LimitSettingsActivity.java` — global time picker and truthful per-app states.
- `app/src/main/java/com/focusguard/app/MainActivity.java` — overlay permission status and repair entry.
- `app/src/main/java/com/focusguard/app/BootReceiver.java` — validate supported boot/update actions and resync protection.
- `app/src/main/AndroidManifest.xml` — declare `SYSTEM_ALERT_WINDOW`; preserve `stopWithTask=false` and boot actions.
- `app/src/test/java/com/focusguard/app/ProtectionRuntimeTest.java` — regression coverage for service run policy and overlay decisions.
- `app/build.gradle` — version 1.2.0/code 3.
- `README.md` — setup, reset-time semantics, recent-task behavior, limitations, and test instructions.

---

### Task 1: Cycle Calculation and Exact Usage Window

**Files:**
- Create: `app/src/main/java/com/focusguard/app/LimitCycle.java`
- Create: `app/src/test/java/com/focusguard/app/LimitCycleTest.java`
- Modify: `app/src/main/java/com/focusguard/app/UsageAccess.java`
- Test: `app/src/test/java/com/focusguard/app/UsageEventCounterTest.java`

**Interfaces:**
- Produces: `LimitCycle.startMillis(long now, int resetMinuteOfDay, TimeZone zone): long`
- Produces: `LimitCycle.nextResetMillis(long now, int resetMinuteOfDay, TimeZone zone): long`
- Produces: `LimitCycle.key(long now, int resetMinuteOfDay, TimeZone zone): String`
- Produces: `UsageAccess.getForegroundMillis(Context context, String packageName, long periodStart, long now): long`
- Keeps: `UsageAccess.getTodayForegroundMillis(Context, String)` as a compatibility wrapper using reset minute `0` until all callers migrate.

- [ ] **Step 1: Write failing cycle tests**

Create a test main with fixed `Asia/Shanghai` timestamps and these assertions:

```java
check(start("2026-08-14T03:59:59+08:00", 240)
        .equals("2026-08-13T04:00:00+08:00"));
check(start("2026-08-14T04:00:00+08:00", 240)
        .equals("2026-08-14T04:00:00+08:00"));
check(next("2026-08-14T04:00:00+08:00", 240)
        .equals("2026-08-15T04:00:00+08:00"));
check(!LimitCycle.key(now, 0, shanghai)
        .equals(LimitCycle.key(now, 240, shanghai)));
check(!LimitCycle.key(now, 240, shanghai)
        .equals(LimitCycle.key(now, 240, TimeZone.getTimeZone("UTC"))));
```

- [ ] **Step 2: Run the tests and verify RED**

Run from `outputs/FocusGuard`:

```powershell
& 'D:\Android\Jdk\temurin-21.0.3\bin\javac.exe' -encoding UTF-8 -d app\build\focusguard-tests app\src\main\java\com\focusguard\app\LimitCycle.java app\src\test\java\com\focusguard\app\LimitCycleTest.java
```

Expected: compilation fails because `LimitCycle` does not exist.

- [ ] **Step 3: Implement the pure cycle calculator**

Use this exact surface:

```java
final class LimitCycle {
    static final int DEFAULT_RESET_MINUTE = 0;
    static int clampResetMinute(int minute) { return Math.max(0, Math.min(1439, minute)); }
    static long startMillis(long now, int resetMinuteOfDay, TimeZone zone) {
        TimeZone actualZone = zone == null ? TimeZone.getDefault() : zone;
        int reset = clampResetMinute(resetMinuteOfDay);
        Calendar current = Calendar.getInstance(actualZone);
        current.setTimeInMillis(now);
        Calendar boundary = (Calendar) current.clone();
        boundary.set(Calendar.HOUR_OF_DAY, reset / 60);
        boundary.set(Calendar.MINUTE, reset % 60);
        boundary.set(Calendar.SECOND, 0);
        boundary.set(Calendar.MILLISECOND, 0);
        if (current.before(boundary)) boundary.add(Calendar.DAY_OF_MONTH, -1);
        return boundary.getTimeInMillis();
    }
    static long nextResetMillis(long now, int resetMinuteOfDay, TimeZone zone) {
        TimeZone actualZone = zone == null ? TimeZone.getDefault() : zone;
        Calendar next = Calendar.getInstance(actualZone);
        next.setTimeInMillis(startMillis(now, resetMinuteOfDay, actualZone));
        next.add(Calendar.DAY_OF_MONTH, 1);
        return next.getTimeInMillis();
    }
    static String key(long now, int resetMinuteOfDay, TimeZone zone) {
        int reset = clampResetMinute(resetMinuteOfDay);
        return reset + ":" + zone.getID() + ":" + startMillis(now, reset, zone);
    }
}
```

Use `Calendar.add(Calendar.DAY_OF_MONTH, 1)` for the next reset so DST days are not assumed to be exactly 24 hours.

- [ ] **Step 4: Run the cycle tests and verify GREEN**

Compile and run:

```powershell
& 'D:\Android\Jdk\temurin-21.0.3\bin\javac.exe' -encoding UTF-8 -d app\build\focusguard-tests app\src\main\java\com\focusguard\app\LimitCycle.java app\src\test\java\com\focusguard\app\LimitCycleTest.java
& 'D:\Android\Jdk\temurin-21.0.3\bin\java.exe' -cp app\build\focusguard-tests com.focusguard.app.LimitCycleTest
```

Expected: output starts with `LimitCycleTest:` and ends with `checks passed`.

- [ ] **Step 5: Generalize usage queries and extend counter tests**

Implement:

```java
static long getForegroundMillis(Context context, String packageName,
                                long periodStart, long now) {
    if (!isGranted(context) || packageName == null || now <= periodStart) return 0L;
    UsageStatsManager manager = (UsageStatsManager)
            context.getSystemService(Context.USAGE_STATS_SERVICE);
    if (manager == null) return 0L;
    long lookback = Math.max(0L, periodStart - 24L * 60L * 60L * 1000L);
    UsageEvents events = manager.queryEvents(lookback, now);
    List<UsageEventCounter.EventPoint> points = new ArrayList<>();
    UsageEvents.Event event = new UsageEvents.Event();
    while (events != null && events.getNextEvent(event)) {
        if (!packageName.equals(event.getPackageName())) continue;
        int type = event.getEventType();
        int mapped;
        if (type == UsageEvents.Event.ACTIVITY_RESUMED
                || type == UsageEvents.Event.MOVE_TO_FOREGROUND) {
            mapped = UsageEventCounter.RESUMED;
        } else if (type == UsageEvents.Event.ACTIVITY_PAUSED
                || type == UsageEvents.Event.ACTIVITY_STOPPED
                || type == UsageEvents.Event.MOVE_TO_BACKGROUND) {
            mapped = UsageEventCounter.PAUSED;
        } else {
            continue;
        }
        String token = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                ? String.valueOf(event.getClassName()) : packageName;
        points.add(new UsageEventCounter.EventPoint(event.getTimeStamp(), mapped, token));
    }
    return UsageEventCounter.countSince(points, periodStart, now);
}
```

Add `UsageEventCounterTest` cases for a session that begins before the reset boundary, multiple activities in one package, and an activity still resumed at `now`.

- [ ] **Step 6: Run all pure tests available after Task 1**

Expected: `PolicyRulesTest`, `UsageEventCounterTest`, `ProtectionRuntimeTest`, and `LimitCycleTest` pass.

- [ ] **Step 7: Verification checkpoint**

Record the exact passed check counts in the implementation notes; no Git commit is performed because the project is not a repository.

---

### Task 2: Persistent Reset Setting and Cycle-Scoped Blocks

**Files:**
- Create: `app/src/main/java/com/focusguard/app/LimitInterceptionPolicy.java`
- Create: `app/src/test/java/com/focusguard/app/LimitInterceptionPolicyTest.java`
- Modify: `app/src/main/java/com/focusguard/app/Prefs.java`
- Modify: `app/src/test/java/com/focusguard/app/ProtectionRuntimeTest.java`

**Interfaces:**
- Consumes: `LimitCycle.key(long, int, TimeZone)` and `LimitCycle.clampResetMinute(int)`.
- Produces: `Prefs.getResetMinuteOfDay(Context): int`
- Produces: `Prefs.setResetMinuteOfDay(Context, int): void`
- Produces: `Prefs.markBlocked(Context, String packageName, String cycleKey): void`
- Produces: `Prefs.isBlocked(Context, String packageName, String cycleKey): boolean`
- Produces: `Prefs.clearBlocked(Context, String packageName): void`
- Produces: `Prefs.retainBlockedCycle(Context, String cycleKey): void`
- Produces: `Prefs.blockedPackages(Context, String cycleKey): Set<String>`
- Produces: `LimitInterceptionPolicy.Action { SHOW, HIDE, KEEP }`
- Produces: `LimitInterceptionPolicy.decide(String foregroundPackage, String shownPackage, Set<String> blockedPackages, boolean protectionReady): Action`

- [ ] **Step 1: Write failing policy tests**

Cover these exact decisions:

```java
check(decide("com.target", null, set("com.target"), true) == SHOW);
check(decide("com.other", "com.target", set("com.target"), true) == HIDE);
check(decide("com.target", "com.target", set("com.target"), true) == KEEP);
check(decide("com.target", null, set("com.target"), false) == KEEP);
check(decide(null, "com.target", set("com.target"), true) == KEEP);
```

`null` foreground means “no reliable transition yet”; it must not flash-hide an active overlay.

- [ ] **Step 2: Run policy tests and verify RED**

Expected: compilation fails because `LimitInterceptionPolicy` does not exist.

- [ ] **Step 3: Implement minimal pure policy**

Use equality on package names and never infer a block from the UI label:

```java
static Action decide(String foregroundPackage, String shownPackage,
                     Set<String> blockedPackages, boolean protectionReady) {
    boolean visible = shownPackage != null && !shownPackage.isEmpty();
    if (!protectionReady) return visible ? Action.HIDE : Action.KEEP;
    if (foregroundPackage == null || foregroundPackage.isEmpty()) return Action.KEEP;
    boolean blocked = blockedPackages != null && blockedPackages.contains(foregroundPackage);
    if (blocked) {
        return foregroundPackage.equals(shownPackage) ? Action.KEEP : Action.SHOW;
    }
    return visible ? Action.HIDE : Action.KEEP;
}
```

- [ ] **Step 4: Run policy tests and verify GREEN**

Expected: output starts with `LimitInterceptionPolicyTest:` and ends with `checks passed`.

- [ ] **Step 5: Add persisted reset and block JSON**

Add preference keys:

```java
private static final String KEY_RESET_MINUTE = "limit_reset_minute";
private static final String KEY_BLOCKED_CYCLES = "blocked_cycles";
```

Store blocked packages as a JSON object mapping package name to exact cycle key. `retainBlockedCycle` removes entries whose value differs from the active key. `blockedPackages` returns only keys whose value equals the requested cycle key. `saveLimit` and `removeLimit` clear that package's cached block so a changed limit is recalculated immediately.

- [ ] **Step 6: Add preference-independent registry regression cases**

Extract JSON encode/decode helpers that accept and return `Map<String,String>` so malformed JSON, wrong-cycle entries, and two blocked packages can be tested without Android context.

- [ ] **Step 7: Run all pure tests and record the checkpoint**

Expected: all prior checks plus policy and block-registry checks pass.

---

### Task 3: Full-Screen Overlay Controller

**Files:**
- Create: `app/src/main/java/com/focusguard/app/LimitOverlayController.java`
- Modify: `app/src/main/AndroidManifest.xml`
- Modify: `app/src/main/java/com/focusguard/app/FocusAccessibilityService.java`

**Interfaces:**
- Produces: `LimitOverlayController(Context, Runnable goHome)`
- Produces: `show(Prefs.AppLimit limit, long usedMillis, long nextResetMillis): void`
- Produces: `hide(): void`
- Produces: `isShowing(): boolean`
- Produces: `shownPackage(): String`
- Produces: `destroy(): void`
- Produces: `FocusAccessibilityService.isConnected(): boolean`
- Produces: `FocusAccessibilityService.goHome(): boolean`

- [ ] **Step 1: Add a failing manifest/build assertion**

Run:

```powershell
rg -n "SYSTEM_ALERT_WINDOW|TYPE_APPLICATION_OVERLAY" app\src\main\AndroidManifest.xml app\src\main\java\com\focusguard\app\LimitOverlayController.java
```

Expected: no match before implementation.

- [ ] **Step 2: Declare overlay permission**

Add exactly:

```xml
<uses-permission android:name="android.permission.SYSTEM_ALERT_WINDOW" />
```

- [ ] **Step 3: Implement one main-thread overlay owner**

Construct `LimitOverlayController` with an application context, `WindowManager`, and main `Handler`. Its layout params use:

```java
WindowManager.LayoutParams.MATCH_PARENT,
WindowManager.LayoutParams.MATCH_PARENT,
Build.VERSION.SDK_INT >= 26
        ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        : WindowManager.LayoutParams.TYPE_PHONE,
WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
PixelFormat.TRANSLUCENT
```

The root must be focusable, consume all touches, and handle BACK by calling the same `goHome` callback as the sole button. Set a stable window title `FocusGuardLimitOverlay` for ADB verification. Repeated `show` for the same package updates text without adding a second view. Every `addView`, `updateViewLayout`, and `removeView` runtime exception is logged and leaves internal state consistent.

- [ ] **Step 4: Implement HOME action and connected state**

`FocusAccessibilityService.goHome()` calls `performGlobalAction(GLOBAL_ACTION_HOME)` when connected. The overlay button falls back to a user-initiated `ACTION_MAIN`/`CATEGORY_HOME` intent only if the global action returns false. Limit-screen requests no longer return true merely because a `Handler.post` succeeded.

- [ ] **Step 5: Compile Android sources**

Run:

```powershell
& 'D:\Android\Gradle\gradle-8.9\bin\gradle.bat' --no-daemon assembleDebug
```

Expected: `BUILD SUCCESSFUL`.

- [ ] **Step 6: Static manifest and source verification**

Expected matches for `SYSTEM_ALERT_WINDOW`, `TYPE_APPLICATION_OVERLAY`, `FocusGuardLimitOverlay`, and `GLOBAL_ACTION_HOME`.

- [ ] **Step 7: Verification checkpoint**

Record build result and touched files; no Git commit.

---

### Task 4: Protection-Service Orchestration

**Files:**
- Modify: `app/src/main/java/com/focusguard/app/ProtectionService.java`
- Modify: `app/src/main/java/com/focusguard/app/FocusAccessibilityService.java`
- Modify: `app/src/main/java/com/focusguard/app/DevicePolicyHelper.java`
- Modify: `app/src/test/java/com/focusguard/app/ProtectionRuntimeTest.java`

**Interfaces:**
- Consumes all Task 1–3 interfaces.
- Produces: `ProtectionService.noteForegroundPackage(String): void` as a static method.
- Produces: `ProtectionService.requestImmediatePoll(): void` as a static method.
- Keeps: `ProtectionService.sync(Context): void`

- [ ] **Step 1: Extend runtime tests before service edits**

Add regression assertions that an app-limit configuration keeps the service active without a focus session, an unrelated foreground package hides the overlay, missing protection permissions do not report `SHOW`, and the same blocked package keeps one overlay instance.

- [ ] **Step 2: Run tests and verify the new expectations fail**

Expected: failure due to missing integration state or changed policy signature.

- [ ] **Step 3: Initialize and destroy the overlay safely**

Create the controller in `ProtectionService.onCreate()`. In `onDestroy()`, stop the worker, call `overlay.destroy()`, clear static service references and foreground hints, then call `super.onDestroy()`.

- [ ] **Step 4: Replace natural-day enforcement with cycle enforcement**

Inside each poll:

```java
int reset = Prefs.getResetMinuteOfDay(this);
TimeZone zone = TimeZone.getDefault();
String cycleKey = LimitCycle.key(now, reset, zone);
long periodStart = LimitCycle.startMillis(now, reset, zone);
long nextReset = LimitCycle.nextResetMillis(now, reset, zone);
Prefs.retainBlockedCycle(this, cycleKey);
```

For the reliable foreground package, load its limit and usage. If usage reaches the limit, persist `markBlocked`. Build the set of packages blocked for `cycleKey`, ask `LimitInterceptionPolicy.decide`, then show/hide/keep the overlay.

- [ ] **Step 5: Prevent overlay feedback loops**

Do not let an accessibility event originating from `com.focusguard.app` overwrite the immediate hint while the overlay is visible. Continue applying `UsageEvents` so opening a real FocusGuard Activity or another app is observed within one poll and hides the overlay. System UI transitions do not clear a block unless the underlying foreground package actually changes.

- [ ] **Step 6: Keep strict-owner suspension as optional reinforcement**

Call `DevicePolicyHelper.setPackageSuspended(Context, String, boolean)` with `true` only after a package reaches its limit. Normal mode does not depend on its result; device-owner mode may suspend the package in addition to the overlay policy.

- [ ] **Step 7: Replace swallowed launch failures**

Remove app-limit dependence on `BlockActivity.startActivity()` from the foreground service. Log overlay permission and add-view failures with package, cycle key, used milliseconds, and limit minutes. Keep focus-session Activity behavior separate.

- [ ] **Step 8: Run pure tests, `assembleDebug`, and `lintDebug`**

```powershell
& 'D:\Android\Gradle\gradle-8.9\bin\gradle.bat' --no-daemon lintDebug assembleDebug
```

Expected: build succeeds and lint has zero errors.

- [ ] **Step 9: Verification checkpoint**

Record all check counts and lint error count; no Git commit.

---

### Task 5: Reset-Time and Permission UI

**Files:**
- Modify: `app/src/main/java/com/focusguard/app/LimitSettingsActivity.java`
- Modify: `app/src/main/java/com/focusguard/app/MainActivity.java`
- Modify: `app/src/main/java/com/focusguard/app/Ui.java` only if one reusable row helper prevents duplication.

**Interfaces:**
- Consumes `Prefs.getResetMinuteOfDay`, `Prefs.setResetMinuteOfDay`, `LimitCycle`, and Android `Settings.canDrawOverlays`.
- Produces no new cross-task API.

- [ ] **Step 1: Add global reset row**

Place it above the application search box. Display `每日重置时间  HH:mm`, default `00:00`. Use `TimePickerDialog` in 24-hour mode.

- [ ] **Step 2: Confirm the immediate-recalculation warning**

After the user selects a different time, show:

```text
修改后将立即按新时间重新计算当前限额周期，部分应用可能解除封锁或立即达到限额。
```

Only the positive confirmation saves the minute, computes the new key with `LimitCycle.key(System.currentTimeMillis(), selectedMinute, TimeZone.getDefault())`, calls `Prefs.retainBlockedCycle` with that key, syncs `ProtectionService`, and refreshes the list.

- [ ] **Step 3: Replace the ambiguous app badge**

Calculate and render exactly one of:

```text
未设置
保护中
今日已用完
权限失效
```

Use cycle-based usage, not `startOfTodayMillis`. “今日已用完” requires `PolicyRules.isDailyLimitReached`. “权限失效” takes precedence whenever at least one limit exists but use access, accessibility, or overlay permission is missing.

- [ ] **Step 4: Add overlay permission health and repair action to MainActivity**

Display independent rows for use access, accessibility, and `显示在其他应用上层`. The overlay row launches `Settings.ACTION_MANAGE_OVERLAY_PERMISSION` with a package URI where supported and falls back to the general overlay settings screen.

- [ ] **Step 5: Keep OEM settings wording truthful**

Show self-start/background/battery guidance as device-specific instructions rather than a green “enabled” state the app cannot reliably verify.

- [ ] **Step 6: Build and inspect UI on the emulator**

Install the debug APK, open both screens, and save screenshots showing the reset row, three permission states, and distinct app badges.

- [ ] **Step 7: Verification checkpoint**

Record screenshot paths and build status; no Git commit.

---

### Task 6: Lifecycle, Boot, Notification, and Task-Removal Resilience

**Files:**
- Modify: `app/src/main/java/com/focusguard/app/ProtectionService.java`
- Modify: `app/src/main/java/com/focusguard/app/BootReceiver.java`
- Modify: `app/src/main/AndroidManifest.xml`
- Modify: `app/src/main/java/com/focusguard/app/MainActivity.java`

**Interfaces:**
- Consumes existing `GuardRuntimePolicy.shouldRun(boolean sessionActive, int limitCount)`.
- Produces notification states `应用限额保护运行中` and `保护权限失效，点击修复`.

- [ ] **Step 1: Assert manifest lifecycle requirements**

Verify `ProtectionService` has `android:stopWithTask="false"` and `BootReceiver` listens for `BOOT_COMPLETED` and `MY_PACKAGE_REPLACED`. Add a test/static check that fails if any are missing.

- [ ] **Step 2: Preserve sticky service semantics**

Keep `START_STICKY`, keep the foreground notification ongoing, and do not stop the service while at least one limit exists even when no focus session is active.

- [ ] **Step 3: Make notification health-aware**

When all required permissions are available, content is `应用限额保护运行中`. When any required permission is missing, content is `保护权限失效，点击修复`, and tapping it opens `MainActivity`. Update only when the health state changes to avoid one notification update per second.

- [ ] **Step 4: Resync on boot and package replacement**

`BootReceiver.onReceive` accepts only the declared two actions, calls `DevicePolicyHelper.reconcileDailyLimits(context)`, then `ProtectionService.sync(context)`. Runtime exceptions are logged and do not crash the receiver.

- [ ] **Step 5: Verify recent-task removal**

On the emulator, capture PID and foreground service state, remove the FocusGuard task from Recents, then confirm the same or restarted process has `ProtectionService isForeground=true`, accessibility remains enabled, and a blocked target is still covered.

- [ ] **Step 6: Verify process recreation without claiming force-stop survival**

Use a non-force-stop process kill where available and confirm `START_STICKY` recreation. Separately document that `am force-stop` intentionally disables normal recovery until user launch and is outside the guarantee.

- [ ] **Step 7: Verification checkpoint**

Save relevant `dumpsys activity services`, `dumpsys accessibility`, and `dumpsys window` excerpts; no Git commit.

---

### Task 7: End-to-End Limit and Reset Verification

**Files:**
- Test artifact: `outputs/focusguard-limit-overlay.png`
- Test artifact: `outputs/focusguard-limit-settings.png`
- Modify production files only if a reproduced failure identifies a root cause; write a failing regression test before each correction.

**Interfaces:**
- Consumes the complete APK built by Tasks 1–6.

- [ ] **Step 1: Install version 1.2.0**

```powershell
& 'D:\Android\Sdk\platform-tools\adb.exe' install -r app\build\outputs\apk\debug\app-debug.apk
```

Expected: `Success` and `dumpsys package com.focusguard.app` shows version `1.2.0` code `3`.

- [ ] **Step 2: Grant test permissions and verify health**

On the emulator grant usage access, enable the accessibility service through supported test settings, and grant overlay AppOps. Verify `Settings.canDrawOverlays`, accessibility binding, and foreground service state through dumpsys/logcat evidence.

- [ ] **Step 3: Test exact limit crossing**

Set a launchable non-system app to 1 minute after confirming its current-cycle usage is zero or install a small deterministic test target. Keep it foreground until the threshold. Expected within 2 seconds:

- Window `FocusGuardLimitOverlay` exists.
- Screenshot shows the correct app, used duration, limit, next reset, and only `返回桌面`.
- No `BlockActivity` background-start attempt is required.

- [ ] **Step 4: Test other-app freedom**

Press `返回桌面`, open an unlimited app, and confirm the overlay is absent. Reopen the blocked app and confirm the overlay returns within 2 seconds.

- [ ] **Step 5: Test back behavior**

With the overlay visible, press system back. Expected: launcher becomes active; the blocked app is not exposed for continued interaction.

- [ ] **Step 6: Test custom reset**

Set the global reset to two minutes in the future, reconfirm the recalculation warning, and keep the blocked state active before the boundary. At the boundary, expected within 2 seconds: old block cache is invalidated, overlay disappears, and the target begins a new usage cycle.

- [ ] **Step 7: Test recent-task removal**

Remove FocusGuard from Recents and repeat blocked-target launch. Expected: overlay still appears, notification/service remain active, accessibility has no crashed services.

- [ ] **Step 8: Inspect fatal logs**

Search logcat for `FATAL EXCEPTION`, `Protection poll failed`, `Unable to add limit overlay`, accessibility crashes, and background activity launch rejection. Any match related to FocusGuard fails acceptance.

- [ ] **Step 9: Save visual evidence**

Capture final screenshots to the two exact output paths and inspect them for clipping, mojibake, incorrect labels, extra buttons, or exposed target-app controls.

- [ ] **Step 10: Verification checkpoint**

Record timing results for threshold, re-entry, reset, and Recents removal; no Git commit.

---

### Task 8: Version, Documentation, Packaging, and Final Verification

**Files:**
- Modify: `app/build.gradle`
- Modify: `README.md`
- Deliver: `outputs/FocusGuard-debug.apk`
- Deliver: `outputs/FocusGuard-source.zip`

**Interfaces:**
- Consumes the verified app and test artifacts.

- [ ] **Step 1: Update version metadata**

Set:

```gradle
versionCode 3
versionName '1.2.0'
```

- [ ] **Step 2: Update README**

Document the three required system permissions, OEM self-start/battery guidance, global reset semantics, only-Return-Home behavior, persistent notification, recent-task guarantee, and force-stop/uninstall boundary.

- [ ] **Step 3: Run clean final verification without deleting directories**

Do not invoke destructive clean commands. Run:

```powershell
& 'D:\Android\Gradle\gradle-8.9\bin\gradle.bat' --no-daemon lintDebug assembleDebug
```

Then recompile and run every pure-Java test main. Expected: lint zero errors, build success, every check passed.

- [ ] **Step 4: Verify APK identity and signature**

Use `apkanalyzer`/`aapt2`, `apksigner verify --verbose --print-certs`, and SHA-256. Confirm version `1.2.0`, code `3`, v2 signature true, and the installed APK bytes match the delivered APK.

- [ ] **Step 5: Copy the final APK**

Use `Copy-Item` to overwrite only the explicit file:

```powershell
Copy-Item -LiteralPath 'app\build\outputs\apk\debug\app-debug.apk' -Destination '..\FocusGuard-debug.apk' -Force
```

- [ ] **Step 6: Rebuild source archive without bulk deletion**

Create a new explicitly named temporary zip and include source, Gradle configuration, README, design, and plan while excluding `build`, `.gradle`, `.idea`, and `local.properties`. Replace only the explicit final `FocusGuard-source.zip` file; do not recursively remove any directory.

- [ ] **Step 7: Final evidence summary**

Report APK path, source path, screenshot paths, SHA-256, signature certificate SHA-256, version, lint result, pure-test check counts, emulator API, exact-crossing timing, reset timing, recent-task result, and ordinary-mode limitations.

- [ ] **Step 8: Final checkpoint**

No Git commit is performed because the project is not a Git repository. Preserve all implementation and verification artifacts under `outputs`.
