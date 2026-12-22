package com.framely.android

import android.Manifest
import android.app.ActivityManager
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.snap
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.framely.android.core.AppLog
import com.framely.android.core.HzOrchestrator
import com.framely.android.core.HzPrefsStore
import com.framely.android.core.LiveRefreshMonitor
import com.framely.android.core.LockStrategy
import com.framely.android.core.OplusScreenModeBridge
import com.framely.android.core.RateTier
import com.framely.android.service.AppSwitchAccessibilityService
import com.framely.android.service.HzKeepAliveService
import com.framely.android.ui.DashboardScreen
import com.framely.android.ui.DashboardTopBar
import com.framely.android.ui.DiagnosticsScreen
import com.framely.android.ui.InstalledAppItem
import com.framely.android.ui.LaunchableAppsCache
import com.framely.android.ui.OnboardingDialog
import com.framely.android.ui.PerAppHelpDialog
import com.framely.android.ui.PerAppScreen
import com.framely.android.ui.PerAppTopBar
import com.framely.android.ui.RefreshSelfTestDialog
import com.framely.android.ui.RestoreDefaultDialog
import com.framely.android.ui.SettingsTopBar
import com.framely.android.ui.UsageLogDialog
import com.framely.android.ui.tabPagerPageTransition
import com.framely.android.ui.components.CadenceNavIcons
import com.framely.android.ui.components.HzExtraIcons
import com.framely.android.ui.components.LinenBottomDockScrim
import com.framely.android.ui.components.LinenFloatingTabBar
import com.framely.android.ui.components.LinenTabItem
import com.framely.android.ui.components.LinenToastMessage
import com.framely.android.ui.components.LinenToastOverlay
import com.framely.android.ui.components.LocalGlassBackdrop
import com.framely.android.ui.components.MainGlassScrollTracker
import com.framely.android.ui.components.cadenceGlassSource
import com.framely.android.ui.components.rememberCadenceGlassBackdropState
import com.framely.android.ui.navigation.TapSwitchDriveGate
import com.framely.android.ui.theme.CadenceMotion
import com.framely.android.ui.theme.LinenCobaltTheme
import com.framely.android.ui.theme.LinenColorScheme
import com.framely.android.ui.theme.LinenDisplayFont
import com.framely.android.ui.theme.LinenThemeMode
import com.framely.android.ui.theme.LocalLinenColors
import com.framely.android.ui.theme.rememberReducedMotion
import com.framely.android.ui.motion.MotionSpeedPreset
import com.framely.android.ui.motion.rememberEffectiveMotionSpeed
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

class MainActivity : ComponentActivity() {

    private lateinit var refreshMonitor: LiveRefreshMonitor

    private val requestNotifPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* optional notification permission for FGS banner */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }

        HzPrefsStore.init(applicationContext)
        applyExcludeFromRecents(HzPrefsStore.state.value.excludeFromRecents)
        refreshMonitor = LiveRefreshMonitor(this, window)

        maybeRequestNotificationPermissionIfEnabled()

        setContent {
            val uiState by HzPrefsStore.state.collectAsState()
            LinenCobaltTheme(
                themeMode = uiState.themeMode,
                colorScheme = uiState.colorScheme,
                displayFont = LinenDisplayFont.SPACE_GROTESK,
                hapticsEnabled = true,
                motionSpeed = MotionSpeedPreset.SMOOTH,
                glassBlurEnabled = true,
                glassButtonsEnabled = true,
            ) {
                FindX10HzApp(
                    monitor = refreshMonitor,
                    onApplyGlobal = { rate ->
                        HzOrchestrator.applyGlobal(applicationContext, rate)
                        refreshMonitor.refreshSnapshot()
                    },
                    onToggleSuppressAdfr = { enabled ->
                        val strategy = if (enabled) LockStrategy.ULTRA_150 else LockStrategy.STRONG_140
                        val currentRate = HzPrefsStore.state.value.globalRate
                        HzPrefsStore.setStrategy(strategy)
                        if (currentRate != RateTier.AUTO) {
                            HzOrchestrator.applyGlobal(applicationContext, currentRate, strategy)
                            refreshMonitor.refreshSnapshot()
                        } else {
                            HzPrefsStore.updateActionStatus(
                                if (enabled) "已开启防止静止降频" else "已允许静止动态降频",
                                true,
                            )
                        }
                    },
                    onSetPerApp = { pkg, tier ->
                        HzOrchestrator.setPerAppPin(applicationContext, pkg, tier)
                    },
                    onClearAllPerApp = {
                        HzOrchestrator.clearAllPerAppPins(applicationContext)
                    },
                    onToggleExcludeFromRecents = { enabled ->
                        HzPrefsStore.setExcludeFromRecents(enabled)
                        applyExcludeFromRecents(enabled)
                    },
                    onToggleShowNotification = { enabled ->
                        HzPrefsStore.setShowNotification(enabled)
                        if (enabled) maybeRequestNotificationPermissionIfEnabled()
                        HzKeepAliveService.refreshNotificationMode(applicationContext)
                    },
                    onSelectColorScheme = { scheme ->
                        HzPrefsStore.setColorScheme(scheme)
                    },
                    onSelectThemeMode = { mode ->
                        HzPrefsStore.setThemeMode(mode)
                    },
                    onReadLiveHz = {
                        refreshMonitor.refreshSnapshot()
                        refreshMonitor.telemetry.value.physicalHz
                    },
                    onProbeRate = { rate ->
                        HzOrchestrator.probeGlobalLock(applicationContext, rate)
                        refreshMonitor.refreshSnapshot()
                    },
                    onEndProbe = {
                        HzOrchestrator.endProbe(applicationContext)
                        refreshMonitor.refreshSnapshot()
                    },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // 校准省电暂停状态，并检查保活 token 是否已随系统回收/进程重启丢失；必要时重建完整锁定
        HzOrchestrator.ensureActiveLock(applicationContext)
        applyExcludeFromRecents(HzPrefsStore.state.value.excludeFromRecents)
    }

    override fun onStop() {
        super.onStop()
        applyExcludeFromRecents(HzPrefsStore.state.value.excludeFromRecents)
    }

    private fun applyExcludeFromRecents(exclude: Boolean) {
        val am = getSystemService(ActivityManager::class.java) ?: return
        for (task in am.appTasks) {
            runCatching { task.setExcludeFromRecents(exclude) }
        }
    }

    private fun maybeRequestNotificationPermissionIfEnabled() {
        if (!HzPrefsStore.state.value.showNotification) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                requestNotifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FindX10HzApp(
    monitor: LiveRefreshMonitor,
    onApplyGlobal: (RateTier) -> Unit,
    onToggleSuppressAdfr: (Boolean) -> Unit,
    onSetPerApp: (String, RateTier?) -> Unit,
    onClearAllPerApp: () -> Unit,
    onToggleExcludeFromRecents: (Boolean) -> Unit,
    onToggleShowNotification: (Boolean) -> Unit,
    onSelectColorScheme: (LinenColorScheme) -> Unit,
    onSelectThemeMode: (LinenThemeMode) -> Unit,
    onReadLiveHz: () -> Float,
    onProbeRate: (RateTier) -> Unit,
    onEndProbe: () -> Unit,
) {
    val uiState by HzPrefsStore.state.collectAsState()
    val telemetry by monitor.telemetry.collectAsState()
    val serviceReady = remember { OplusScreenModeBridge.isServiceAvailable() }
    val context = LocalContext.current
    val colors = LocalLinenColors.current
    val scope = rememberCoroutineScope()

    val pagerState = rememberPagerState(initialPage = 0, pageCount = { 3 })
    val reducedMotion = rememberReducedMotion()
    val effectiveMotionSpeed = rememberEffectiveMotionSpeed()
    val pagerSnapSpring = remember(effectiveMotionSpeed) {
        CadenceMotion.spatialSpring(CadenceMotion.Spatial.PagerSnap, effectiveMotionSpeed)
    }
    val glassBackdrop = rememberCadenceGlassBackdropState()
    val scrollTracker = remember { MainGlassScrollTracker() }
    val dashboardScroll = rememberScrollState()
    val perAppListState = rememberLazyListState()
    val settingsScroll = rememberScrollState()

    SideEffect {
        scrollTracker.register(0, dashboardScroll)
        scrollTracker.register(2, settingsScroll)
    }

    // 无障碍监听态：回到前台时刷新，用于应用页顶栏状态胶囊与首页跨页摘要
    var a11yRunning by remember { mutableStateOf(AppSwitchAccessibilityService.isRunning) }
    LifecycleResumeEffect(Unit) {
        a11yRunning = AppSwitchAccessibilityService.isRunning
        onPauseOrDispose { }
    }
    val openAccessibilitySettings: () -> Unit = {
        runCatching {
            context.startActivity(
                android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }.onFailure { AppLog.w("UI", "打开无障碍设置失败: ${it.javaClass.simpleName}: ${it.message}") }
    }

    // 应用列表进程级预取（首页摘要与按应用页共用同一份缓存）
    val installedApps by produceState<List<InstalledAppItem>?>(
        initialValue = LaunchableAppsCache.peek(),
        context,
    ) {
        if (value == null) {
            value = LaunchableAppsCache.getOrLoad(context)
        }
    }
    val pendingRecommendedCount = installedApps.orEmpty().count { item ->
        val rec = item.recommendedTier
        rec != null && uiState.perAppRules[item.packageName] != rec
    }

    // 实时刷新率历史采样（按 0.5s 周期采样，不依赖 physicalHz 变化；目标档位变化时重置窗口）
    var hzHistory by remember { mutableStateOf(List(28) { 0f }) }
    val historyTargetHz = if (uiState.effectiveTargetRate == RateTier.AUTO) 120 else uiState.effectiveTargetRate.hz
    LaunchedEffect(monitor, historyTargetHz) {
        val initial = monitor.telemetry.value.physicalHz
        hzHistory = if (initial > 0f) List(28) { initial } else List(28) { 0f }
        while (true) {
            val hz = monitor.telemetry.value.physicalHz
            if (hz > 0f) {
                val current = hzHistory
                val seeded = if (current.none { it > 0f }) List(28) { hz } else current
                hzHistory = seeded.drop(1) + hz
            }
            delay(500L)
        }
    }

    val driveGate = remember { TapSwitchDriveGate() }
    var isTapPagerDriven by remember { mutableStateOf(false) }
    var isDragSettleInProgress by remember { mutableStateOf(false) }
    var isDockDragging by remember { mutableStateOf(false) }

    var toast by remember { mutableStateOf<LinenToastMessage?>(null) }
    var toastSeq by remember { mutableLongStateOf(0L) }
    var toastActionLabel by remember { mutableStateOf<String?>(null) }
    var toastAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var showRestoreDialog by remember { mutableStateOf(false) }
    var showSelfTestDialog by remember { mutableStateOf(false) }
    var showHelpDialog by remember { mutableStateOf(false) }
    var showUsageLogDialog by remember { mutableStateOf(false) }
    var showOnboardingDialog by remember { mutableStateOf(!uiState.onboardingCompleted) }
    val showToast: (String, Boolean) -> Unit = { message, isError ->
        toastSeq += 1L
        toastActionLabel = null
        toastAction = null
        toast = LinenToastMessage(
            id = toastSeq,
            message = message,
            isError = isError,
        )
    }
    val showActionToast: (String, String, () -> Unit) -> Unit = { message, actionLabel, action ->
        toastSeq += 1L
        toastActionLabel = actionLabel
        toastAction = action
        toast = LinenToastMessage(
            id = toastSeq,
            message = message,
            isError = false,
        )
    }

    // 仅在前台（RESUMED）采样遥测；FrameMetrics 监听完全被动，不会自行请求帧
    LifecycleResumeEffect(monitor) {
        monitor.start()
        onPauseOrDispose { monitor.stop() }
    }

    // 全局实时玻璃源：翻页与三页纵向滚动均作为绘制期 Snapshot 键，零重组逐帧重录
    glassBackdrop.invalidationProvider = {
        val page = pagerState.currentPage
        val offset = (pagerState.currentPageOffsetFraction * 1000f).toInt()
        var hash = page * 31 + offset
        for (i in 0..2) {
            hash = hash * 31 + scrollTracker.readScrollValue(i)
        }
        hash * 31 + perAppListState.firstVisibleItemIndex * 997 + perAppListState.firstVisibleItemScrollOffset
    }
    glassBackdrop.activeScrollProvider = {
        pagerState.isScrollInProgress ||
            perAppListState.isScrollInProgress ||
            scrollTracker.isScrolling(0) ||
            scrollTracker.isScrolling(2)
    }

    val tabItems = remember {
        listOf(
            LinenTabItem(
                label = "首页",
                icon = HzExtraIcons.GaugeOutline,
                selectedIcon = HzExtraIcons.GaugeFilled,
            ),
            LinenTabItem(
                label = "应用",
                icon = CadenceNavIcons.ScheduleOutline,
                selectedIcon = CadenceNavIcons.ScheduleFilled,
            ),
            LinenTabItem(
                label = "设置",
                icon = CadenceNavIcons.SettingsOutline,
                selectedIcon = CadenceNavIcons.SettingsFilled,
                rotateDegreesOnSelect = 32f,
            ),
        )
    }

    val handleTabSelect: (Int, Boolean) -> Unit = { target, fromDragRelease ->
        val targetPage = target.coerceIn(0, 2)
        val alreadySettled = pagerState.currentPage == targetPage &&
            abs(pagerState.currentPageOffsetFraction) < 0.001f &&
            !pagerState.isScrollInProgress &&
            !isTapPagerDriven &&
            !isDragSettleInProgress &&
            !isDockDragging
        if (!alreadySettled) {
            if (fromDragRelease) {
                // 松手切页：拖拽期间页面保持不动，松手后 Pager 从当前页做景深弹簧切页；
                // 底栏透镜自行从拖拽位置回弹，因此不让底栏跟随 Pager 进度，避免透镜回跳
                val token = driveGate.beginPagerSyncedSettlement()
                isDragSettleInProgress = true
                scope.launch {
                    try {
                        pagerState.animateScrollToPage(
                            page = targetPage,
                            animationSpec = if (reducedMotion) snap() else pagerSnapSpring,
                        )
                    } finally {
                        if (driveGate.isCurrent(token)) {
                            driveGate.release(token)
                            isDragSettleInProgress = false
                        }
                    }
                }
            } else {
                // 点击切页：底栏透镜与 Pager 进度实时同步，保持同一物理弹簧节奏
                val token = driveGate.beginTapDriven()
                isTapPagerDriven = true
                scope.launch {
                    try {
                        pagerState.animateScrollToPage(
                            page = targetPage,
                            animationSpec = if (reducedMotion) snap() else pagerSnapSpring,
                        )
                    } finally {
                        if (driveGate.isCurrent(token)) {
                            driveGate.release(token)
                            isTapPagerDriven = false
                        }
                    }
                }
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.paper),
    ) {
        // 1. 底层实时玻璃源：仅承载 3 页 Pager 内容，绝不嵌套任何采样玻璃或悬浮层
        Box(
            modifier = Modifier
                .fillMaxSize()
                .cadenceGlassSource(glassBackdrop),
        ) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
                beyondViewportPageCount = 1, // 保持相邻页（含分应用）常驻组合，切页不重建列表
                key = { it },
            ) { page ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .tabPagerPageTransition(
                            pagerState = pagerState,
                            page = page,
                            reducedMotion = reducedMotion,
                        ),
                ) {
                    when (page) {
                        0 -> DashboardScreen(
                            uiState = uiState,
                            telemetry = telemetry,
                            hzHistory = hzHistory,
                            serviceReady = serviceReady,
                            a11yRunning = a11yRunning,
                            pendingRecommendedCount = pendingRecommendedCount,
                            onSelectRate = onApplyGlobal,
                            onOpenApps = { handleTabSelect(1, false) },
                            onShowToast = showToast,
                            scrollState = dashboardScroll,
                        )

                        1 -> PerAppScreen(
                            uiState = uiState,
                            apps = installedApps,
                            a11yRunning = a11yRunning,
                            onSetPerAppRule = onSetPerApp,
                            onClearAll = onClearAllPerApp,
                            onOpenAccessibility = openAccessibilitySettings,
                            onShowToast = showToast,
                            onShowActionToast = showActionToast,
                            listState = perAppListState,
                        )

                        else -> DiagnosticsScreen(
                            uiState = uiState,
                            serviceReady = serviceReady,
                            scrollState = settingsScroll,
                            onToggleSuppressAdfr = onToggleSuppressAdfr,
                            onToggleBootRestore = { HzPrefsStore.setBootRestore(it) },
                            onTogglePowerSaveRelease = { HzOrchestrator.setPowerSaveAutoRelease(context, it) },
                            onToggleTile144 = { HzPrefsStore.setTileCycle144(it) },
                            onToggleExcludeFromRecents = onToggleExcludeFromRecents,
                            onToggleShowNotification = onToggleShowNotification,
                            onSelectColorScheme = onSelectColorScheme,
                            onSelectThemeMode = onSelectThemeMode,
                            onRequestSelfTest = { showSelfTestDialog = true },
                            onRequestOnboarding = { showOnboardingDialog = true },
                            onRequestUsageLog = { showUsageLogDialog = true },
                            onRequestRestoreDefault = { showRestoreDialog = true },
                            onShowToast = showToast,
                        )
                    }
                }
            }
        }

        // 2. 同级兄弟浮层：顶栏 / 底栏 / Toast 共享同一 backdrop 采样源
        CompositionLocalProvider(LocalGlassBackdrop provides glassBackdrop) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val pageWidthPx = constraints.maxWidth.toFloat()
                val pagerPosition: () -> Float = {
                    pagerState.currentPage + pagerState.currentPageOffsetFraction
                }

                // 2.1 随 Pager 横滑的折叠顶栏（每页独立滚动状态）
                val settledPage by remember { derivedStateOf { pagerState.settledPage } }
                Box(modifier = Modifier.fillMaxSize().zIndex(4f)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.TopCenter)
                            .graphicsLayer {
                                translationX = (0f - pagerPosition()) * pageWidthPx
                            },
                    ) {
                        DashboardTopBar(
                            serviceReady = serviceReady,
                            pulseActive = settledPage == 0,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.TopCenter)
                            .graphicsLayer {
                                translationX = (1f - pagerPosition()) * pageWidthPx
                            },
                    ) {
                        PerAppTopBar(
                            a11yRunning = a11yRunning,
                            onOpenAccessibility = openAccessibilitySettings,
                            onShowHelp = { showHelpDialog = true },
                            pulseActive = settledPage == 1,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.TopCenter)
                            .graphicsLayer {
                                translationX = (2f - pagerPosition()) * pageWidthPx
                            },
                    ) {
                        SettingsTopBar()
                    }
                }

                // 2.2 底部渐隐遮罩（关闭实时玻璃时兜底）
                LinenBottomDockScrim(modifier = Modifier.align(Alignment.BottomCenter))

                // 2.3 悬浮液态玻璃底栏
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .zIndex(5f),
                ) {
                    LinenFloatingTabBar(
                        items = tabItems,
                        selectedIndex = pagerState.currentPage,
                        onSelect = { handleTabSelect(it, false) },
                        onSelectWithSource = { target, fromDragRelease ->
                            handleTabSelect(target, fromDragRelease)
                        },
                        onDragStateChanged = { dragging ->
                            isDockDragging = dragging
                            if (dragging) {
                                driveGate.beginNonTapDriven()
                                isTapPagerDriven = false
                                isDragSettleInProgress = false
                            }
                        },
                        swipePositionProvider = {
                            pagerState.currentPage + pagerState.currentPageOffsetFraction
                        },
                        isSwipeActive = isTapPagerDriven ||
                            (pagerState.isScrollInProgress && !isDockDragging && !isDragSettleInProgress),
                        showBottomScrim = false,
                    )
                }

                // 2.4 悬浮 Toast（支持「撤销」等轻操作）
                LinenToastOverlay(
                    toast = toast,
                    onDismiss = {
                        toast = null
                        toastActionLabel = null
                        toastAction = null
                    },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .zIndex(10f),
                    bottomPadding = 74.dp,
                    actionLabel = toastActionLabel,
                    onAction = toastAction,
                )

                // 2.5 应用刷新率选项说明弹窗
                PerAppHelpDialog(
                    visible = showHelpDialog,
                    currentGlobalLabel = if (uiState.globalRate == RateTier.AUTO) {
                        "自动"
                    } else {
                        uiState.globalRate.shortLabel
                    },
                    onDismiss = { showHelpDialog = false },
                )

                // 2.6 屏幕刷新率实时自检弹窗
                RefreshSelfTestDialog(
                    visible = showSelfTestDialog,
                    onDismiss = { showSelfTestDialog = false },
                    onProbeRate = onProbeRate,
                    onEndProbe = onEndProbe,
                    onReadLiveHz = onReadLiveHz,
                )

                // 2.7 恢复默认二次确认弹窗（复用 LinenModalDialog，zIndex 50 浮于底栏与顶栏之上）
                RestoreDefaultDialog(
                    visible = showRestoreDialog,
                    onDismiss = { showRestoreDialog = false },
                    onConfirm = {
                        showRestoreDialog = false
                        onApplyGlobal(RateTier.AUTO)
                        showToast("已恢复默认，全局刷新率回到自动", false)
                    },
                )

                // 2.8 使用日志弹窗（查看 / 复制 / 清空本机诊断日志）
                UsageLogDialog(
                    visible = showUsageLogDialog,
                    onDismiss = { showUsageLogDialog = false },
                )

                // 2.9 首次启动与设置页重看引导弹窗（位于 cadenceGlassSource 兄弟浮层区）
                OnboardingDialog(
                    visible = showOnboardingDialog,
                    onFinish = {
                        showOnboardingDialog = false
                        if (!uiState.onboardingCompleted) {
                            HzPrefsStore.setOnboardingCompleted(true)
                        }
                    },
                )
            }
        }
    }
}
