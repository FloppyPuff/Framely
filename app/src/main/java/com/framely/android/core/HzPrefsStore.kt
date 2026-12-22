package com.framely.android.core

import android.content.Context
import android.content.SharedPreferences
import com.framely.android.ui.theme.LinenColorScheme
import com.framely.android.ui.theme.LinenThemeMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class HzUiState(
    val globalRate: RateTier = RateTier.AUTO,
    val strategy: LockStrategy = LockStrategy.ULTRA_150,
    val bootRestore: Boolean = true,
    val autoReleaseOnPowerSave: Boolean = true,
    val tileCycle144: Boolean = true,
    val excludeFromRecents: Boolean = true,
    val showNotification: Boolean = false,
    val perAppRules: Map<String, RateTier> = emptyMap(),
    val activeForegroundOverridePkg: String? = null,
    val activeForegroundOverrideRate: RateTier? = null,
    val pausedByPowerSave: Boolean = false,
    val lastActionStatus: String = "已就绪",
    val lastActionOk: Boolean = true,
    val colorScheme: LinenColorScheme = LinenColorScheme.SOFT_BENTO,
    val themeMode: LinenThemeMode = LinenThemeMode.SYSTEM,
    val onboardingCompleted: Boolean = false,
) {
    val effectiveTargetRate: RateTier
        get() = activeForegroundOverrideRate ?: globalRate

    val suppressAdfr: Boolean
        get() = strategy.suppressAdfr
}

object HzPrefsStore {
    private const val PREFS_NAME = "findx10_hz_prefs"
    private const val KEY_GLOBAL_RATE = "global_rate_id"
    private const val KEY_STRATEGY = "lock_strategy"
    private const val KEY_BOOT_RESTORE = "boot_restore"
    private const val KEY_POWER_SAVE_RELEASE = "power_save_release"
    private const val KEY_TILE_CYCLE_144 = "tile_cycle_144"
    private const val KEY_EXCLUDE_FROM_RECENTS = "exclude_from_recents"
    private const val KEY_SHOW_NOTIFICATION = "show_notification"
    private const val KEY_PER_APP_RULES = "per_app_rules"
    private const val KEY_PAUSED_BY_POWER_SAVE = "paused_by_power_save"
    private const val KEY_COLOR_SCHEME = "linen_color_scheme"
    private const val KEY_THEME_MODE = "linen_theme_mode"
    private const val KEY_ONBOARDING_COMPLETED = "onboarding_completed"

    private lateinit var prefs: SharedPreferences

    private val _state = MutableStateFlow(HzUiState())
    val state: StateFlow<HzUiState> = _state.asStateFlow()

    @Synchronized
    fun init(context: Context) {
        if (::prefs.isInitialized) return
        prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        _state.value = loadFromPrefs()
    }

    private fun loadFromPrefs(): HzUiState {
        val globalRate = RateTier.fromRateId(prefs.getInt(KEY_GLOBAL_RATE, RateTier.AUTO.rateId))
        val strategy = LockStrategy.fromCode(prefs.getString(KEY_STRATEGY, LockStrategy.ULTRA_150.code))
        val bootRestore = prefs.getBoolean(KEY_BOOT_RESTORE, true)
        val powerSaveRelease = prefs.getBoolean(KEY_POWER_SAVE_RELEASE, true)
        val tileCycle144 = prefs.getBoolean(KEY_TILE_CYCLE_144, true)
        val excludeFromRecents = prefs.getBoolean(KEY_EXCLUDE_FROM_RECENTS, true)
        val showNotification = prefs.getBoolean(KEY_SHOW_NOTIFICATION, false)
        val pausedByPowerSave = prefs.getBoolean(KEY_PAUSED_BY_POWER_SAVE, false)
        val rulesRaw = prefs.getStringSet(KEY_PER_APP_RULES, emptySet()).orEmpty()
        val rules = linkedMapOf<String, RateTier>()
        for (entry in rulesRaw) {
            val sep = entry.lastIndexOf(':')
            if (sep > 0) {
                val pkg = entry.substring(0, sep)
                val id = entry.substring(sep + 1).toIntOrNull() ?: continue
                rules[pkg] = RateTier.fromRateId(id)
            }
        }
        val colorSchemeRaw = prefs.getString(KEY_COLOR_SCHEME, null)
        val colorScheme = LinenColorScheme.entries.firstOrNull { it.name == colorSchemeRaw }
            ?: LinenColorScheme.SOFT_BENTO
        val themeModeRaw = prefs.getString(KEY_THEME_MODE, null)
        val themeMode = LinenThemeMode.entries.firstOrNull { it.name == themeModeRaw }
            ?: LinenThemeMode.SYSTEM
        val onboardingCompleted = prefs.getBoolean(KEY_ONBOARDING_COMPLETED, false)
        return HzUiState(
            globalRate = globalRate,
            strategy = strategy,
            bootRestore = bootRestore,
            autoReleaseOnPowerSave = powerSaveRelease,
            tileCycle144 = tileCycle144,
            excludeFromRecents = excludeFromRecents,
            showNotification = showNotification,
            perAppRules = rules,
            pausedByPowerSave = pausedByPowerSave,
            colorScheme = colorScheme,
            themeMode = themeMode,
            onboardingCompleted = onboardingCompleted,
        )
    }

    fun setGlobalRate(rate: RateTier) {
        prefs.edit().putInt(KEY_GLOBAL_RATE, rate.rateId).apply()
        _state.update { it.copy(globalRate = rate, activeForegroundOverridePkg = null, activeForegroundOverrideRate = null) }
    }

    fun setStrategy(strategy: LockStrategy) {
        prefs.edit().putString(KEY_STRATEGY, strategy.code).apply()
        _state.update { it.copy(strategy = strategy) }
    }

    fun setBootRestore(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_BOOT_RESTORE, enabled).apply()
        _state.update { it.copy(bootRestore = enabled) }
    }

    fun setAutoReleaseOnPowerSave(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_POWER_SAVE_RELEASE, enabled).apply()
        _state.update { it.copy(autoReleaseOnPowerSave = enabled) }
    }

    fun setTileCycle144(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_TILE_CYCLE_144, enabled).apply()
        _state.update { it.copy(tileCycle144 = enabled) }
    }

    fun setExcludeFromRecents(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_EXCLUDE_FROM_RECENTS, enabled).apply()
        _state.update { it.copy(excludeFromRecents = enabled) }
    }

    fun setShowNotification(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SHOW_NOTIFICATION, enabled).apply()
        _state.update { it.copy(showNotification = enabled) }
    }

    /**
     * 运行期省电暂停标记：写入偏好以便进程被回收后仍能据此恢复，
     * 同时进入 [HzUiState] 让 Compose 直接观察。
     */
    fun updatePausedByPowerSave(paused: Boolean) {
        if (::prefs.isInitialized) {
            prefs.edit().putBoolean(KEY_PAUSED_BY_POWER_SAVE, paused).apply()
        }
        _state.update { it.copy(pausedByPowerSave = paused) }
    }

    fun setColorScheme(scheme: LinenColorScheme) {
        prefs.edit().putString(KEY_COLOR_SCHEME, scheme.name).apply()
        _state.update { it.copy(colorScheme = scheme) }
    }

    fun setThemeMode(mode: LinenThemeMode) {
        prefs.edit().putString(KEY_THEME_MODE, mode.name).apply()
        _state.update { it.copy(themeMode = mode) }
    }

    fun setOnboardingCompleted(completed: Boolean) {
        prefs.edit().putBoolean(KEY_ONBOARDING_COMPLETED, completed).apply()
        _state.update { it.copy(onboardingCompleted = completed) }
    }

    fun setPerAppRule(packageName: String, rate: RateTier?) {
        val next = LinkedHashMap(_state.value.perAppRules)
        if (rate == null) {
            next.remove(packageName)
        } else {
            next[packageName] = rate
        }
        persistPerAppRules(next)
        _state.update { it.copy(perAppRules = next) }
    }

    fun clearAllPerAppRules() {
        persistPerAppRules(emptyMap())
        _state.update { it.copy(perAppRules = emptyMap(), activeForegroundOverridePkg = null, activeForegroundOverrideRate = null) }
    }

    fun updateForegroundOverride(packageName: String?, rate: RateTier?) {
        _state.update {
            it.copy(
                activeForegroundOverridePkg = packageName,
                activeForegroundOverrideRate = rate,
            )
        }
    }

    fun updateActionStatus(message: String, ok: Boolean) {
        _state.update { it.copy(lastActionStatus = message, lastActionOk = ok) }
    }

    private fun persistPerAppRules(rules: Map<String, RateTier>) {
        val encoded = rules.entries.map { "${it.key}:${it.value.rateId}" }.toSet()
        prefs.edit().putStringSet(KEY_PER_APP_RULES, encoded).apply()
    }
}
