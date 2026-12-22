package com.framely.android.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Binder
import android.os.IBinder
import android.os.PowerManager
import androidx.core.content.ContextCompat
import com.framely.android.MainActivity
import com.framely.android.R
import com.framely.android.core.AppLog
import com.framely.android.core.HzOrchestrator
import com.framely.android.core.HzPrefsStore
import com.framely.android.core.LockStrategy
import com.framely.android.core.RateTier

/**
 * Lightweight HA foreground service:
 * - Holds the live IBinder token for 140 / 150 locks.
 * - Pauses on Power Save ON and auto-resumes on Power Save OFF.
 * - Self-heals active votes on screen unlock (ACTION_USER_PRESENT).
 */
class HzKeepAliveService : Service() {

    private val serviceToken: IBinder = Binder()
    private var receiverRegistered = false

    private val systemEventReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                PowerManager.ACTION_POWER_SAVE_MODE_CHANGED -> {
                    val pm = getSystemService(PowerManager::class.java)
                    val state = HzPrefsStore.state.value
                    val pausePolicy = state.autoReleaseOnPowerSave && pm?.isPowerSaveMode == true
                    AppLog.i(
                        "Service",
                        "收到省电模式变化广播: powerSave=${pm?.isPowerSaveMode == true}, 自动暂停=${state.autoReleaseOnPowerSave}",
                    )
                    if (pausePolicy) {
                        // reconcile 负责置暂停态/释放 vote；pauseForPowerSave 额外释放服务自身 token
                        HzOrchestrator.reconcilePowerSave(applicationContext)
                        HzOrchestrator.pauseForPowerSave(applicationContext, serviceToken)
                        if (HzPrefsStore.state.value.showNotification) {
                            updateNotification(RateTier.AUTO, HzPrefsStore.state.value.strategy, paused = true)
                        }
                    } else {
                        HzOrchestrator.reconcilePowerSave(applicationContext)
                        val st = HzPrefsStore.state.value
                        if (st.showNotification) {
                            if (st.effectiveTargetRate == RateTier.AUTO) {
                                getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID)
                            } else {
                                updateNotification(st.effectiveTargetRate, st.strategy, paused = false)
                            }
                        }
                    }
                }

                Intent.ACTION_USER_PRESENT -> {
                    AppLog.i("Service", "收到解锁事件，触发自愈检查")
                    HzOrchestrator.reassertFromService(applicationContext, serviceToken)
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        HzPrefsStore.init(this)
        isAlive = true
        AppLog.i("Service", "保活服务创建")
        ensureChannel()
        if (!receiverRegistered) {
            val filter = IntentFilter().apply {
                addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
                addAction(Intent.ACTION_USER_PRESENT)
            }
            ContextCompat.registerReceiver(
                this,
                systemEventReceiver,
                filter,
                ContextCompat.RECEIVER_EXPORTED,
            )
            receiverRegistered = true
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_SET_120 -> {
                AppLog.i("Service", "收到通知动作: 切换到 120Hz")
                HzOrchestrator.applyGlobal(applicationContext, RateTier.HZ_120)
                return START_STICKY
            }
            ACTION_SET_144 -> {
                AppLog.i("Service", "收到通知动作: 切换到 144Hz")
                HzOrchestrator.applyGlobal(applicationContext, RateTier.HZ_144)
                return START_STICKY
            }
            ACTION_RELEASE -> {
                AppLog.i("Service", "收到通知动作: 改回自动")
                HzOrchestrator.applyGlobal(applicationContext, RateTier.AUTO)
                stopSelf()
                return START_NOT_STICKY
            }
        }

        val state = HzPrefsStore.state.value
        val rate = RateTier.fromRateId(
            intent?.getIntExtra(EXTRA_RATE_ID, state.effectiveTargetRate.rateId)
                ?: state.effectiveTargetRate.rateId
        )
        val strategy = LockStrategy.fromCode(intent?.getStringExtra(EXTRA_STRATEGY) ?: state.strategy.code)
        val tokenFallback = HzOrchestrator.requiresKeepAliveService()
        val needService = rate != RateTier.AUTO && (state.showNotification || tokenFallback)

        if (!needService) {
            AppLog.i(
                "Service",
                "无需运行通知/保活服务（${rate.label}/${strategy.title}, 常驻通知=${state.showNotification}, 令牌回退=$tokenFallback），停止服务",
            )
            stopRequested = true
            stopSelf()
            return START_NOT_STICKY
        }

        val pm = getSystemService(PowerManager::class.java)
        val paused = pm?.isPowerSaveMode == true && state.autoReleaseOnPowerSave
        val startedViaFgs = intent?.getBooleanExtra(EXTRA_STARTED_AS_FGS, false) == true
        val stickyRestart = intent == null
        val silent = !state.showNotification
        stopRequested = false
        AppLog.i(
            "Service",
            "启动/更新 目标=${rate.label}/${strategy.title} 省电暂停=$paused 通知模式=${if (silent) "静默兜底" else "常驻通知"} 前台启动=$startedViaFgs 系统重启=$stickyRestart",
        )
        try {
            startForeground(
                NOTIFICATION_ID,
                buildNotification(rate, strategy, paused, silent),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } catch (t: Throwable) {
            AppLog.w("Service", "startForeground 失败: ${t.javaClass.simpleName}: ${t.message}")
        }
        if (paused) {
            HzOrchestrator.pauseForPowerSave(applicationContext, serviceToken)
        } else {
            HzOrchestrator.attachServiceToken(applicationContext, serviceToken, rate, strategy)
        }
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        AppLog.i("Service", "收到 onTaskRemoved（用户划掉任务卡片）")
        super.onTaskRemoved(rootIntent)
    }

    override fun onTrimMemory(level: Int) {
        if (level >= TRIM_MEMORY_BACKGROUND) {
            AppLog.i("Service", "收到 onTrimMemory level=$level")
        }
        super.onTrimMemory(level)
    }

    override fun onDestroy() {
        isAlive = false
        val requested = stopRequested
        stopRequested = false
        AppLog.i("Service", "通知/保活服务销毁 (主动停止=$requested)")
        if (receiverRegistered) {
            runCatching { unregisterReceiver(systemEventReceiver) }
            receiverRegistered = false
        }
        HzOrchestrator.onServiceDestroyed(applicationContext, serviceToken)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun ensureChannel() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "帧律",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            setShowBadge(false)
        }
        nm.createNotificationChannel(channel)
        val silentChannel = NotificationChannel(
            CHANNEL_ID_SILENT,
            "帧律后台状态",
            NotificationManager.IMPORTANCE_MIN,
        ).apply {
            setShowBadge(false)
            description = "用于保持刷新率的低打扰通知"
        }
        nm.createNotificationChannel(silentChannel)
    }

    private fun updateNotification(rate: RateTier, strategy: LockStrategy, paused: Boolean) {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        val silent = !HzPrefsStore.state.value.showNotification
        nm.notify(NOTIFICATION_ID, buildNotification(rate, strategy, paused, silent))
    }

    private fun buildNotification(
        rate: RateTier,
        strategy: LockStrategy,
        paused: Boolean,
        silent: Boolean,
    ): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        fun actionPi(reqCode: Int, action: String): PendingIntent = PendingIntent.getService(
            this,
            reqCode,
            Intent(this, HzKeepAliveService::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val title = if (paused) "省电模式已暂停" else "当前刷新率 ${rate.shortLabel}"
        val text = if (paused) "退出省电模式后会自动恢复" else "点按下方按钮可快速切换"

        val builder = Notification.Builder(this, if (silent) CHANNEL_ID_SILENT else CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_tile_hz)
            .setContentTitle(if (silent && !paused) "帧律正在保持刷新率" else title)
            .setContentText(if (silent && !paused) "当前 ${rate.shortLabel}" else text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setContentIntent(openIntent)
        if (silent) {
            builder.setPriority(Notification.PRIORITY_MIN)
        } else {
            builder
                .addAction(Notification.Action.Builder(null, "120Hz", actionPi(1, ACTION_SET_120)).build())
                .addAction(Notification.Action.Builder(null, "144Hz", actionPi(2, ACTION_SET_144)).build())
                .addAction(Notification.Action.Builder(null, "自动", actionPi(3, ACTION_RELEASE)).build())
        }
        return builder.build()
    }

    companion object {
        /** 当前进程内通知/保活服务是否存活。 */
        @Volatile
        var isAlive: Boolean = false
            private set

        @Volatile
        private var stopRequested: Boolean = false

        internal const val CHANNEL_ID = "findx10_hz_lock_channel"
        internal const val CHANNEL_ID_SILENT = "findx10_hz_lock_keepalive"
        private const val NOTIFICATION_ID = 10144
        private const val EXTRA_RATE_ID = "extra_rate_id"
        private const val EXTRA_STRATEGY = "extra_strategy"
        private const val EXTRA_STARTED_AS_FGS = "extra_started_as_fgs"
        private const val ACTION_SET_120 = "com.framely.android.action.SET_120"
        private const val ACTION_SET_144 = "com.framely.android.action.SET_144"
        private const val ACTION_RELEASE = "com.framely.android.action.RELEASE"

        fun startOrUpdate(context: Context, rate: RateTier, strategy: LockStrategy) {
            HzPrefsStore.init(context)
            stopRequested = false
            val intent = Intent(context, HzKeepAliveService::class.java).apply {
                putExtra(EXTRA_RATE_ID, rate.rateId)
                putExtra(EXTRA_STRATEGY, strategy.code)
                putExtra(EXTRA_STARTED_AS_FGS, true)
            }
            val fgsStarted = runCatching { ContextCompat.startForegroundService(context, intent) }
                .onFailure { AppLog.w("Service", "启动前台通知服务失败: ${it.javaClass.simpleName}: ${it.message}") }
                .isSuccess
            if (!fgsStarted) {
                runCatching { context.startService(intent) }
                    .onFailure { AppLog.w("Service", "回退启动通知服务失败: ${it.javaClass.simpleName}: ${it.message}") }
            }
        }

        fun refreshNotificationMode(context: Context) {
            HzPrefsStore.init(context)
            val state = HzPrefsStore.state.value
            val rate = state.effectiveTargetRate
            val needService = rate != RateTier.AUTO && (state.showNotification || HzOrchestrator.requiresKeepAliveService())
            AppLog.i(
                "Service",
                "刷新通知模式: showNotification=${state.showNotification}, ${rate.label}/${state.strategy.title}, 需要服务=$needService",
            )
            context.getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID)
            if (needService) {
                startOrUpdate(context, rate, state.strategy)
            } else {
                stop(context)
            }
        }

        fun stop(context: Context) {
            stopRequested = true
            runCatching {
                context.stopService(Intent(context, HzKeepAliveService::class.java))
            }
            context.getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID)
        }
    }
}
