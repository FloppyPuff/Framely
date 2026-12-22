package com.framely.android.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import com.framely.android.core.HzOrchestrator

/**
 * 系统省电模式变化接收器：在保活服务未运行（例如无通知模式被后台回收、或进程被回收）时
 * 仍能暂停/恢复锁帧。系统广播受保护，其他应用无法伪造。
 */
class PowerSaveStateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != PowerManager.ACTION_POWER_SAVE_MODE_CHANGED) return
        val pendingResult = goAsync()
        try {
            HzOrchestrator.reconcilePowerSave(context)
        } finally {
            pendingResult.finish()
        }
    }
}
