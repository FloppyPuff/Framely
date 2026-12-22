# AGENTS.md — 帧律 (Framely) 仓库开发规范

> 适用范围：Framely 仓库根目录（包名 `com.framely.android`）  
> 目标设备：OPPO Find X10（`PMW110` / Android 17 SDK 37 / ColorOS 17）  
> 当前进度与未提交状态见 [STATUS.md](STATUS.md)。

---

## 1. 项目定位与核心原则

- **纯本地、零权限依赖、无网络**：Manifest 严禁引入 `INTERNET` 权限；所有锁帧、遥测、诊断日志均为本机离线运行。
- **不新增第三方依赖**：仅使用现有 AndroidX / Compose / Coroutines 依赖与仓内 LinenUI 组件。
- **中文优先、视觉一致**：四套主题（雾紫 / 黑白 × 浅色 / 深色）统一复用 LinenUI token 与组件，不破坏暖启动与现有动效质感。
- **真机实证优先**：ColorOS 17 对后台进程、通知与刷新率裁决有大量厂商定制行为，任何锁帧/生命周期结论必须经 PMW110 真机 `dumpsys oplusscreenmode` 核验，不得仅凭 AOSP 文档臆断。

---

## 2. 核心架构与底层铁律

### 2.1 OPLUS Binder 通道（`core/OplusScreenModeBridge.kt` / `core/FindX10Profile.kt`）

直连系统服务 `oplusscreenmode`（`com.oplus.screenmode.IOplusScreenMode`），优先反射 `$Stub` 交易码，失败回退 PMW110 已验证码表：

| 通道 | 方法 | fallback tx | 优先级 / 语义 |
|---|---|---:|---|
| 70 级兜底 | `requestMemcRefreshRate(open, rateId)` | 21 | 无 token 持久投票（安全网） |
| 70 级备用 | `requestRefreshRateWithToken(open, rateId, token?)` | 13 | 支持 `token = null` 或非空 |
| 140 级标准 | `enterPSModeOnRateWithToken(enter, rateId, token?)` | 16 | 定频锁 `[Hz, Hz]`，void 返回 |
| 150 级强力 | `requestNearFlashWithToken(enter, rateId, token?)` | 31 | 抑制 ADFR（须叠加 140 级定频锁，否则单调 `[90, 144]` 会被默认 `120Hz` 窗口拉回） |
| 按应用 pin | `requestGameRefreshRate(pkg, rateId)` | 12 | 按包名覆写（`rateId = 0` 释放） |

`rateId` 映射：`0=AUTO`、`1=90Hz`、`2=60Hz`、`3=120Hz`、`4=144Hz`。

**无令牌持久锁定铁律（v1.0.6 起）**：
- `oplus-services.jar`（`OplusRefreshRatePolicyImpl`）在写入 140 / 150 级投票后才执行 `if (token != null) getOrCreateDeathRecipient(140).relink(token)`。
- **默认传 `token = null`**：三层投票（70 + 140 + 150）脱离 App 进程生命周期常驻 `system_server`，零通知、零后台服务、强杀进程也不掉锁。
- **写前必解绑**：下发无令牌锁或释放全部锁前，必须先以非空 `processToken` 调一次 `releaseAllGlobal(processToken)`，确保触发服务端 `DeathRecipient.unlinkDeath()`，防止历史进程/旧模式残留死亡回调在进程退出时误清 140 级锁。
- **容错回退**：仅当未来系统更新拒绝 `token = null` 时，自动回退非空令牌并拉起 `HzKeepAliveService`；普通情况下不要恢复非空 token 绑定。

### 2.2 状态协调与服务边界

- **`core/HzOrchestrator.kt`**：所有锁帧、省电暂停/恢复、前台覆盖、自检探测的唯一 `@Synchronized` 协调入口。
  - `pausedByPowerSave` 持久化于 `HzPrefsStore`，跨进程可见。
  - `probeGlobalLock`（自检临时探测）刻意使用非空 `processToken`，确保若自检中途崩溃可由系统自动回收临时投票；`endProbe` 恢复正式无令牌持久锁。
- **`service/HzKeepAliveService.kt`**：
  - 仅在用户主动开启「显示常驻通知」或处于令牌回退模式时运行（`FOREGROUND_SERVICE_TYPE_SPECIAL_USE`）。
  - **禁止在 `onDestroy()` 中撤销无令牌持久锁**；只有当前锁定确实由该 `serviceToken` 持有（回退模式）时才清理对应 token。
- **`service/AppSwitchAccessibilityService.kt`**：可选无障碍服务，仅监听 `typeWindowStateChanged` 做按应用切换，不读取窗口内容，严禁滥用为隐蔽保活手段。

### 2.3 不可随意修改的历史标识

以下名称属于已持久化配置或系统通知渠道标识，严禁随意改名（会破坏覆盖升级兼容）：
- SharedPreferences：`findx10_hz_prefs`
- 通知渠道：`findx10_hz_lock_channel`、`findx10_hz_lock_keepalive`
- 通知 ID：`10144`
- ProGuard keep：`com.framely.android.core.OplusScreenModeBridge`

### 2.4 Compose / LinenUI 与图形栈红线

- **PMW110 走 Skia Vulkan 渲染**：所有模态弹窗（`PerAppHelpDialog`、`RefreshSelfTestDialog`、`RestoreDefaultDialog`、`UsageLogDialog`）必须放在 `MainActivity` 中 `cadenceGlassSource` **之外的同级兄弟浮层区**，绝不可嵌套进 `HorizontalPager` 或玻璃采样源子树内（否则触发 `RenderNode::prepareTreeImpl` 自引用崩溃）。
- **被动遥测**：`LiveRefreshMonitor` 使用 `Window.OnFrameMetricsAvailableListener`，仅在 `LifecycleResumeEffect` 前台期间启停，禁止改回自续 `Choreographer` 循环。
- **动画收敛**：不可见弹窗/隐藏页面不得运行无限动画。

---

## 3. 构建、测试与真机验证

### 3.1 环境硬约束

- **JDK**：必须使用 Android Studio 自带 JBR（内置完整 `jlink.exe`），**严禁使用缺少 `jlink.exe` 的 IntelliJ IDEA JBR**（在 `compileSdk 37` 会报错）。
- **SDK / Build-Tools**：Android SDK `compileSdk 37` / `build-tools 37.0.0`。
- **离线 Gradle**：网络受限时可直接使用本地缓存 Gradle 9.8.1 + `--offline`。

### 3.2 常用命令（PowerShell 7 / `pwsh`）

```powershell
# 1. 全量单测 + Debug 构建
$env:JAVA_HOME = "<Android-Studio-JBR>"
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug --console=plain

# 2. R8 Release + zipalign + 签名（沿用原签名 keystore 保证可覆盖安装）
.\gradlew.bat :app:assembleRelease --console=plain
$bt = "<ANDROID_SDK>\build-tools\37.0.0"
$src = "app\build\outputs\apk\release\app-release-unsigned.apk"
$aligned = "$env:TEMP\framely-r8-sign\Framely-vNext-aligned.apk"
$out = "$env:TEMP\framely-r8-sign\Framely-vNext.apk"
& "$bt\zipalign.exe" -p -f 4 $src $aligned
& "$bt\apksigner.bat" sign --ks "<KEYSTORE_PATH>" --out $out $aligned
& "$bt\apksigner.bat" verify --print-certs $out
(Get-FileHash $out -Algorithm SHA256).Hash
```

### 3.3 真机验收必查项（PMW110）

```powershell
# 覆盖安装（需手机解锁，锁屏会报 -99）
adb install -r $out

# 强杀验证（关闭常驻通知 + 144Hz 防静止降频下，强停进程回桌面后三层投票仍须全部在位）
adb shell am force-stop com.framely.android
adb shell input keyevent 3
adb shell 'echo "PID=$(pidof com.framely.android)"; dumpsys oplusscreenmode | grep -E "current mode=|mCurrentPickRate=|disableAdfr:|mActiveVotes|PRIORITY_NEAR_FLASH|PRIORITY_RATING_TEST|PRIORITY_MEMC" | head -n 15'
```

- 切回「自动」后须复核 `mActiveVotes` 清空且 `disableAdfr: false`。
- 无线调试时若手机显示 `198.18.0.1`，先暂时关闭手机 VPN/代理以获取真实局域网 IP。

---

## 4. 提交与发布规范

- **禁止提交敏感/临时文件**：`local.properties`、`*.keystore`、构建 APK、以及包含个人设备数据的运行日志（如 `docs/handoff/logs/*.json`）推送公开仓库前必须先清理或经用户确认。
- **版本号与文档同步**：每次面向用户的行为/文案/策略变更，须同步递增 `app/build.gradle.kts` 的 `versionCode` / `versionName`，并更新 [STATUS.md](STATUS.md)（发布时同步更新 `README.md` 与局域网分发站 `meta.json`）。
- **远端写操作需确认**：`git commit` / `git push` / `gh release create` 等写操作须经用户明确确认后执行。
