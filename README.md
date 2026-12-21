# 帧律 · Framely

> 为 OPPO Find X10（PMW110 / ColorOS 17）打造的极简高刷新率锁定与按应用切换工具。  
> 包名：`com.framely.android` · 基于 Jetpack Compose + LinenUI 设计语言

<p>
  <img src="docs/screenshots/home-light.jpg" width="30%" alt="首页 浅色" />
  <img src="docs/screenshots/apps-light.jpg" width="30%" alt="应用刷新率 浅色" />
  <img src="docs/screenshots/settings-light.jpg" width="30%" alt="设置 浅色" />
</p>
<p>
  <img src="docs/screenshots/home-dark.jpg" width="30%" alt="首页 深色" />
  <img src="docs/screenshots/apps-dark.jpg" width="30%" alt="应用刷新率 深色" />
  <img src="docs/screenshots/settings-dark.jpg" width="30%" alt="设置 深色" />
</p>

## 功能特性

- **全局刷新率锁定**：支持 120Hz 日常 / 144Hz 极速双主档，以及 自动 / 90Hz / 60Hz 快捷切换。
- **三种锁定方式**：温和（低耗兼容）、标准（均衡稳帧）、强力（持续覆写，防止应用强制降帧）。
- **按应用刷新率**：为单个应用设置 `同首页 / 自动 / 60 / 90 / 120 / 144Hz`；开启无障碍服务后可在切换应用时自动生效。
- **推荐档位**：内置常见视频、社交、游戏应用的掉帧提示与推荐档位，支持单个「一键采用」与「一键应用推荐 + 撤销」。
- **实时遥测**：首页展示当前实际刷新率、渲染帧率、分辨率、帧稳占比与实时波形图。
- **刷新率自检**：依次检测 120 / 144 / 60Hz 并读取实际屏幕刷新率，检测完成后自动恢复原档位。
- **系统集成**：快捷设置磁贴、常驻通知、省电模式自动暂停与恢复、开机自动恢复、最近任务隐藏。
- **四套主题**：雾紫 / 黑白 × 浅色 / 深色，支持 `自动（跟随系统）/ 浅色 / 深色` 三档模式；配色与模式偏好均本地持久化。
- **原生质感**：LinenUI 连续圆角、实时毛玻璃底栏、物理弹簧动效、语义触感反馈（`TICK / SEGMENT / CLICK / CONFIRM / REJECT`）。

## 设备与系统要求

| 项目 | 要求 |
| :--- | :--- |
| 目标机型 | OPPO Find X10（`PMW110`），ColorOS 17 / Android 17（API 37） |
| 最低系统 | Android 13（API 33） |
| 编译 SDK | `compileSdk = 37` · `targetSdk = 37` |
| JDK | 21（推荐 Android Studio 自带 JBR） |
| 构建工具 | Gradle Wrapper 9.8.1 · Android Gradle Plugin 9.1.1 |

> 核心锁帧通过 ColorOS 的 `oplusscreenmode` 系统服务实现，仅对 Find X10 / ColorOS 17 验证通过；其他机型或系统版本不保证兼容。

## 构建与安装

```powershell
# 运行 18 个测试类 / 152 项单元测试
.\gradlew.bat :app:testDebugUnitTest

# 构建 Debug APK
.\gradlew.bat :app:assembleDebug

# 输出路径
# app\build\outputs\apk\debug\app-debug.apk

# 安装到已连接设备
adb install -r app\build\outputs\apk\debug\app-debug.apk
```

## 使用说明

1. **首页「帧律」**：点击 120Hz / 144Hz 主卡或底部三段胶囊切换全局刷新率；在「锁定方式」中选择温和 / 标准 / 强力。
2. **应用刷新率**：
   - 点击应用行展开抽屉，选择该应用的刷新率策略；
   - 点击右上角 `?` 查看「同首页 / 自动 / 固定档位」说明；
   - 需要自动切换时，开启系统无障碍服务「帧律 · 自动切换应用刷新率」；
   - 推荐标签（如「视频页易掉到 60Hz」）支持一键应用推荐档位。
3. **设置**：管理功能开关、配色与外观模式、刷新率实时自检、恢复默认设置与设备信息。

### 选项说明

| 选项 | 含义 |
| :--- | :--- |
| 同首页 | 与首页当前全局刷新率保持一致（默认，不写入单独规则） |
| 自动 | 仅在该应用内临时取消锁帧，交由系统动态调节刷新率；退出后恢复首页设置 |
| 固定档位 | 打开该应用时锁定为对应刷新率（60 / 90 / 120 / 144Hz） |

## 权限说明

| 权限 | 用途 |
| :--- | :--- |
| `VIBRATE` | LinenUI 语义触感反馈 |
| `RECEIVE_BOOT_COMPLETED` | 开机后恢复上次的锁帧设置 |
| `QUERY_ALL_PACKAGES` | 读取已安装应用列表，用于按应用配置刷新率 |
| `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_SPECIAL_USE` | 保持锁帧令牌存活的常驻服务 |
| `POST_NOTIFICATIONS` | 显示可选的前台保活通知 |

- 无障碍服务（`AppSwitchAccessibilityService`）仅监听窗口切换事件，不读取页面文本内容。
- 本应用**未声明 `INTERNET` 权限**，无任何网络请求与数据上传。

## 项目结构

```text
app/src/main/java/com/framely/android/
├── MainActivity.kt              # 根壳：Pager、兄弟层实时玻璃、底栏、Toast、弹窗
├── core/
│   ├── FindX10Profile.kt        # 档位/策略定义与推荐应用列表
│   ├── OplusScreenModeBridge.kt # ColorOS oplusscreenmode 零权限 Binder 桥
│   ├── HzOrchestrator.kt        # 三层高可用锁帧编排与自愈
│   ├── LiveRefreshMonitor.kt    # 刷新率与帧率遥测
│   └── HzPrefsStore.kt          # 偏好持久化（含外观配色/模式）
├── service/                     # 快捷磁贴、常驻保活、开机恢复、无障碍监听
└── ui/
    ├── DashboardScreen.kt       # 首页（遥测 Hero、波形图、档位托盘、策略卡）
    ├── PerAppScreen.kt          # 应用刷新率（吸顶筛选、手风琴列表、批量推荐）
    ├── DiagnosticsScreen.kt     # 设置（开关、外观、自检与维护、设备信息）
    ├── HzPrototypeChrome.kt     # 标题栏、状态胶囊、弹窗按钮等原型组件
    ├── TabPagerPageTransition.kt
    ├── components/ / theme/ / motion/ / haptics/ / navigation/  # LinenUI 套件
app/src/test/java/com/framely/android/ui/   # 18 份纯 JVM 回归单测
docs/screenshots/                             # 真机截图
licenses/                                     # OFL 字体许可
```

## 设计与字体许可

- 界面基于私有 **LinenUI** 套件：实时玻璃采样兄弟分层、连续圆角、三档物理弹簧、语义触感与四套配色 Token。
- 内置展示字体 Space Grotesk 与 Google Sans Flex（均遵循 SIL Open Font License 1.1），许可文件见 [`licenses/`](licenses/)。

## 免责声明

本项目为个人设备工具，通过 ColorOS 系统显示服务接口实现刷新率偏好写入，不修改系统分区、不需要 Root 或 Shizuku。不同系统版本可能调整底层接口，使用前请自行评估风险。
