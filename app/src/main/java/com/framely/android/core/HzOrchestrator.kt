package com.framely.android.core

import android.content.ComponentName
import android.content.Context
import android.os.Binder
import android.os.IBinder
import android.os.PowerManager
import android.service.quicksettings.TileService
import com.framely.android.service.HzKeepAliveService
import com.framely.android.service.HzTileService

/**
 * High-availability refresh-rate coordinator for OPPO Find X10 (PMW110).
 *
 * Persistence strategy:
 * - On ColorOS 17 (`OplusRefreshRatePolicyImpl`), passing `token = null` to tx 16 (140-level)
 *   and tx 31 (150-level) registers the votes without attaching an IBinder DeathRecipient, so
 *   70 + 140 + 150 locks persist in `system_server` with zero background service and zero notification.
 * - Before writing a tokenless lock, we release with a non-null `processToken` so any previously
 *   attached server-side DeathRecipient is cleanly unlinked (`unlinkDeath()`).
 * - If a future ROM rejects `token = null`, we automatically fall back to token-bound mode and
 *   keep `HzKeepAliveService` alive; otherwise `HzKeepAliveService` only runs when the user
 *   explicitly enables the persistent quick-toggle notification.
 * - Intentional release (`AUTO`) or Power Save pause cleanly clears all channels (21/13/16/31).
 */
object HzOrchestrator {
    private val processToken: IBinder = Binder()

    @Volatile
    private var activeTokenHolder: IBinder? = null

    /** 当前生效锁定是否被迫回退到令牌保活模式（正常 PMW110 无令牌持久模式下为 false）。 */
    @Volatile
    private var appliedTokenBound: Boolean = false

    /** 省电暂停标记持久化于 HzPrefsStore，跨进程可见且驱动 Compose 状态刷新。 */
    val pausedByPowerSave: Boolean
        get() = HzPrefsStore.state.value.pausedByPowerSave

    private var probeActive = false
    private var probeSavedPaused = false

    /** 最近一次成功下发记录：避免服务启动或回到前台时重复释放/重发。 */
    private var appliedToken: IBinder? = null
    private var appliedRate: RateTier? = null
    private var appliedStrategy: LockStrategy? = null

    /** 是否因令牌保活回退而强制需要前台服务。 */
    fun requiresKeepAliveService(): Boolean = appliedTokenBound

    private fun isPowerSaveMode(appCtx: Context): Boolean =
        appCtx.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true

    private fun isPowerSavePausePolicyActive(appCtx: Context): Boolean =
        HzPrefsStore.state.value.autoReleaseOnPowerSave && isPowerSaveMode(appCtx)

    private fun setPausedFlag(paused: Boolean) {
        if (HzPrefsStore.state.value.pausedByPowerSave != paused) {
            HzPrefsStore.updatePausedByPowerSave(paused)
        }
    }

    @Synchronized
    fun applyGlobal(
        context: Context,
        rate: RateTier,
        strategy: LockStrategy = HzPrefsStore.state.value.strategy,
        persist: Boolean = true,
    ): OplusScreenModeBridge.CallResult {
        val appCtx = context.applicationContext
        HzPrefsStore.init(appCtx)
        if (persist) {
            HzPrefsStore.setGlobalRate(rate)
            HzPrefsStore.setStrategy(strategy)
        }

        if (rate == RateTier.AUTO) {
            setPausedFlag(false)
            releaseAll(appCtx)
            HzKeepAliveService.stop(appCtx)
            val res = OplusScreenModeBridge.CallResult(true, "releaseAll", 0, "已恢复自动")
            AppLog.i("Orch", "全局切换 → 自动（释放全部锁定）")
            HzPrefsStore.updateActionStatus(res.detail, true)
            requestTileRefresh(appCtx)
            return res
        }

        // 省电暂停策略对所有锁定模式统一生效
        if (isPowerSavePausePolicyActive(appCtx)) {
            setPausedFlag(true)
            releaseAll(appCtx)
            val res = OplusScreenModeBridge.CallResult(true, "powerSavePause", 0, "省电模式已暂停")
            AppLog.i("Orch", "全局切换 → ${rate.label}/${strategy.title}，省电暂停中，等待退出省电后恢复")
            HzPrefsStore.updateActionStatus(res.detail, true)
            requestTileRefresh(appCtx)
            return res
        }

        setPausedFlag(false)
        AppLog.i("Orch", "全局切换 → ${rate.label}/${strategy.title} (persist=$persist)")
        val result = applyEffectiveLock(appCtx, rate, strategy)
        val statusText = if (result.ok) "${rate.label} · ${strategy.title}" else "锁定失败：${result.detail}"
        HzPrefsStore.updateActionStatus(statusText, result.ok)
        requestTileRefresh(appCtx)
        return result
    }

    @Synchronized
    fun applyForegroundOverride(context: Context, packageName: String?, overrideRate: RateTier?) {
        val appCtx = context.applicationContext
        HzPrefsStore.init(appCtx)
        var state = HzPrefsStore.state.value

        // 省电暂停策略生效：仅更新前台覆盖记录，不下发系统 vote；退出省电后按最新覆盖恢复
        if (isPowerSavePausePolicyActive(appCtx)) {
            val changed = when {
                overrideRate == null ->
                    state.activeForegroundOverridePkg != null || state.activeForegroundOverrideRate != null
                else ->
                    state.activeForegroundOverridePkg != packageName || state.activeForegroundOverrideRate != overrideRate
            }
            if (changed) {
                HzPrefsStore.updateForegroundOverride(packageName, overrideRate)
                state = HzPrefsStore.state.value
                AppLog.i(
                    "Orch",
                    "省电暂停中记录前台覆盖: ${packageName ?: "无"} → ${overrideRate?.label ?: "跟随全局"}",
                )
            }
            if (state.effectiveTargetRate == RateTier.AUTO) {
                // 目标为“自动”：无锁可暂停，确保释放即可
                if (pausedByPowerSave) {
                    setPausedFlag(false)
                    releaseAll(appCtx)
                    requestTileRefresh(appCtx)
                }
                return
            }
            if (!pausedByPowerSave) {
                setPausedFlag(true)
                releaseAll(appCtx)
                HzPrefsStore.updateActionStatus("省电模式已暂停", true)
                requestTileRefresh(appCtx)
            }
            return
        }

        val wasPaused = pausedByPowerSave
        if (wasPaused) {
            setPausedFlag(false)
        }

        if (overrideRate == null) {
            val hadOverride = state.activeForegroundOverridePkg != null || state.activeForegroundOverrideRate != null
            if (!hadOverride) {
                if (wasPaused) {
                    AppLog.i("Orch", "省电暂停解除，恢复持久化目标")
                    reapplyPersistedTargetLocked(appCtx)
                }
                return
            }
            HzPrefsStore.updateForegroundOverride(null, null)
            AppLog.i(
                "Orch",
                "离开应用规则: 清除前台覆盖，恢复${if (wasPaused) "持久化目标" else "全局 ${state.globalRate.label}"}",
            )
            if (wasPaused) {
                reapplyPersistedTargetLocked(appCtx)
            } else {
                applyGlobal(appCtx, state.globalRate, state.strategy, persist = false)
            }
            return
        }

        if (!wasPaused &&
            state.activeForegroundOverridePkg == packageName &&
            state.activeForegroundOverrideRate == overrideRate
        ) {
            return
        }

        HzPrefsStore.updateForegroundOverride(packageName, overrideRate)
        AppLog.i(
            "Orch",
            "前台覆盖: ${packageName ?: "未知"} → ${overrideRate.label}" + if (wasPaused) "（解除省电暂停）" else "",
        )
        if (overrideRate == RateTier.AUTO) {
            releaseAll(appCtx)
        } else {
            applyEffectiveLock(appCtx, overrideRate, state.strategy)
            if (packageName != null) {
                val pinRes = OplusScreenModeBridge.requestPerAppRate(packageName, overrideRate.rateId)
                if (!pinRes.ok) {
                    AppLog.w("Orch", "按应用 pin 下发失败 $packageName: ${pinRes.detail}")
                }
            }
        }
        requestTileRefresh(appCtx)
    }

    @Synchronized
    fun applyEffectiveLock(
        context: Context,
        rate: RateTier,
        strategy: LockStrategy,
        explicitToken: IBinder? = null,
        manageService: Boolean = explicitToken == null,
    ): OplusScreenModeBridge.CallResult {
        val appCtx = context.applicationContext
        // 忽略已随服务销毁而失效的 service token
        var holder = activeTokenHolder
        if (holder != null && holder !== processToken && !HzKeepAliveService.isAlive) {
            holder = null
            activeTokenHolder = null
        }
        val fallbackToken = explicitToken ?: holder ?: processToken

        // 先用非空 processToken 释放全部通道：既清空旧投票，又强制触发服务端 DeathRecipient.unlinkDeath()
        OplusScreenModeBridge.releaseAllGlobal(processToken)
        if (holder != null && holder !== processToken) {
            OplusScreenModeBridge.releaseAllGlobal(holder)
        }
        if (explicitToken != null && explicitToken !== processToken && explicitToken !== holder) {
            OplusScreenModeBridge.releaseAllGlobal(explicitToken)
        }

        var tokenBound = false
        var channelInfo = ""
        val result = when (strategy) {
            LockStrategy.STRONG_140 -> {
                val safetyRes = OplusScreenModeBridge.requestFriendly70(open = true, rateId = rate.rateId)
                var r = OplusScreenModeBridge.requestStrong140(enter = true, rateId = rate.rateId, token = null)
                if (!r.ok) {
                    // 兜底：若未来系统拒绝 null token，回退到令牌保活模式
                    r = OplusScreenModeBridge.requestStrong140(enter = true, rateId = rate.rateId, token = fallbackToken)
                    if (r.ok) {
                        tokenBound = true
                        activeTokenHolder = fallbackToken
                    } else {
                        activeTokenHolder = null
                    }
                } else {
                    activeTokenHolder = null
                }
                channelInfo = "70级=${resultLabel(safetyRes)}, 140级=${resultLabel(r)}, 模式=${if (tokenBound) "令牌保活" else "无令牌持久"}"
                r
            }

            LockStrategy.ULTRA_150 -> {
                val safetyRes = OplusScreenModeBridge.requestFriendly70(open = true, rateId = rate.rateId)
                var psRes = OplusScreenModeBridge.requestStrong140(enter = true, rateId = rate.rateId, token = null)
                var nearRes = if (rate.hz >= 90) {
                    OplusScreenModeBridge.requestUltra150(enter = true, rateId = rate.rateId, token = null)
                } else {
                    null
                }
                if (!psRes.ok) {
                    // 兜底：若未来系统拒绝 null token，回退到令牌保活模式
                    psRes = OplusScreenModeBridge.requestStrong140(enter = true, rateId = rate.rateId, token = fallbackToken)
                    nearRes = if (rate.hz >= 90) {
                        OplusScreenModeBridge.requestUltra150(enter = true, rateId = rate.rateId, token = fallbackToken)
                    } else {
                        null
                    }
                    if (psRes.ok) {
                        tokenBound = true
                        activeTokenHolder = fallbackToken
                    } else {
                        activeTokenHolder = null
                    }
                } else {
                    activeTokenHolder = null
                }
                channelInfo = buildString {
                    append("70级=${resultLabel(safetyRes)}, 140级=${resultLabel(psRes)}")
                    if (nearRes != null) append(", 150级=${resultLabel(nearRes)}")
                    append(", 模式=${if (tokenBound) "令牌保活" else "无令牌持久"}")
                }
                if (psRes.ok) psRes else (nearRes ?: psRes)
            }
        }

        if (result.ok) {
            appliedTokenBound = tokenBound
            appliedToken = if (tokenBound) activeTokenHolder else null
            appliedRate = rate
            appliedStrategy = strategy
        } else {
            appliedTokenBound = false
            appliedToken = null
            appliedRate = null
            appliedStrategy = null
        }

        if (manageService) {
            val needService = result.ok && (tokenBound || HzPrefsStore.state.value.showNotification)
            if (needService) {
                HzKeepAliveService.startOrUpdate(appCtx, rate, strategy)
            } else {
                HzKeepAliveService.stop(appCtx)
            }
        }

        AppLog.i(
            "Orch",
            "锁定下发 ${rate.label}/${strategy.title}(${strategy.code}) → ${if (result.ok) "成功" else "失败"}：${result.detail}" +
                if (channelInfo.isNotEmpty()) "；通道: $channelInfo" else "",
        )
        return result
    }

    private fun resultLabel(result: OplusScreenModeBridge.CallResult): String =
        if (result.ok) "成功" else "失败(${result.detail})"

    @Synchronized
    fun attachServiceToken(context: Context, serviceToken: IBinder, rate: RateTier, strategy: LockStrategy) {
        val appCtx = context.applicationContext
        HzPrefsStore.init(appCtx)
        if (rate == RateTier.AUTO) return
        if (isPowerSavePausePolicyActive(appCtx)) {
            pauseForPowerSave(appCtx, serviceToken)
            return
        }
        setPausedFlag(false)
        // 无令牌持久锁已生效时，服务仅负责常驻快捷通知与事件监听，无需重复下发
        if (!appliedTokenBound && appliedRate == rate && appliedStrategy == strategy) {
            AppLog.i("Orch", "常驻通知服务接入 ${rate.label}/${strategy.title}（无令牌持久锁已生效，跳过重复下发）")
            return
        }
        val sameTokenBinding = appliedTokenBound &&
            activeTokenHolder === serviceToken &&
            appliedToken === serviceToken &&
            appliedRate == rate &&
            appliedStrategy == strategy
        if (sameTokenBinding) {
            AppLog.i("Orch", "保活服务 token 接入 ${rate.label}/${strategy.title}（已生效，跳过重复下发）")
            return
        }
        AppLog.i("Orch", "保活/通知服务接入 ${rate.label}/${strategy.title}（校验下发）")
        applyEffectiveLock(appCtx, rate, strategy, explicitToken = serviceToken, manageService = false)
    }

    /**
     * Self-heals active votes on unlock or after Power Save Mode turns off.
     */
    @Synchronized
    fun reassertFromService(context: Context, serviceToken: IBinder) {
        val appCtx = context.applicationContext
        HzPrefsStore.init(appCtx)
        if (isPowerSavePausePolicyActive(appCtx)) {
            if (!pausedByPowerSave) {
                pauseForPowerSave(appCtx, serviceToken)
            }
            return
        }
        if (pausedByPowerSave) {
            setPausedFlag(false)
        }
        val state = HzPrefsStore.state.value
        val target = state.effectiveTargetRate
        if (target == RateTier.AUTO) {
            AppLog.i("Orch", "服务自愈: 目标为自动，释放锁定")
            releaseAll(appCtx, extraToken = serviceToken)
            requestTileRefresh(appCtx)
            return
        }
        AppLog.i("Orch", "服务自愈: 重新下发 ${target.label}/${state.strategy.title}")
        applyEffectiveLock(appCtx, target, state.strategy, explicitToken = serviceToken, manageService = false)
        state.activeForegroundOverridePkg?.let { pkg ->
            OplusScreenModeBridge.requestPerAppRate(pkg, target.rateId)
        }
        requestTileRefresh(appCtx)
    }

    @Synchronized
    fun pauseForPowerSave(context: Context, serviceToken: IBinder) {
        val appCtx = context.applicationContext
        HzPrefsStore.init(appCtx)
        val wasPaused = pausedByPowerSave
        setPausedFlag(true)
        releaseAll(appCtx, extraToken = serviceToken)
        if (!wasPaused) {
            AppLog.i(
                "Orch",
                "省电暂停：释放全部锁定（目标 ${HzPrefsStore.state.value.effectiveTargetRate.label}）",
            )
            HzPrefsStore.updateActionStatus("省电模式已暂停", true)
        }
        requestTileRefresh(appCtx)
    }

    /**
     * 应用回到前台时调用：
     * - 校准省电暂停状态；
     * - 若当前进程尚未下发过锁定（例如冷启/重启后），补发一次持久锁定；
     * - 若开启了常驻通知或处于令牌保活回退模式，确保通知服务在位。
     */
    @Synchronized
    fun ensureActiveLock(context: Context) {
        val appCtx = context.applicationContext
        HzPrefsStore.init(appCtx)
        if (isPowerSavePausePolicyActive(appCtx) || pausedByPowerSave) {
            reconcilePowerSaveLocked(appCtx)
            return
        }
        val state = HzPrefsStore.state.value
        val target = state.effectiveTargetRate
        if (target == RateTier.AUTO) return
        val strategy = state.strategy
        val alreadyApplied = appliedRate == target &&
            appliedStrategy == strategy &&
            (!appliedTokenBound || (activeTokenHolder != null && activeTokenHolder !== processToken && HzKeepAliveService.isAlive))
        if (alreadyApplied) {
            if (state.showNotification && !HzKeepAliveService.isAlive) {
                HzKeepAliveService.startOrUpdate(appCtx, target, strategy)
            }
            return
        }
        val tokenType = when {
            activeTokenHolder == null -> "null"
            activeTokenHolder === processToken -> "process"
            else -> "service"
        }
        AppLog.i(
            "Orch",
            "前台回到应用：校准 ${target.label}/${strategy.title} 锁定（服务存活=${HzKeepAliveService.isAlive}, token=$tokenType, 令牌保活=$appliedTokenBound）",
        )
        val res = applyEffectiveLock(appCtx, target, strategy)
        if (res.ok) {
            HzPrefsStore.updateActionStatus("${target.label} · ${strategy.title}", true)
        }
        state.activeForegroundOverridePkg?.let { pkg ->
            OplusScreenModeBridge.requestPerAppRate(pkg, target.rateId)
        }
        requestTileRefresh(appCtx)
    }

    /**
     * 统一处理省电模式/“省电时暂停”开关的变化。可在服务内、清单广播接收器或界面调用。
     * @return 当前是否处于省电暂停态。
     */
    @Synchronized
    fun reconcilePowerSave(context: Context): Boolean {
        val appCtx = context.applicationContext
        HzPrefsStore.init(appCtx)
        return reconcilePowerSaveLocked(appCtx)
    }

    private fun reconcilePowerSaveLocked(appCtx: Context): Boolean {
        val state = HzPrefsStore.state.value
        val pausePolicy = state.autoReleaseOnPowerSave && isPowerSaveMode(appCtx)
        if (!pausePolicy) {
            if (pausedByPowerSave) {
                setPausedFlag(false)
                AppLog.i(
                    "Orch",
                    "退出省电暂停：恢复 ${state.effectiveTargetRate.label}/${state.strategy.title}",
                )
                reapplyPersistedTargetLocked(appCtx)
            }
            return false
        }
        if (state.effectiveTargetRate == RateTier.AUTO) {
            if (pausedByPowerSave) {
                setPausedFlag(false)
                releaseAll(appCtx)
                AppLog.i("Orch", "省电暂停解除：当前目标为自动")
                HzPrefsStore.updateActionStatus("已恢复自动", true)
                requestTileRefresh(appCtx)
            }
            return false
        }
        if (!pausedByPowerSave) {
            setPausedFlag(true)
            releaseAll(appCtx)
            AppLog.i(
                "Orch",
                "进入省电暂停：释放全部锁定（目标 ${state.effectiveTargetRate.label}/${state.strategy.title}）",
            )
            HzPrefsStore.updateActionStatus("省电模式已暂停", true)
            requestTileRefresh(appCtx)
        }
        return true
    }

    @Synchronized
    fun setPowerSaveAutoRelease(context: Context, enabled: Boolean) {
        val appCtx = context.applicationContext
        HzPrefsStore.init(appCtx)
        AppLog.i("Orch", "切换「省电时暂停」= $enabled")
        HzPrefsStore.setAutoReleaseOnPowerSave(enabled)
        reconcilePowerSaveLocked(appCtx)
    }

    private fun reapplyPersistedTargetLocked(appCtx: Context): OplusScreenModeBridge.CallResult? {
        val state = HzPrefsStore.state.value
        val target = state.effectiveTargetRate
        if (target == RateTier.AUTO) {
            AppLog.i("Orch", "恢复自动：释放锁定")
            releaseAll(appCtx)
            HzPrefsStore.updateActionStatus("已恢复自动", true)
            requestTileRefresh(appCtx)
            return null
        }
        val res = applyEffectiveLock(appCtx, target, state.strategy)
        val statusText = if (res.ok) "${target.label} · ${state.strategy.title}" else "锁定失败：${res.detail}"
        HzPrefsStore.updateActionStatus(statusText, res.ok)
        state.activeForegroundOverridePkg?.let { pkg ->
            OplusScreenModeBridge.requestPerAppRate(pkg, target.rateId)
        }
        requestTileRefresh(appCtx)
        return res
    }

    /**
     * Called from service onDestroy:
     * - 无令牌持久模式下，服务停止/销毁绝不撤销正在生效的 70/140/150 持久锁定；
     * - 仅在令牌保活回退模式下清理该 serviceToken，并保留 70 级安全网。
     */
    @Synchronized
    fun onServiceDestroyed(context: Context, serviceToken: IBinder) {
        HzPrefsStore.init(context)
        val state = HzPrefsStore.state.value
        val heldByService = appliedTokenBound && (activeTokenHolder === serviceToken || appliedToken === serviceToken)
        if (!heldByService) {
            AppLog.i(
                "Orch",
                "通知/保活服务销毁：无令牌持久锁不受影响（目标 ${state.effectiveTargetRate.label}/${state.strategy.title}）",
            )
            if (activeTokenHolder === serviceToken) activeTokenHolder = null
            if (appliedToken === serviceToken) appliedToken = null
            return
        }
        val keepSafetyNet = !pausedByPowerSave && state.effectiveTargetRate != RateTier.AUTO
        AppLog.i(
            "Orch",
            "保活服务销毁：清理服务 token，保留 70 级安全网=$keepSafetyNet " +
                "(目标 ${state.effectiveTargetRate.label}/策略 ${state.strategy.title})",
        )
        OplusScreenModeBridge.requestFriendlyToken70(open = false, rateId = 0, token = serviceToken)
        OplusScreenModeBridge.requestStrong140(enter = false, rateId = 0, token = serviceToken)
        OplusScreenModeBridge.requestUltra150(enter = false, rateId = 0, token = serviceToken)
        if (!keepSafetyNet) {
            OplusScreenModeBridge.requestFriendly70(open = false, rateId = 0)
        } else {
            OplusScreenModeBridge.requestFriendly70(open = true, rateId = state.effectiveTargetRate.rateId)
        }
        if (activeTokenHolder === serviceToken) {
            activeTokenHolder = null
        }
        if (appliedToken === serviceToken) {
            appliedToken = null
            appliedRate = null
            appliedStrategy = null
            appliedTokenBound = false
        }
    }

    @Synchronized
    fun releaseAll(context: Context, extraToken: IBinder? = null) {
        OplusScreenModeBridge.releaseAllGlobal(processToken)
        activeTokenHolder?.let { if (it !== processToken) OplusScreenModeBridge.releaseAllGlobal(it) }
        extraToken?.let { if (it !== processToken && it !== activeTokenHolder) OplusScreenModeBridge.releaseAllGlobal(it) }
        activeTokenHolder = null
        appliedTokenBound = false
        appliedToken = null
        appliedRate = null
        appliedStrategy = null
    }

    /**
     * 自检探测专用：临时下发探测档位，不修改持久化偏好、不启停保活服务。
     * 测试结束必须调用 [endProbe] 恢复原状态；即使进程中途被杀，持久化偏好仍是用户原档位。
     */
    @Synchronized
    fun probeGlobalLock(context: Context, rate: RateTier): OplusScreenModeBridge.CallResult {
        val appCtx = context.applicationContext
        HzPrefsStore.init(appCtx)
        val state = HzPrefsStore.state.value
        if (!probeActive) {
            probeActive = true
            probeSavedPaused = pausedByPowerSave
        }
        val token = processToken
        // 清掉当前生效的所有通道（含服务 token），确保读数由探测档位决定
        OplusScreenModeBridge.releaseAllGlobal(token)
        activeTokenHolder?.let { OplusScreenModeBridge.releaseAllGlobal(it) }
        activeTokenHolder = null

        val result = when (state.strategy) {
            LockStrategy.STRONG_140 -> {
                OplusScreenModeBridge.requestFriendly70(open = true, rateId = rate.rateId)
                OplusScreenModeBridge.requestStrong140(enter = true, rateId = rate.rateId, token = token)
            }

            LockStrategy.ULTRA_150 -> {
                OplusScreenModeBridge.requestFriendly70(open = true, rateId = rate.rateId)
                val psRes = OplusScreenModeBridge.requestStrong140(enter = true, rateId = rate.rateId, token = token)
                val nearRes = if (rate.hz >= 90) {
                    OplusScreenModeBridge.requestUltra150(enter = true, rateId = rate.rateId, token = token)
                } else {
                    null
                }
                if (psRes.ok) psRes else (nearRes ?: psRes)
            }
        }
        AppLog.i(
            "Orch",
            "自检探测 ${rate.label}/${state.strategy.title} → ${if (result.ok) "成功" else "失败：${result.detail}"}",
        )
        return result
    }

    /** 结束自检探测并按持久化状态恢复（含当前生效的前台覆盖与省电暂停态）。 */
    @Synchronized
    fun endProbe(context: Context) {
        if (!probeActive) return
        probeActive = false
        val appCtx = context.applicationContext
        HzPrefsStore.init(appCtx)
        val state = HzPrefsStore.state.value
        if (probeSavedPaused) {
            setPausedFlag(true)
            releaseAll(appCtx)
            AppLog.i("Orch", "自检结束：恢复省电暂停态（已释放临时锁定）")
            requestTileRefresh(appCtx)
            return
        }
        setPausedFlag(false)
        val target = state.effectiveTargetRate
        if (target == RateTier.AUTO) {
            releaseAll(appCtx)
            HzKeepAliveService.stop(appCtx)
            AppLog.i("Orch", "自检结束：恢复自动（已释放临时锁定）")
            requestTileRefresh(appCtx)
            return
        }
        AppLog.i("Orch", "自检结束：恢复 ${target.label}/${state.strategy.title}")
        val res = applyEffectiveLock(appCtx, target, state.strategy)
        val statusText = if (res.ok) "${target.label} · ${state.strategy.title}" else "锁定失败：${res.detail}"
        HzPrefsStore.updateActionStatus(statusText, res.ok)
        state.activeForegroundOverridePkg?.let { pkg ->
            OplusScreenModeBridge.requestPerAppRate(pkg, target.rateId)
        }
        requestTileRefresh(appCtx)
    }

    fun setPerAppPin(context: Context, packageName: String, tier: RateTier?): OplusScreenModeBridge.CallResult {
        HzPrefsStore.init(context)
        HzPrefsStore.setPerAppRule(packageName, tier)
        val rateId = tier?.rateId ?: RateTier.AUTO.rateId
        val result = OplusScreenModeBridge.requestPerAppRate(packageName, rateId)
        AppLog.i(
            "Orch",
            "应用规则 ${packageName} → ${tier?.label ?: "跟随全局"}：${if (result.ok) "成功" else "失败：${result.detail}"}",
        )
        return result
    }

    fun pushAllPerAppPins(context: Context): Pair<Int, Int> {
        HzPrefsStore.init(context)
        val rules = HzPrefsStore.state.value.perAppRules
        var okCount = 0
        for ((pkg, tier) in rules) {
            if (tier != RateTier.AUTO && OplusScreenModeBridge.requestPerAppRate(pkg, tier.rateId).ok) {
                okCount++
            }
        }
        AppLog.i("Orch", "推送全部应用规则：成功 $okCount/${rules.size}")
        return okCount to rules.size
    }

    fun clearAllPerAppPins(context: Context): Int {
        HzPrefsStore.init(context)
        val existing = HzPrefsStore.state.value.perAppRules.keys.toList()
        for (pkg in existing) {
            OplusScreenModeBridge.requestPerAppRate(pkg, RateTier.AUTO.rateId)
        }
        HzPrefsStore.clearAllPerAppRules()
        AppLog.i("Orch", "清空全部应用规则：${existing.size} 个")
        return existing.size
    }

    fun cycleFromTile(context: Context) {
        val appCtx = context.applicationContext
        HzPrefsStore.init(appCtx)
        val state = HzPrefsStore.state.value
        val next = if (state.tileCycle144) {
            when (state.globalRate) {
                RateTier.AUTO -> RateTier.HZ_120
                RateTier.HZ_120 -> RateTier.HZ_144
                else -> RateTier.AUTO
            }
        } else {
            if (state.globalRate == RateTier.AUTO) RateTier.HZ_120 else RateTier.AUTO
        }
        AppLog.i("Orch", "快捷磁贴切换：${state.globalRate.label} → ${next.label}")
        applyGlobal(appCtx, next, state.strategy, persist = true)
    }

    fun requestTileRefresh(context: Context) {
        runCatching {
            TileService.requestListeningState(
                context.applicationContext,
                ComponentName(context.applicationContext, HzTileService::class.java),
            )
        }
    }
}
