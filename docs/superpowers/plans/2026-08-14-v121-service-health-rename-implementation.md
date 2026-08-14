# FocusGuard 1.2.1 Service Health, Rename, and Capybara Icon Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Ship FocusGuard 1.2.1 with accurate three-state accessibility-service health, the Chinese display name “专注度卫士”, a cartoon capybara launcher icon, refreshed screenshots, and a verified GitHub prerelease.

**Architecture:** A pure Java `AccessibilityServiceHealth` maps the persisted accessibility toggle and live service connection into three states. An Android-only `AccessibilityAccess` adapter reads the secure enabled-component list and the in-process connection, while existing Activities consume the shared result. The package identity and storage remain unchanged; deterministic density-specific launcher images are derived from the committed ImageGen master.

**Tech Stack:** Android Java 17, Android SDK 35, Gradle 8.9, plain-Java main-method tests, ADB/emulator, PowerShell `System.Drawing`, Git/GitHub CLI.

## Global Constraints

- Keep `applicationId` and Java package `com.focusguard.app` unchanged.
- Keep the English project/repository name `FocusGuard` unchanged.
- Use Chinese display name `专注度卫士` everywhere in the current tree.
- Set `versionCode 4` and `versionName '1.2.1'`.
- Do not add `android.permission.INTERNET`, analytics, crash upload, OEM-private permissions, or automatic accessibility authorization.
- Treat `Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES` as the persisted toggle signal and `FocusAccessibilityService.isConnected()` as the live connection signal.
- Keep all work in the isolated `feature/v121-service-health-rename` worktree until integration.
- Publish through a PR; do not delete the branch or worktree automatically.
- Publish `FocusGuard-v1.2.1-debug.apk` as a prerelease asset only after the PR is merged.

---

### Task 1: Add the test-driven accessibility health model

**Files:**
- Create: `app/src/main/java/com/focusguard/app/AccessibilityServiceHealth.java`
- Create: `app/src/test/java/com/focusguard/app/AccessibilityServiceHealthTest.java`

**Interfaces:**
- Produces: `AccessibilityServiceHealth.State evaluate(boolean enabledInSettings, boolean connected)`.
- Produces: `State.needsUserAction()` for UI action availability.
- State precedence: a live connection is `RUNNING` even if the persisted list is momentarily stale.

- [ ] **Step 1: Write the failing test**

```java
package com.focusguard.app;

public final class AccessibilityServiceHealthTest {
    private static int checks;

    public static void main(String[] args) {
        mapsPersistedAndLiveSignals();
        runningIsTheOnlyActionFreeState();
        System.out.println("AccessibilityServiceHealthTest: " + checks + " checks passed");
    }

    private static void mapsPersistedAndLiveSignals() {
        check(AccessibilityServiceHealth.evaluate(false, false)
                        == AccessibilityServiceHealth.State.DISABLED,
                "off and disconnected must be disabled");
        check(AccessibilityServiceHealth.evaluate(true, false)
                        == AccessibilityServiceHealth.State.DISCONNECTED,
                "enabled without a live binding must be disconnected");
        check(AccessibilityServiceHealth.evaluate(true, true)
                        == AccessibilityServiceHealth.State.RUNNING,
                "enabled and connected must be running");
        check(AccessibilityServiceHealth.evaluate(false, true)
                        == AccessibilityServiceHealth.State.RUNNING,
                "a live binding must win over a stale settings snapshot");
    }

    private static void runningIsTheOnlyActionFreeState() {
        check(AccessibilityServiceHealth.State.DISABLED.needsUserAction(),
                "disabled state needs user action");
        check(AccessibilityServiceHealth.State.DISCONNECTED.needsUserAction(),
                "disconnected state needs user action");
        check(!AccessibilityServiceHealth.State.RUNNING.needsUserAction(),
                "running state needs no user action");
    }

    private static void check(boolean condition, String message) {
        checks++;
        if (!condition) throw new AssertionError(message);
    }
}
```

- [ ] **Step 2: Run the test compilation and verify RED**

Run:

```powershell
gradle compileDebugUnitTestJavaWithJavac --console=plain
```

Expected: compilation fails with `cannot find symbol AccessibilityServiceHealth`. This failure proves the test exercises the missing production contract.

- [ ] **Step 3: Implement the minimal health model**

```java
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
```

- [ ] **Step 4: Verify GREEN using the real compiled class**

Run:

```powershell
gradle compileDebugUnitTestJavaWithJavac --console=plain
$main = (Resolve-Path 'app/build/intermediates/javac/debug/compileDebugJavaWithJavac/classes').Path
$tests = (Resolve-Path 'app/build/intermediates/javac/debugUnitTest/compileDebugUnitTestJavaWithJavac/classes').Path
java -cp "$main;$tests" com.focusguard.app.AccessibilityServiceHealthTest
```

Expected: `AccessibilityServiceHealthTest: 7 checks passed`.

- [ ] **Step 5: Run the mutation check**

Temporarily reason through these mutations without committing them: swap `DISABLED` and `DISCONNECTED`; ignore `connected`; make every state require an action. Confirm at least one of the seven assertions would fail for each mutation.

- [ ] **Step 6: Commit the health model**

```powershell
git add -- app/src/main/java/com/focusguard/app/AccessibilityServiceHealth.java app/src/test/java/com/focusguard/app/AccessibilityServiceHealthTest.java
git commit -m "Add accessibility service health states"
```

---

### Task 2: Integrate persisted-toggle and live-connection states into the UI

**Files:**
- Create: `app/src/main/java/com/focusguard/app/AccessibilityAccess.java`
- Modify: `app/src/main/java/com/focusguard/app/MainActivity.java:31-438`
- Modify: `app/src/main/java/com/focusguard/app/LimitSettingsActivity.java:382-410`

**Interfaces:**
- Consumes: `AccessibilityServiceHealth.evaluate(boolean, boolean)` from Task 1.
- Produces: `AccessibilityAccess.isEnabledInSettings(Context)` and `AccessibilityAccess.currentState(Context)`.
- UI status text: `未开启`, `已开启但未运行`, `已运行`.

- [ ] **Step 1: Add the Android boundary adapter**

Implement `AccessibilityAccess` with these rules:

```java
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
```

The adapter parses flattened components; do not use substring matching because similarly named packages would create false positives.

- [ ] **Step 2: Add a dedicated accessibility status row to `MainActivity`**

Keep `addPermissionRow(...)` unchanged for ordinary binary permissions. Replace the accessibility call in `buildPermissionCard()` with `addAccessibilityPermissionRow(card)`.

The dedicated method must map states as follows:

```java
private void addAccessibilityPermissionRow(LinearLayout parent) {
    AccessibilityServiceHealth.State state = AccessibilityAccess.currentState(this);
    String status;
    String detail;
    String actionLabel;
    int background;
    int foreground;
    if (state == AccessibilityServiceHealth.State.RUNNING) {
        status = "已运行";
        detail = "识别前台应用并显示拦截页";
        actionLabel = "已运行";
        background = Color.rgb(232, 245, 233);
        foreground = Ui.SUCCESS;
    } else if (state == AccessibilityServiceHealth.State.DISCONNECTED) {
        status = "已开启但未运行";
        detail = "系统开关仍开启，请关闭后重新开启";
        actionLabel = "修复";
        background = Color.rgb(255, 235, 238);
        foreground = Ui.DANGER;
    } else {
        status = "未开启";
        detail = "开启后才能识别并拦截受限应用";
        actionLabel = "去开启";
        background = Ui.BRAND_SOFT;
        foreground = Ui.BRAND_DARK;
    }

    LinearLayout row = new LinearLayout(this);
    row.setOrientation(LinearLayout.HORIZONTAL);
    row.setGravity(Gravity.CENTER_VERTICAL);
    LinearLayout textColumn = new LinearLayout(this);
    textColumn.setOrientation(LinearLayout.VERTICAL);
    textColumn.addView(Ui.text(this, "应用拦截服务", 16, Ui.TEXT, true));
    textColumn.addView(Ui.text(this, status + " · " + detail, 12, Ui.MUTED, false),
            Ui.matchWrap(this, 3));
    row.addView(textColumn, Ui.weighted(1));
    Button action = Ui.button(this, actionLabel, background, foreground);
    action.setMinWidth(Ui.dp(this, 86));
    action.setEnabled(state.needsUserAction());
    action.setOnClickListener(v -> {
        if (state == AccessibilityServiceHealth.State.DISABLED) {
            showAccessibilityDisclosure();
        } else if (state == AccessibilityServiceHealth.State.DISCONNECTED) {
            showAccessibilityRepairHelp();
        }
    });
    row.addView(action);
    parent.addView(row, Ui.matchWrap(this, 18));
}
```

Use the existing `Ui.text`, `Ui.button`, `Ui.weighted`, and `Ui.matchWrap` helpers; do not introduce a new UI framework.

- [ ] **Step 3: Add one delayed post-settings refresh**

Remove the obsolete accessibility-manager imports (`AccessibilityServiceInfo`, `AccessibilityManager`, and `java.util.List`) and add `android.os.Handler` plus `android.os.Looper`. Add a main-thread `Handler` and a single `Runnable` that calls `render()` only while the Activity is active. In `onResume()`, render immediately, clear any old callback, and schedule one 1,000 ms refresh only when the state is `DISCONNECTED`. In `onPause()`, remove the callback. Do not loop indefinitely.

```java
private static final long ACCESSIBILITY_RECHECK_DELAY_MILLIS = 1_000L;
private final Handler accessibilityStatusHandler = new Handler(Looper.getMainLooper());
private final Runnable accessibilityStatusRefresh = () -> {
    if (!isFinishing() && !isDestroyed()) render();
};
```

Immediately after the existing `render()` call in `onResume()`, add:

```java
accessibilityStatusHandler.removeCallbacks(accessibilityStatusRefresh);
if (AccessibilityAccess.currentState(this)
        == AccessibilityServiceHealth.State.DISCONNECTED) {
    accessibilityStatusHandler.postDelayed(
            accessibilityStatusRefresh, ACCESSIBILITY_RECHECK_DELAY_MILLIS);
}
```

Add this lifecycle cleanup before `render()`:

```java
@Override
protected void onPause() {
    accessibilityStatusHandler.removeCallbacks(accessibilityStatusRefresh);
    super.onPause();
}
```

- [ ] **Step 4: Make lock-start readiness use the live state**

In `requestStart()`, treat any state other than `RUNNING` as unavailable unless device-owner strict mode is active. For `DISABLED`, show the existing disclosure action. For `DISCONNECTED`, change the positive action to “修复” and open `showAccessibilityRepairHelp()`. Keep “软锁体验” available.

Update `limitProtectionReady()` to require `AccessibilityAccess.currentState(this) == RUNNING` rather than the old private helper. Remove `MainActivity.isAccessibilityEnabled()` after all call sites have migrated.

- [ ] **Step 5: Align `LimitSettingsActivity` with the shared state**

Use `AccessibilityAccess.currentState(this)` in `protectionReady()`, `missingProtectionText()`, and `openMissingProtectionSetting()`.

- `DISABLED`: `需要开启“应用拦截服务”`.
- `DISCONNECTED`: `“应用拦截服务”已开启但未运行，请关闭后重新开启`.
- Both action states open `Settings.ACTION_ACCESSIBILITY_SETTINGS`.
- `RUNNING` proceeds to the overlay check.

- [ ] **Step 6: Compile and run all repository test entry points**

Run:

```powershell
gradle compileDebugUnitTestJavaWithJavac --console=plain
$main = (Resolve-Path 'app/build/intermediates/javac/debug/compileDebugJavaWithJavac/classes').Path
$tests = (Resolve-Path 'app/build/intermediates/javac/debugUnitTest/compileDebugUnitTestJavaWithJavac/classes').Path
$classes = @(
  'AccessibilityServiceHealthTest', 'BlockedCycleRegistryTest', 'LimitCycleTest',
  'LimitInterceptionPolicyTest', 'LimitProtectionHealthTest', 'LimitStatusTest',
  'ProtectionRuntimeTest', 'UsageEventCounterTest'
)
foreach ($name in $classes) {
  java -cp "$main;$tests" "com.focusguard.app.$name"
  if ($LASTEXITCODE -ne 0) { throw "$name failed" }
}
```

Expected: eight test entry points and 54 total checks pass.

- [ ] **Step 7: Commit the Android integration**

```powershell
git add -- app/src/main/java/com/focusguard/app/AccessibilityAccess.java app/src/main/java/com/focusguard/app/MainActivity.java app/src/main/java/com/focusguard/app/LimitSettingsActivity.java
git commit -m "Show live accessibility service health"
```

---

### Task 3: Rename the app, bump 1.2.1, and install the capybara icon

**Files:**
- Modify: `app/src/main/res/values/strings.xml:3-5`
- Modify: `app/src/main/java/com/focusguard/app/MainActivity.java`
- Modify: `app/src/main/java/com/focusguard/app/ProtectionService.java:278`
- Modify: `app/build.gradle:13-14`
- Modify: `app/src/main/AndroidManifest.xml:34-35`
- Create: `app/src/main/res/mipmap-mdpi/ic_launcher.png`
- Create: `app/src/main/res/mipmap-hdpi/ic_launcher.png`
- Create: `app/src/main/res/mipmap-xhdpi/ic_launcher.png`
- Create: `app/src/main/res/mipmap-xxhdpi/ic_launcher.png`
- Create: `app/src/main/res/mipmap-xxxhdpi/ic_launcher.png`
- Modify: `README.md`
- Modify: `docs/superpowers/specs/2026-08-14-app-limit-overlay-design.md`
- Consume: `docs/images/capybara-icon-master.png`

**Interfaces:**
- Produces: Android launcher resource `@mipmap/ic_launcher` at every density.
- Preserves: `com.focusguard.app`, signing identity, and local preferences.

- [ ] **Step 1: Verify the current tree fails the rename/version acceptance gate**

Run:

```powershell
rg -n '专注守门' app/src README.md docs/superpowers/specs
rg -n "versionCode 3|versionName '1.2.0'" app/build.gradle
```

Expected: both commands return matches. This establishes the pre-change state for the rename and version acceptance checks.

- [ ] **Step 2: Replace current user-visible Chinese branding**

Use `apply_patch` to change all current-tree occurrences of the old Chinese brand to `专注度卫士` in strings, Activities, notification title, README, and the earlier design spec. Keep `FocusGuard` and `com.focusguard.app` unchanged.

Set:

```xml
<string name="app_name">专注度卫士</string>
<string name="accessibility_label">专注度卫士 · 应用拦截服务</string>
```

- [ ] **Step 3: Bump the Android version**

Set in `app/build.gradle`:

```groovy
versionCode 4
versionName '1.2.1'
```

- [ ] **Step 4: Generate density-specific launcher images from the committed master**

Use deterministic high-quality downsampling; do not regenerate the character:

```powershell
Add-Type -AssemblyName System.Drawing
$source = [System.Drawing.Image]::FromFile((Resolve-Path 'docs/images/capybara-icon-master.png'))
$targets = [ordered]@{
  'app/src/main/res/mipmap-mdpi/ic_launcher.png' = 48
  'app/src/main/res/mipmap-hdpi/ic_launcher.png' = 72
  'app/src/main/res/mipmap-xhdpi/ic_launcher.png' = 96
  'app/src/main/res/mipmap-xxhdpi/ic_launcher.png' = 144
  'app/src/main/res/mipmap-xxxhdpi/ic_launcher.png' = 192
}
try {
  foreach ($entry in $targets.GetEnumerator()) {
    $directory = Split-Path -Parent $entry.Key
    if (-not (Test-Path -LiteralPath $directory)) {
      New-Item -ItemType Directory -Path $directory | Out-Null
    }
    $bitmap = New-Object System.Drawing.Bitmap($entry.Value, $entry.Value)
    $graphics = [System.Drawing.Graphics]::FromImage($bitmap)
    try {
      $graphics.InterpolationMode = [System.Drawing.Drawing2D.InterpolationMode]::HighQualityBicubic
      $graphics.SmoothingMode = [System.Drawing.Drawing2D.SmoothingMode]::HighQuality
      $graphics.PixelOffsetMode = [System.Drawing.Drawing2D.PixelOffsetMode]::HighQuality
      $graphics.DrawImage($source, 0, 0, $entry.Value, $entry.Value)
      $bitmap.Save((Join-Path (Resolve-Path $directory) (Split-Path -Leaf $entry.Key)),
          [System.Drawing.Imaging.ImageFormat]::Png)
    } finally {
      $graphics.Dispose()
      $bitmap.Dispose()
    }
  }
} finally {
  $source.Dispose()
}
```

- [ ] **Step 5: Point the Manifest and README at the new icon**

Change both `android:icon` and `android:roundIcon` to `@mipmap/ic_launcher`. Add this image above the README title inside the centered header:

```html
<img src="docs/images/capybara-icon-master.png" width="128" alt="专注度卫士水豚图标">
```

- [ ] **Step 6: Verify branding, identity, version, and icon dimensions**

Run:

```powershell
$old = rg -n '专注守门' app/src README.md docs/superpowers/specs
if ($LASTEXITCODE -eq 0) { $old; throw 'Old current-tree Chinese brand remains' }
rg -n "applicationId 'com.focusguard.app'|versionCode 4|versionName '1.2.1'" app/build.gradle
rg -n 'android.permission.INTERNET' app/src
if ($LASTEXITCODE -eq 0) { throw 'Unexpected INTERNET permission' }
Add-Type -AssemblyName System.Drawing
$expected = @{mdpi=48; hdpi=72; xhdpi=96; xxhdpi=144; xxxhdpi=192}
foreach ($density in $expected.Keys) {
  $path = "app/src/main/res/mipmap-$density/ic_launcher.png"
  $image = [System.Drawing.Image]::FromFile((Resolve-Path $path))
  try {
    if ($image.Width -ne $expected[$density] -or $image.Height -ne $expected[$density]) {
      throw "Wrong icon size: $path"
    }
  } finally { $image.Dispose() }
}
```

Expected: no old-brand or INTERNET matches; package identity is unchanged; version and five icon sizes are exact.

- [ ] **Step 7: Build and commit the rename/icon change**

```powershell
gradle lintDebug assembleDebug --console=plain
git add -- app/build.gradle app/src/main/AndroidManifest.xml app/src/main/java/com/focusguard/app/MainActivity.java app/src/main/java/com/focusguard/app/ProtectionService.java app/src/main/res README.md docs/images/capybara-icon-master.png docs/superpowers/specs
git commit -m "Rename app and add capybara launcher icon"
```

---

### Task 4: Install, manually verify, and refresh screenshots

**Files:**
- Modify: `docs/images/focusguard-home.png`
- Modify: `docs/images/focusguard-session.png`
- Modify: `docs/images/focusguard-limit-settings.png`
- Modify: `docs/images/focusguard-limit-overlay.png`

**Interfaces:**
- Consumes: `app/build/outputs/apk/debug/app-debug.apk` from Task 3.
- Produces: four privacy-reviewed 1080×2400 README screenshots.

- [ ] **Step 1: Start or select the ordinary Android 35 emulator**

First run `adb devices -l`. If no device is attached, select the configured ordinary-mode AVD without naming it in repository documentation:

```powershell
$avd = emulator -list-avds | Where-Object { $_ -match 'Ordinary' -and $_ -notmatch 'Owner|Strict' } | Select-Object -First 1
if ([string]::IsNullOrWhiteSpace($avd)) { throw 'No ordinary-mode AVD is available' }
Start-Process -FilePath (Get-Command emulator).Source -ArgumentList "@$avd"
adb wait-for-device
```

Use a visible emulator window because the UI and icon require human visual inspection.

- [ ] **Step 2: Install as an in-place update and verify package identity**

```powershell
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell dumpsys package com.focusguard.app | Select-String 'versionCode|versionName'
```

Expected: one existing package `com.focusguard.app`, `versionCode=4`, `versionName=1.2.1`; existing preferences remain present.

- [ ] **Step 3: Verify the three health states**

Using the emulator UI:

1. Service switch off: homepage shows `未开启 · ...` and action `去开启`.
2. Enable service and return: the row becomes `已运行` immediately or after the single delayed refresh.
3. Disable service: the row returns to `未开启`.
4. If a settings-enabled/live-disconnected state can be reproduced through process termination, verify `已开启但未运行` and `修复`. If the system immediately rebinds, record that the pure test covers this branch and do not claim a UI reproduction.

Use `adb shell dumpsys accessibility` and filtered `adb logcat` to distinguish enabled, bound, and crashed states. Do not collect unrelated device logs.

- [ ] **Step 4: Verify recents removal and limit interception**

Configure an ordinary test application for 1 minute, reach the limit, and verify:

1. The overlay contains only `返回桌面`.
2. Other apps remain usable.
3. Reopening the blocked app immediately restores the overlay.
4. Swiping the app task from Recents does not remove the foreground protection notification or interception.

- [ ] **Step 5: Verify launcher icon masks and small-size clarity**

Inspect the home-screen icon under the emulator launcher mask. Confirm the capybara ears, face, and shield remain recognizable and no black corners appear. Also inspect `mipmap-mdpi/ic_launcher.png` with `view_image` at native 48×48 scale.

- [ ] **Step 6: Capture the four approved ordinary-mode screens**

Capture each approved screen explicitly, using the same single temporary device file and removing it after every pull:

```powershell
$targets = @(
  'docs/images/focusguard-home.png',
  'docs/images/focusguard-session.png',
  'docs/images/focusguard-limit-settings.png',
  'docs/images/focusguard-limit-overlay.png'
)
foreach ($target in $targets) {
  Read-Host "Navigate the emulator to the approved screen for $target, then press Enter"
  adb shell screencap -p /sdcard/focusguard-readme.png
  if ($LASTEXITCODE -ne 0) { throw "Screenshot failed for $target" }
  adb pull /sdcard/focusguard-readme.png $target
  if ($LASTEXITCODE -ne 0) { throw "Pull failed for $target" }
  adb shell rm /sdcard/focusguard-readme.png
  if ($LASTEXITCODE -ne 0) { throw "Device cleanup failed for $target" }
}
```

Do not include device-owner strict-mode screens.

- [ ] **Step 7: Visually inspect and validate all screenshots**

Use `view_image` on each local PNG. Confirm correct Chinese name, no accounts or personal apps, no device serial, no computer path, and correct screen content. Verify each image is exactly 1080×2400.

- [ ] **Step 8: Commit the verified screenshots**

```powershell
git add -- docs/images/focusguard-home.png docs/images/focusguard-session.png docs/images/focusguard-limit-settings.png docs/images/focusguard-limit-overlay.png
git commit -m "Refresh v1.2.1 app screenshots"
```

---

### Task 5: Run release gates, publish the PR, merge, and create v1.2.1

**Files:**
- Verify: all changed source, test, resource, document, and image files
- Produce outside Git tracking: `FocusGuard-v1.2.1-debug.apk`

**Interfaces:**
- Consumes: verified feature branch and merged `main`.
- Produces: GitHub PR, tag `v1.2.1`, prerelease, APK asset, and SHA-256.

- [ ] **Step 1: Run the complete local verification gate**

Invoke `superpowers:verification-before-completion`, then run fresh:

```powershell
gradle testDebugUnitTest lintDebug assembleDebug --console=plain
git diff --check main...HEAD
git status --short --branch
```

Run the eight repository test entry points from Task 2 and confirm 54 total checks. Re-run the old-brand, package identity, INTERNET permission, icon dimension, screenshot dimension, README image-reference, and privacy scans from Tasks 3 and 4.

- [ ] **Step 2: Verify commit scope before any push**

```powershell
git diff --name-status main...HEAD
git log --oneline main..HEAD
```

Expected scope: health model/adapter/test, two Activities, notification title, version/manifest/resources, two design/plan documents, README, capybara master, five launcher PNGs, and four refreshed screenshots. No keystore, local environment file, AVD data, build output, or machine path may appear.

- [ ] **Step 3: Push and create a draft PR**

Invoke `github:yeet`. Push `feature/v121-service-health-rename` without force and create a draft PR against `main` titled:

```text
Release 1.2.1 with service health and capybara branding
```

The PR body must summarize the three-state fix, rename, icon source, package-identity preservation, test counts, emulator checks, privacy scan, and the fact that APK publishing occurs only after merge.

- [ ] **Step 4: Verify GitHub rendering and request merge confirmation**

Verify with GitHub CLI that the PR is open, draft, mergeable, based on `main`, and contains only the expected files. Use the browser only for visual README/icon/gallery rendering. Keep the PR page open for review and ask the user to confirm merging.

- [ ] **Step 5: Merge without deleting recoverable branches**

After explicit user confirmation:

```powershell
$gh = (Get-Command gh -ErrorAction Stop).Source
$prNumber = (& $gh pr view feature/v121-service-health-rename --repo rosdepc/FocusGuard --json number --jq '.number').Trim()
if ([string]::IsNullOrWhiteSpace($prNumber)) { throw 'PR number was not returned' }
& $gh pr ready $prNumber --repo rosdepc/FocusGuard
if ($LASTEXITCODE -ne 0) { throw 'Marking PR ready failed' }
& $gh pr merge $prNumber --repo rosdepc/FocusGuard --squash --subject "Release 1.2.1 with service health and capybara branding"
if ($LASTEXITCODE -ne 0) { throw 'PR merge failed' }
```

Use the actual PR number returned by `gh pr create`; do not guess it. Do not pass `--delete-branch`. Fetch `origin/main` and verify it equals the PR merge commit.

- [ ] **Step 6: Build the release asset from merged main**

Fast-forward the clean main worktree, then run:

```powershell
gradle clean testDebugUnitTest lintDebug assembleDebug --console=plain
$releaseDir = Join-Path ([IO.Path]::GetTempPath()) 'FocusGuard-v1.2.1-release'
if (-not (Test-Path -LiteralPath $releaseDir)) {
  New-Item -ItemType Directory -Path $releaseDir | Out-Null
}
$apk = Join-Path $releaseDir 'FocusGuard-v1.2.1-debug.apk'
Copy-Item -LiteralPath 'app/build/outputs/apk/debug/app-debug.apk' -Destination $apk -Force
$sha = (Get-FileHash -Algorithm SHA256 -LiteralPath $apk).Hash
$size = (Get-Item -LiteralPath $apk).Length
```

Confirm the built APK reports package `com.focusguard.app`, version code 4, and version name 1.2.1 using `apkanalyzer` or `aapt dump badging`.

- [ ] **Step 7: Create and verify the v1.2.1 prerelease**

Create release notes containing:

- Chinese rename to `专注度卫士` while retaining `FocusGuard`/package identity.
- New capybara launcher icon.
- Three-state accessibility-service health and repair guidance.
- Ordinary-mode limitations and vivo/OEM process-management caveat.
- Debug-signing/prerelease warning.
- Exact APK byte size and SHA-256 from Step 6.

Build the exact release text in memory from the verified values, then publish without creating an untracked notes file:

```powershell
$gh = (Get-Command gh -ErrorAction Stop).Source
$notes = @"
## FocusGuard v1.2.1（预发布调试版）

- 中文名称更新为“专注度卫士”；英文仓库名与包名 `com.focusguard.app` 保持不变。
- 更换为卡通水豚守护者启动图标。
- 应用拦截服务现在区分“未开启”“已开启但未运行”“已运行”，并提供修复引导。
- 普通模式仍依赖无障碍、悬浮窗、使用情况访问及厂商后台策略；vivo 等系统可能在清理后台后重启服务。
- 此 APK 使用调试签名，仅用于测试，不建议作为正式商店版本分发。

APK size: $size bytes
SHA-256: $sha
"@
& $gh release create v1.2.1 $apk --repo rosdepc/FocusGuard --prerelease --title 'FocusGuard v1.2.1' --notes $notes
if ($LASTEXITCODE -ne 0) { throw 'GitHub prerelease creation failed' }
```

Verify the tag target equals merged `main`, the asset downloads, its byte size matches, and its downloaded SHA-256 equals the published checksum.

- [ ] **Step 8: Report final state without cleanup deletion**

Report PR URL, merge commit, Release URL, APK URL, byte size, SHA-256, 54 repository checks, Gradle result, emulator scope, and any vivo behavior that could not be reproduced. Preserve the feature branch and isolated worktree unless the user explicitly requests cleanup.
