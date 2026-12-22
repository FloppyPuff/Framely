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
                    HzOrchestrator.reassertFromService(applicationContext, serviceToken)
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        HzPrefsStore.init(this)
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
                HzOrchestrator.applyGlobal(applicationContext, RateTier.HZ_120)
                return START_STICKY
            }
            ACTION_SET_144 -> {
                HzOrchestrator.applyGlobal(applicationContext, RateTier.HZ_144)
                return START_STICKY
            }
            ACTION_RELEASE -> {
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

        if (rate == RateTier.AUTO || !strategy.requiresTokenService) {
            stopSelf()
            return START_NOT_STICKY
        }

        val pm = getSystemService(PowerManager::class.java)
        val paused = pm?.isPowerSaveMode == true && state.autoReleaseOnPowerSave
        val startedViaFgs = intent?.getBooleanExtra(EXTRA_STARTED_AS_FGS, false) == true
        if (state.showNotification || startedViaFgs) {
            startForeground(
                NOTIFICATION_ID,
                buildNotification(rate, strategy, paused),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
            if (!state.showNotification) {
                stopForeground(STOP_FOREGROUND_REMOVE)
                getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID)
            }
        } else {
            stopForeground(STOP_FOREGROUND_REMOVE)
            getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID)
        }
        if (paused) {
            HzOrchestrator.pauseForPowerSave(applicationContext, serviceToken)
        } else {
            HzOrchestrator.attachServiceToken(applicationContext, serviceToken, rate, strategy)
        }
        return START_STICKY
    }

    override fun onDestroy() {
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
    }

    private fun updateNotification(rate: RateTier, strategy: LockStrategy, paused: Boolean) {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        nm.notify(NOTIFICATION_ID, buildNotification(rate, strategy, paused))
    }

    private fun buildNotification(rate: RateTier, strategy: LockStrategy, paused: Boolean): Notification {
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

        val title = if (paused) "省电模式已暂停" else "已锁定 ${rate.shortLabel}"
        val text = if (paused) "退出省电模式后会自动恢复" else "${strategy.title}模式 · 正在保持刷新率"

        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_tile_hz)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openIntent)
            .addAction(Notification.Action.Builder(null, "120Hz", actionPi(1, ACTION_SET_120)).build())
            .addAction(Notification.Action.Builder(null, "144Hz", actionPi(2, ACTION_SET_144)).build())
            .addAction(Notification.Action.Builder(null, "改回自动", actionPi(3, ACTION_RELEASE)).build())
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "findx10_hz_lock_channel"
        private const val NOTIFICATION_ID = 10144
        private const val EXTRA_RATE_ID = "extra_rate_id"
        private const val EXTRA_STRATEGY = "extra_strategy"
        private const val EXTRA_STARTED_AS_FGS = "extra_started_as_fgs"
        private const val ACTION_SET_120 = "com.framely.android.action.SET_120"
        private const val ACTION_SET_144 = "com.framely.android.action.SET_144"
        private const val ACTION_RELEASE = "com.framely.android.action.RELEASE"

        fun startOrUpdate(context: Context, rate: RateTier, strategy: LockStrategy) {
            HzPrefsStore.init(context)
            val showNotif = HzPrefsStore.state.value.showNotification
            val intent = Intent(context, HzKeepAliveService::class.java).apply {
                putExtra(EXTRA_RATE_ID, rate.rateId)
                putExtra(EXTRA_STRATEGY, strategy.code)
            }
            if (showNotif) {
                intent.putExtra(EXTRA_STARTED_AS_FGS, true)
                runCatching { ContextCompat.startForegroundService(context, intent) }
            } else {
                val startedSilently = runCatching {
                    intent.putExtra(EXTRA_STARTED_AS_FGS, false)
                    context.startService(intent)
                    true
                }.getOrDefault(false)
                if (!startedSilently) {
                    // Fallback when started from restricted background without battery whitelist
                    intent.putExtra(EXTRA_STARTED_AS_FGS, true)
                    runCatching { ContextCompat.startForegroundService(context, intent) }
                }
            }
        }

        fun refreshNotificationMode(context: Context) {
            HzPrefsStore.init(context)
            val state = HzPrefsStore.state.value
            val rate = state.effectiveTargetRate
            if (rate != RateTier.AUTO && state.strategy.requiresTokenService) {
                startOrUpdate(context, rate, state.strategy)
            } else {
                // 不需要保活（自动 / 温和策略）时始终清理残留通知，与 showNotification 取值无关
                context.getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID)
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.stopService(Intent(context, HzKeepAliveService::class.java))
            }
            context.getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID)
        }
    }
}
