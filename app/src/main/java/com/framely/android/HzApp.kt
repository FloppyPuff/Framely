package com.framely.android

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import androidx.core.content.ContextCompat
import com.framely.android.core.AppLog
import com.framely.android.core.HzOrchestrator
import com.framely.android.core.HzPrefsStore

class HzApp : Application() {
    private val powerSaveReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != PowerManager.ACTION_POWER_SAVE_MODE_CHANGED) return
            HzOrchestrator.reconcilePowerSave(applicationContext)
        }
    }

    override fun onCreate() {
        super.onCreate()
        AppLog.init(this)
        installCrashLogger()
        HzPrefsStore.init(this)
        registerPowerSaveObserver()
        AppLog.logSessionStart(this)
    }

    /**
     * Android 8+ 禁止清单静态接收隐式广播 ACTION_POWER_SAVE_MODE_CHANGED；
     * 在进程生命周期内挂一个轻量动态监听，无需前台服务与通知即可在进程存活时即时暂停/恢复锁帧。
     */
    private fun registerPowerSaveObserver() {
        runCatching {
            ContextCompat.registerReceiver(
                this,
                powerSaveReceiver,
                IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
                ContextCompat.RECEIVER_EXPORTED,
            )
        }.onFailure {
            AppLog.w("App", "注册省电模式监听失败: ${it.javaClass.simpleName}: ${it.message}")
        }
    }

    private fun installCrashLogger() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                AppLog.e(
                    "Crash",
                    "未捕获异常 thread=${thread.name}: ${throwable.javaClass.name}: ${throwable.message}\n${throwable.stackTraceToString()}",
                )
            }
            if (previous != null) {
                previous.uncaughtException(thread, throwable)
            } else {
                android.os.Process.killProcess(android.os.Process.myPid())
                kotlin.system.exitProcess(10)
            }
        }
    }
}
