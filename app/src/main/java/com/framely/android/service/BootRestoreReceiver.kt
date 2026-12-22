package com.framely.android.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.framely.android.core.AppLog
import com.framely.android.core.HzOrchestrator
import com.framely.android.core.HzPrefsStore
import com.framely.android.core.RateTier

class BootRestoreReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        HzPrefsStore.init(context)
        val state = HzPrefsStore.state.value
        AppLog.i(
            "Boot",
            "收到广播 $action: 自动恢复=${state.bootRestore} 全局=${state.globalRate.label} 应用规则=${state.perAppRules.size}",
        )
        if (!state.bootRestore) return
        if (state.globalRate != RateTier.AUTO) {
            HzOrchestrator.applyGlobal(context, state.globalRate, state.strategy, persist = false)
        }
        if (state.perAppRules.isNotEmpty()) {
            HzOrchestrator.pushAllPerAppPins(context)
        }
    }
}
