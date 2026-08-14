# 专注守门（FocusGuard）

原生 Android 专注应用 MVP，包含：

- 自定义 1 分钟至 168 小时的专注锁机；
- 每个自然月最多 3 次中途解锁，额度只会在跨月后重置；
- 为任意桌面应用设置每日 1–1440 分钟限额；
- 达到每日限额后只阻止该目标应用，拦截页仅保留“返回桌面”，本周期没有临时解锁入口；
- 所有应用共用一个全局每日重置时间，默认 00:00，可在限额管理页修改；
- 普通模式使用“使用情况访问 + 显示在其他应用上层 + 无障碍服务”完成计时和拦截；
- 可选设备所有者模式使用 Android 锁定任务和应用暂停，提高强制性。

## 构建

1. 安装 Android Studio（JDK 17、Android SDK 35）。
2. 在 Android Studio 中打开本目录，等待 Gradle 同步。
3. 选择 `app` 配置后运行，或执行 `gradle assembleDebug`。
4. 调试 APK 输出在 `app/build/outputs/apk/debug/app-debug.apk`。

工程使用 Android Gradle Plugin 8.7.3、`compileSdk 35`、`minSdk 26`，应用代码不依赖 AndroidX 或其他第三方库。

## 首次使用

在首页依次开启：

1. **使用情况访问**：读取系统提供的应用前台使用时长，用于每日限额。
2. **显示在其他应用上层**：在已超限的目标应用前显示全屏限额页。
3. **应用拦截服务**：只识别当前应用包名，并在需要时显示锁机页或限额页；不读取页面文字、输入内容或通知。

权限由 Android 系统保存，正常重启、关闭应用界面或清空最近任务后不需要重新设置。部分品牌手机还需在系统管家中允许自启动和后台运行；应用首页提供对应入口。

普通模式是面向个人自律的实现。用户仍可通过关闭无障碍服务、强行停止或卸载应用绕过限制，这是 Android 对普通第三方应用的系统边界。

## 系统级严格模式（仅限专用测试设备）

设备所有者模式会启用系统锁定任务，并在应用达到限额后调用系统 API 暂停该应用。只能在全新模拟器，或已恢复出厂且未添加账号的专用设备上配置：

```bash
adb shell dpm set-device-owner com.focusguard.app/.FocusDeviceAdminReceiver
```

不要在主力手机上执行。设备所有者通常需要恢复出厂才能彻底撤销。生产部署应使用 Android Enterprise 的正规配置流程。

## 规则说明

- 中途解锁会立即结束当前专注，并消耗本月 1 次额度；没有撤销操作。
- 每日限额基于设备本地时区的 00:00–当前时间和系统 `UsageStatsManager` 数据。
- 限额页故意不提供“再用几分钟”或当日解锁按钮。
- 拨号界面被列入锁机豁免，用于紧急呼叫。
- 规则保存在本机 `SharedPreferences`，不会备份到云端或随设备迁移。

## 上架注意事项

无障碍 API 的使用需要在 Google Play 商品详情和政策声明中明确披露，并在应用内取得显著同意。本工程已在跳转系统设置前展示用途说明；正式上架前仍需完成 Play Console 的 Accessibility API 声明与隐私政策。

## 当前电脑已安装的 D 盘工具链

以下组件已经安装并验证：

- JDK：`D:\Android\Jdk\temurin-21.0.3`
- Android SDK：`D:\Android\Sdk`
- Gradle 8.9：`D:\Android\Gradle\gradle-8.9`
- Gradle 缓存：`D:\Android\GradleCache`
- AVD 数据：`D:\Android\Avd`
- Android 35 系统镜像：`system-images;android-35;google_apis;x86_64`
- 普通模式 AVD：`FocusGuard_Ordinary_API_35`
- 严格模式 AVD：`FocusGuard_API_35`（已配置为设备所有者）

`JAVA_HOME`、`ANDROID_HOME`、`ANDROID_SDK_ROOT`、`ANDROID_AVD_HOME`、`ANDROID_USER_HOME`、`GRADLE_USER_HOME` 和所需 PATH 均已写入用户环境变量。新开的 PowerShell 会自动加载。

### 重新构建 APK

```powershell
& 'D:\Android\Gradle\gradle-8.9\bin\gradle.bat' `
  -p 'C:\Users\user\Documents\Codex\2026-08-14\new-chat\outputs\FocusGuard' `
  --no-daemon assembleDebug
```

生成文件：

```text
C:\Users\user\Documents\Codex\2026-08-14\new-chat\outputs\FocusGuard\app\build\outputs\apk\debug\app-debug.apk
```

### 启动可视化模拟器

普通模式：

```powershell
& 'D:\Android\Sdk\emulator\emulator.exe' '@FocusGuard_Ordinary_API_35'
```

严格设备所有者模式：

```powershell
& 'D:\Android\Sdk\emulator\emulator.exe' '@FocusGuard_API_35'
```

同一时间只启动其中一个 AVD。当前普通模式 AVD 已安装应用，并配置 Contacts、Camera 每日 1 分钟用于演示限额页。

### 安装最新 APK

```powershell
& 'D:\Android\Sdk\platform-tools\adb.exe' install -r `
  'C:\Users\user\Documents\Codex\2026-08-14\new-chat\outputs\FocusGuard-debug.apk'
```

### 手动验收步骤

1. 在首页开启“使用情况访问”和“应用拦截服务”。
2. 设置 1 分钟锁机并开始，按 Home；普通模式应自动返回锁机页，严格模式应完全忽略 Home。
3. 点击“使用 1 次额度并提前结束”，回到首页后剩余额度应减少 1。
4. 给 Calendar 设置每日 1 分钟，保持 Calendar 在前台；达到阈值后应显示仅含“返回桌面”的限额页。
5. 严格 AVD 中，超额应用还会被 Android 系统标记为 suspended，直接启动会显示管理员阻止页面。

本机实测结果：Gradle 单元测试、`lintDebug`、`assembleDebug` 通过；APK v2 签名验证通过；Android 15 / API 35 安装和冷启动通过；普通锁机 Home 拦截、月度额度递减、限额遮罩、全局重置、最近任务清理后持续保护、权限故障提示与重启恢复均通过。

### 1.2.0 应用限额遮罩与全局重置

- 达到限额时直接覆盖目标应用，不再把普通模式的限额拦截实现为可从最近任务退出的 Activity。
- 限额页只有“返回桌面”按钮，返回键执行相同行为；没有当日临时解锁入口。
- 其他未超限应用不受影响；再次打开已超限应用时会立即重新显示限额页。
- 所有应用共用一个可配置重置时间；到达重置点后封锁自动清除并开始新周期。
- 清空最近任务不会停止前台保护服务；设备重启后会自动恢复监控。
- 缺少使用情况、悬浮窗或无障碍权限时，常驻通知会显示“保护权限失效，点击修复”。

### 1.1.0 后台保护加固

- 锁机开始后，整个 FocusGuard 任务会从最近任务列表隐藏，不能通过快速上划任务卡结束锁机。
- 只要锁机正在进行或至少配置了一个每日限额，`specialUse` 前台保护服务就会持续运行；普通任务卡被上划删除后，监控服务不会随任务停止。
- 使用情况查询在独立工作线程执行，避免阻塞无障碍服务主线程并被系统标记为故障。
- 即使无障碍事件偶尔遗漏，保护服务也会通过 `UsageEvents` 每秒补偿识别当前前台应用。
- 普通模式仍无法抵抗系统“强制停止”、关闭无障碍服务或卸载应用；需要不可绕过时，应使用设备所有者严格模式。

如果 Android 显示“应用拦截服务无法运行”或禁止开启侧载 APK 的无障碍服务：打开“专注守门”的应用信息，点击右上角菜单并选择“允许受限设置”，然后回到无障碍设置重新开启服务。应用首页也提供了“服务显示故障？查看开启步骤”入口。

1.1.0 本机新增实测：Camera 从今日 0 分钟开始持续前台，在累计 1 分钟时自动退出并显示“今日无法解锁”；上划删除 FocusGuard 的普通任务卡后，进程、前台保护服务和无障碍绑定均保持运行，已超限应用仍会立即被拦截。
