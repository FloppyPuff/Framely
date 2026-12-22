package com.framely.android.service

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import com.framely.android.core.AppLog
import com.framely.android.core.HzOrchestrator
import com.framely.android.core.HzPrefsStore

/**
 * Optional foreground package watcher:
 * When the user configures per-app rules (e.g. 144Hz for a game, or AUTO for Camera),
 * switches seamlessly upon entering that app and restores the global tier when leaving.
 */
class AppSwitchAccessibilityService : AccessibilityService() {

    private var lastPackage: String? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        HzPrefsStore.init(applicationContext)
        isRunning = true
        AppLog.i("A11y", "无障碍服务已连接")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg == lastPackage) return
        if (pkg in IGNORED_OVERLAY_PACKAGES) return

        lastPackage = pkg
        val rules = HzPrefsStore.state.value.perAppRules
        val matchedTier = rules[pkg]
        AppLog.i("A11y", "前台切换: $pkg → ${matchedTier?.label ?: "跟随全局"}")
        if (matchedTier != null) {
            HzOrchestrator.applyForegroundOverride(applicationContext, pkg, matchedTier)
        } else {
            HzOrchestrator.applyForegroundOverride(applicationContext, null, null)
        }
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        isRunning = false
        AppLog.i("A11y", "无障碍服务已断开")
        HzOrchestrator.applyForegroundOverride(applicationContext, null, null)
        super.onDestroy()
    }

    companion object {
        @Volatile
        var isRunning: Boolean = false
            private set

        internal val IGNORED_OVERLAY_PACKAGES = setOf(
            "com.android.systemui",
            "com.oplus.screenshot",
            "com.oplus.safecenter",
            "com.oplus.exsystemservice",
            "com.oplus.notificationmanager",
            "com.oplus.keyboard",
            "com.coloros.smartsidebar",
            "com.coloros.floatassistant",
            "com.sohu.inputmethod.sogouoem",
            "com.baidu.input_oppo",
            "com.google.android.inputmethod.latin",
        )
    }
}
