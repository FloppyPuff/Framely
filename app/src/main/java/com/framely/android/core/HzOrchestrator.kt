package com.framely.android.core

import android.content.ComponentName
import android.content.Context
import android.os.Binder
import android.os.IBinder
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
 */
object HzOrchestrator {
    private const val TAG = "FindX10HzOrch"

    private val processToken: IBinder = Binder()

    @Volatile
    private var activeTokenHolder: IBinder? = null

    @Volatile
    var pausedByPowerSave: Boolean = false
        private set

    @Synchronized
    fun applyGlobal(
        context: Context,
        rate: RateTier,
        strategy: LockStrategy = HzPrefsStore.state.value.strategy,
        persist: Boolean = true,
    ): OplusScreenModeBridge.CallResult {
        val appCtx = context.applicationContext
        HzPrefsStore.init(appCtx)
        pausedByPowerSave = false
        if (persist) {
            HzPrefsStore.setGlobalRate(rate)
            HzPrefsStore.setStrategy(strategy)
        }

        if (rate == RateTier.AUTO) {
            releaseAll(appCtx)
            HzKeepAliveService.stop(appCtx)
            val res = OplusScreenModeBridge.CallResult(true, "releaseAll", 0, "已恢复自动")
            HzPrefsStore.updateActionStatus(res.detail, true)
            requestTileRefresh(appCtx)
            return res
        }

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
        val state = HzPrefsStore.state.value
        if (pausedByPowerSave) return

        if (overrideRate == null) {
            if (state.activeForegroundOverridePkg == null) return
            HzPrefsStore.updateForegroundOverride(null, null)
            applyGlobal(appCtx, state.globalRate, state.strategy, persist = false)
            return
        }

        if (state.activeForegroundOverridePkg == packageName && state.activeForegroundOverrideRate == overrideRate) {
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

        OplusScreenModeBridge.releaseAllGlobal(activeTokenHolder ?: processToken)
        if (explicitToken != null && explicitToken !== processToken) {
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
                    activeTokenHolder = token
                    OplusScreenModeBridge.requestFriendlyToken70(open = true, rateId = rate.rateId, token = token)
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
        if (activeTokenHolder != null && activeTokenHolder !== serviceToken) {
            OplusScreenModeBridge.releaseAllGlobal(activeTokenHolder)
        }
        activeTokenHolder = serviceToken
        if (rate != RateTier.AUTO && !pausedByPowerSave) {
            applyEffectiveLock(context, rate, strategy, explicitToken = serviceToken)
        }
    }

    /**
     * Self-heals active votes on unlock or after Power Save Mode turns off.
     */
    @Synchronized
    fun reassertFromService(context: Context, serviceToken: IBinder) {
        val appCtx = context.applicationContext
        HzPrefsStore.init(appCtx)
        val state = HzPrefsStore.state.value
        val target = state.effectiveTargetRate
        if (target == RateTier.AUTO || pausedByPowerSave) return
        activeTokenHolder = serviceToken
        applyEffectiveLock(appCtx, target, state.strategy, explicitToken = serviceToken)
        requestTileRefresh(appCtx)
    }

    @Synchronized
    fun pauseForPowerSave(context: Context, serviceToken: IBinder) {
        pausedByPowerSave = true
        releaseAll(context, extraToken = serviceToken)
        HzPrefsStore.updateActionStatus("省电模式已暂停", true)
        requestTileRefresh(context)
    }

    @Synchronized
    fun resumeFromPowerSave(context: Context, serviceToken: IBinder) {
        if (!pausedByPowerSave) return
        pausedByPowerSave = false
        reassertFromService(context, serviceToken)
    }

    /**
     * Called from service onDestroy: if the user still wants a lock active, keep the
     * tokenless 70-level safety net alive until START_STICKY respawns the service.
     */
    @Synchronized
    fun onServiceDestroyed(context: Context, serviceToken: IBinder) {
        val state = HzPrefsStore.state.value
        val keepSafetyNet = !pausedByPowerSave && state.effectiveTargetRate != RateTier.AUTO && state.strategy.requiresTokenService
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
