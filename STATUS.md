# STATUS.md — 帧律 (Framely) 项目状态看板

> 最后更新：2026-12-22  
> 当前发布版本：**`v1.0.12`（`versionCode = 13`，独立 Release 签名）**  
> 测试基线：**23 个测试类 / 161 项单元测试全部通过**

---

## 1. 当前核心状态摘要

| 维度 | 状态 | 说明 |
|---|---|---|
| 核心锁帧（70 / 140 / 150 级） | ✅ 真机已验证 | v1.0.6 改用无令牌（`token = null`）持久锁定，彻底攻克“无通知 + 零后台保活” |
| 强杀进程存活验证 | ✅ 通过 | PMW110 上 `am force-stop` 后 PID 为空、服务 0、通知 0，144Hz 三层投票纹丝不动 |
| 干净释放验证 | ✅ 通过 | 切回「自动」后 `mActiveVotes` 彻底清零，`disableAdfr = false`，回落 120Hz |
| 单元测试 | ✅ 161 / 161 | `:app:testDebugUnitTest` 全部绿标（含 `FindX10ProfileTest`、`OnboardingGuideTest`、`AppSwitchAccessibilityServiceTest`、`LinenTokenContrastTest`） |
| R8 Release 构建与签名 | ✅ 已出包并装机 | `Framely-v1.0.12.apk`（4.2 MB），独立 Release 签名，SHA-256 `282F3C796963D2AA3AB1F6519D1083E6D3FA8558BA32725F65B28683C4A464A5` |
| Git / GitHub Release | ✅ 同步发布中 | 随 `v1.0.12` 一并提交并发布 Release |
| 局域网分发站 | ✅ 已同步 | `framely-lan` 已更新为 `Framely-v1.0.12.apk` 与 `meta.json`（v1.0.12，正式签名） |
| 发布签名 | ✅ 独立 Release 密钥 | `v1.0.12` 起使用专用 Release keystore（`keystore.properties` 本地忽略，不入库）；旧测试签名版需卸载重装一次 |
| CI / 仓库卫生 | ✅ 已配置 | GitHub Actions 单测 + Debug 构建；官方仓库优先、OFL 许可随 APK 打包、`.gitattributes` |

---

## 2. 版本演进记录

| 版本 | Code | 核心内容 | 状态 |
|---|---:|---|---|
| v1.0.0 | 1 | 初始版本：PMW110 70/140/150 锁帧、LinenUI 界面、按应用规则、磁贴、开机恢复 | 已发布（GitHub） |
| v1.0.1 | 2 | 修复锁生命周期缺陷、开启 R8 混淆与资源压缩 | 已提交 & 发布（`36c27bb`） |
| v1.0.2 | 3 | 修复温和 70 级锁被 `onDestroy` 误清；省电暂停统一到 Orchestrator 并持久化；新增 `PowerSaveStateReceiver`；自检临时探测无偏好副作用；被动 `FrameMetrics` 遥测；隐藏页停止无限动画 | 已随 v1.0.10 发布（`141befb`） |
| v1.0.3 | 4 | `MainActivity.onResume` 恢复校准；日志细化至 70/140/150 通道级；跳过同状态重复下发 | 已随 v1.0.10 发布（`141befb`） |
| v1.0.4 | 5 | 新增 `AppLog` 环形日志（420 条 / 96KB）、崩溃捕获、设置页「使用日志」查看/复制/清空/导出 JSON（`framely.log.v1`） | 已随 v1.0.10 发布（`141befb`） |
| v1.0.5 | 6 | 引入 `IMPORTANCE_MIN` 静默通知渠道 + `SPECIAL_USE` FGS 解决普通后台 Service 6–13 秒被回收问题（但系统总关通知时仍被 ColorOS 直杀；后由 v1.0.6 无令牌方案取代） | 已随 v1.0.10 发布（`141befb`） |
| v1.0.6 | 7 | 突破：基于 `oplus-services.jar` 字节码发现，改为 `token = null` 无令牌持久锁定（先 `unlinkDeath` 清旧绑，再写 70+140+150）；关闭常驻通知时完全不启服务、零通知、强杀不掉锁；消除自检结束双次下发；补充 PID/通知权限/渠道 importance/`onTaskRemoved`/`onTrimMemory` 日志埋点 | 已随 v1.0.10 发布（`141befb`），真机验证通过 |
| v1.0.7 | 8 | UI 与策略收口（方案二）：移除冗余「温和 70 级」与首页「锁定方式」三选一卡片；设置页「功能」新增「防止静止降频」开关（默认开启 = 150 级抑制 ADFR，关闭 = 140 级允许静止降频省电），兼容迁移旧偏好 | 已随 v1.0.10 发布（`141befb`），真机验证通过 |
| v1.0.8 | 9 | 新增 3 步滑动式初始引导教程（`OnboardingDialog`）：首次启动自动弹出，3 页定高零按钮跳动，设置页支持随时重看 | 已随 v1.0.10 发布（`141befb`），真机验证通过 |
| v1.0.9 | 10 | 面向普通用户的全量文案精修：去除首页/应用页/设置页/弹窗/通知/磁贴与内置提示中的技术术语，统一为简洁易懂的日常中文表达 | 已随 v1.0.10 发布（`141befb`），真机验证通过 |
| **v1.0.10** | **11** | **补全「按应用自动切换」防误划引导说明；扩充 ColorOS 17 系统浮层忽略名单（安全中心/侧边栏/输入法/悬浮球等）；在 `HzApp` 补齐进程级动态 `ACTION_POWER_SAVE_MODE_CHANGED` 监听并完成省电模式真机实测；后续维护清理掉无效的静态 `PowerSaveStateReceiver`** | **已发布（`141befb`，tag `v1.0.10`），真机已装并验收通过** |
| v1.0.11 | 12 | Code Review 遗留项收尾：浅色 warning/success/danger 与弱化文字对比度、`onWarning` token、档位芯片配色、开关关态滑块对比度；`LinenSwitchRow` 改用 `toggleable`，档位卡/应用档位芯片增加 `selectable` 语义；Toast 14dp 圆角与纯白文字；修复弹簧测试临界阻尼 NaN 假通过；新增 6 色票对比度回归测试 | 本地构建（debug 签名），未发布 |
| **v1.0.12** | **13** | **发布工程化：专用 Release keystore 签名配置（`keystore.properties` 本地忽略）、字体 OFL 许可随 APK 打包、README 发布/签名/校验说明、依赖仓库官方源优先、GitHub Actions CI、`.gitattributes`** | **已发布（tag `v1.0.12`），真机已卸载旧版并安装验证** |

---

## 3. v1.0.6 真机实测记录（OPPO Find X10 / PMW110）

- **设备环境**：`PMW110` / Android 17 (SDK 37) / ColorOS `PMW110_17.0.2.301(CN01)`。
- **前提条件**：应用设置 `常驻通知=false`、系统设置 `通知权限=false`、`渠道(常驻=0,静默=0)`、`无障碍=false`。
- **场景 1（下发持久锁）**：
  - 日志：`锁定下发 144 Hz/强力(ultra_150) → 成功：已受理 (void, tx=16)；通道: 70级=成功, 140级=成功, 150级=成功, 模式=无令牌持久`
  - 服务数：`0`；活跃通知数：`0`。
- **场景 2（`am force-stop com.framely.android` 强杀进程 + 回桌面）**：
  - `PID=`（空），服务数 `0`，通知数 `0`；
  - `dumpsys oplusscreenmode`：`current mode = 144.00002 Hz`，`mCurrentPickRate = 144.00002`，`disableAdfr = true`；
  - `mActiveVotes`：`PRIORITY_NEAR_FLASH (150)`、`PRIORITY_RATING_TEST (140)`、`PRIORITY_MEMC (70)` 全部在位。
- **场景 3（切「自动」释放 + 切回「144Hz」重建）**：
  - 切「自动」：`mActiveVotes` 清空，`current mode = 120.00001 Hz`，`disableAdfr = false`；
  - 切「144Hz」：三层无令牌投票立即恢复，零服务零通知。

---

## 4. 已知边界与后续可选待办

### 已知边界
1. **卸载前手动还原**：无令牌持久锁常驻 `system_server`，若未切回「自动」直接卸载，重启手机即自动还原。
2. **无后台时的省电模式广播**：已在 `HzApp` 补齐进程级动态监听，进程未冻结（前台、开启按应用自动切换或开启常驻通知）时开关省电模式即时生效；零通知且未开自动切换并退后台被 ColorOS 墓碑冻结时，广播会延后至下拉控制中心快捷开关或重新打开应用时自动对账。
3. **按应用自动切换防误划**：ColorOS 17 在多任务上滑划掉卡片时会连带关闭无障碍开关；长期使用按应用自动切换建议在多任务中锁定帧律卡片（或开启「最近任务中隐藏」）。
4. **省电广播静态接收器**：Android 8+ 禁止清单静态接收隐式 `ACTION_POWER_SAVE_MODE_CHANGED`，原 `PowerSaveStateReceiver` 实际不会触发，已从源码与 Manifest 移除；统一由 `HzApp` 进程级动态监听承担（见第 2 条）。

### 下一步可选待办
- [x] 更新 `README.md` 浅色/深色 6 张最新真机展示截图
- [x] 切换独立发布签名 Keystore（`v1.0.12` 起；旧测试签名版需卸载重装一次）
- [x] 真机已卸载旧测试签名版并安装 `v1.0.12`：新手引导、144Hz 无通知三层持久锁（服务 0 / 通知 0）、切回自动释放均已验证
