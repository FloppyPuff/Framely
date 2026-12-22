package com.framely.android.core

import android.content.ComponentName
import android.content.Context
import android.os.Binder
import android.os.IBinder
import android.os.PowerManager
import android.service.quicksettings.TileService
import android.util.Log
import com.framely.android.service.HzKeepAliveService
import com.framely.android.service.HzTileService

/**
 * High-availability refresh-rate coordinator for OPPO Find X10 (PMW110).
 *
 * HA strategy:
 * - For 140 / 150 token-based locks, also arms the tokenless 70-level (`tx 21`) safety net
 *   so an unexpected OOM kill cannot drop 144Hz/120Hz before START_STICKY respawns the service.
 * - Intentional release (`AUTO`) or Power Save pause cleanly clears all channels (21/13/16/31).
 * - Power Save pause is coordinated here (not only inside the service) so every strategy
 *   (including FRIENDLY_70) honors it and can resume even when the service is not alive.
 */
object HzOrchestrator {
    private const val TAG = "FindX10HzOrch"

    private val processToken: IBinder = Binder()

    @Volatile
    private var activeTokenHolder: IBinder? = null

    /** 省电暂停标记持久化于 HzPrefsStore，跨进程可见且驱动 Compose 状态刷新。 */
    val pausedByPowerSave: Boolean
        get() = HzPrefsStore.state.value.pausedByPowerSave

    private var probeActive = false
    private var probeSavedPaused = false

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
            HzPrefsStore.updateActionStatus(res.detail, true)
            requestTileRefresh(appCtx)
            return res
        }

        // 省电暂停策略对所有锁定方式（含温和 FRIENDLY_70）统一生效
        if (isPowerSavePausePolicyActive(appCtx)) {
            setPausedFlag(true)
            releaseAll(appCtx)
            val res = OplusScreenModeBridge.CallResult(true, "powerSavePause", 0, "省电模式已暂停")
            HzPrefsStore.updateActionStatus(res.detail, true)
            requestTileRefresh(appCtx)
            return res
        }

        setPausedFlag(false)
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
                if (wasPaused) reapplyPersistedTargetLocked(appCtx)
                return
            }
            HzPrefsStore.updateForegroundOverride(null, null)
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
        if (overrideRate == RateTier.AUTO) {
            releaseAll(appCtx)
        } else {
            applyEffectiveLock(appCtx, overrideRate, state.strategy)
            if (packageName != null) {
                OplusScreenModeBridge.requestPerAppRate(packageName, overrideRate.rateId)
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
    ): OplusScreenModeBridge.CallResult {
        val appCtx = context.applicationContext
        val token = explicitToken ?: activeTokenHolder ?: processToken

        val primary = activeTokenHolder ?: processToken
        OplusScreenModeBridge.releaseAllGlobal(primary)
        if (explicitToken != null && explicitToken !== primary) {
            OplusScreenModeBridge.releaseAllGlobal(explicitToken)
        }

        val result = when (strategy) {
            LockStrategy.FRIENDLY_70 -> {
                activeTokenHolder = null
                HzKeepAliveService.stop(appCtx)
                val memcRes = OplusScreenModeBridge.requestFriendly70(open = true, rateId = rate.rateId)
                if (memcRes.ok) {
                    memcRes
                } else {
                    val fallback = OplusScreenModeBridge.requestFriendlyToken70(
                        open = true,
                        rateId = rate.rateId,
                        token = token,
                    )
                    if (fallback.ok) activeTokenHolder = token
                    if (fallback.ok) {
                        fallback
                    } else {
                        fallback.copy(detail = "${memcRes.detail}；备用通道失败：${fallback.detail}")
                    }
                }
            }

            LockStrategy.STRONG_140 -> {
                activeTokenHolder = token
                // Tokenless 70-level safety net underneath 140-level lock for zero-gap OOM survival.
                OplusScreenModeBridge.requestFriendly70(open = true, rateId = rate.rateId)
                val r = OplusScreenModeBridge.requestStrong140(enter = true, rateId = rate.rateId, token = token)
                if (explicitToken == null) {
                    HzKeepAliveService.startOrUpdate(appCtx, rate, strategy)
                }
                r
            }

            LockStrategy.ULTRA_150 -> {
                activeTokenHolder = token
                // Tokenless 70-level safety net + 140-level fixed Hz + 150-level ADFR suppression.
                OplusScreenModeBridge.requestFriendly70(open = true, rateId = rate.rateId)
                val psRes = OplusScreenModeBridge.requestStrong140(enter = true, rateId = rate.rateId, token = token)
                val nearRes = if (rate.hz >= 90) {
                    OplusScreenModeBridge.requestUltra150(enter = true, rateId = rate.rateId, token = token)
                } else {
                    null
                }
                if (explicitToken == null) {
                    HzKeepAliveService.startOrUpdate(appCtx, rate, strategy)
                }
                if (psRes.ok) psRes else (nearRes ?: psRes)
            }
        }
        Log.i(TAG, "applyEffectiveLock rate=${rate.label} strategy=${strategy.code} ok=${result.ok}")
        return result
    }

    @Synchronized
    fun attachServiceToken(context: Context, serviceToken: IBinder, rate: RateTier, strategy: LockStrategy) {
        val appCtx = context.applicationContext
        HzPrefsStore.init(appCtx)
        if (activeTokenHolder != null && activeTokenHolder !== serviceToken) {
            OplusScreenModeBridge.releaseAllGlobal(activeTokenHolder!!)
        }
        activeTokenHolder = serviceToken
        if (rate == RateTier.AUTO) return
        if (isPowerSavePausePolicyActive(appCtx)) {
            pauseForPowerSave(appCtx, serviceToken)
            return
        }
        setPausedFlag(false)
        applyEffectiveLock(appCtx, rate, strategy, explicitToken = serviceToken)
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
            releaseAll(appCtx, extraToken = serviceToken)
            requestTileRefresh(appCtx)
            return
        }
        activeTokenHolder = serviceToken
        applyEffectiveLock(appCtx, target, state.strategy, explicitToken = serviceToken)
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
            HzPrefsStore.updateActionStatus("省电模式已暂停", true)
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
                reapplyPersistedTargetLocked(appCtx)
            }
            return false
        }
        if (state.effectiveTargetRate == RateTier.AUTO) {
            if (pausedByPowerSave) {
                setPausedFlag(false)
                releaseAll(appCtx)
                HzPrefsStore.updateActionStatus("已恢复自动", true)
                requestTileRefresh(appCtx)
            }
            return false
        }
        if (!pausedByPowerSave) {
            setPausedFlag(true)
            releaseAll(appCtx)
            HzPrefsStore.updateActionStatus("省电模式已暂停", true)
            requestTileRefresh(appCtx)
        }
        return true
    }

    @Synchronized
    fun setPowerSaveAutoRelease(context: Context, enabled: Boolean) {
        val appCtx = context.applicationContext
        HzPrefsStore.init(appCtx)
        HzPrefsStore.setAutoReleaseOnPowerSave(enabled)
        reconcilePowerSaveLocked(appCtx)
    }

    private fun reapplyPersistedTargetLocked(appCtx: Context): OplusScreenModeBridge.CallResult? {
        val state = HzPrefsStore.state.value
        val target = state.effectiveTargetRate
        if (target == RateTier.AUTO) {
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
     * Called from service onDestroy: if the user still wants a lock active, keep (or rebuild)
     * the tokenless 70-level safety net alive until START_STICKY respawns the service.
     * 注意：判断只看“是否仍需锁定且未被省电暂停”，不依赖 requiresTokenService——
     * 否则切到温和策略时 stopService 触发的 onDestroy 会清掉刚下发的 70 级锁。
     */
    @Synchronized
    fun onServiceDestroyed(context: Context, serviceToken: IBinder) {
        HzPrefsStore.init(context)
        val state = HzPrefsStore.state.value
        val keepSafetyNet = !pausedByPowerSave && state.effectiveTargetRate != RateTier.AUTO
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
    }

    @Synchronized
    fun releaseAll(context: Context, extraToken: IBinder? = null) {
        OplusScreenModeBridge.releaseAllGlobal(processToken)
        activeTokenHolder?.let { OplusScreenModeBridge.releaseAllGlobal(it) }
        extraToken?.let { OplusScreenModeBridge.releaseAllGlobal(it) }
        activeTokenHolder = null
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

        return when (state.strategy) {
            LockStrategy.FRIENDLY_70 -> {
                val memcRes = OplusScreenModeBridge.requestFriendly70(open = true, rateId = rate.rateId)
                if (memcRes.ok) {
                    memcRes
                } else {
                    OplusScreenModeBridge.requestFriendlyToken70(open = true, rateId = rate.rateId, token = token)
                }
            }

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
            requestTileRefresh(appCtx)
            return
        }
        setPausedFlag(false)
        val target = state.effectiveTargetRate
        if (target == RateTier.AUTO) {
            releaseAll(appCtx)
            HzKeepAliveService.stop(appCtx)
            requestTileRefresh(appCtx)
            return
        }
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
        return OplusScreenModeBridge.requestPerAppRate(packageName, rateId)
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
        return okCount to rules.size
    }

    fun clearAllPerAppPins(context: Context): Int {
        HzPrefsStore.init(context)
        val existing = HzPrefsStore.state.value.perAppRules.keys.toList()
        for (pkg in existing) {
            OplusScreenModeBridge.requestPerAppRate(pkg, RateTier.AUTO.rateId)
        }
        HzPrefsStore.clearAllPerAppRules()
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
