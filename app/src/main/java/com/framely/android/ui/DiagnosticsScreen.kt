package com.framely.android.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.framely.android.core.AppLog
import com.framely.android.core.HzUiState
import com.framely.android.core.RateTier
import com.framely.android.ui.components.CadenceLineIcons
import com.framely.android.ui.components.HzExtraIcons
import com.framely.android.ui.components.LinenBottomDockContentSpacer
import com.framely.android.ui.components.LinenFormCaption
import com.framely.android.ui.components.LinenGroupedCard
import com.framely.android.ui.components.LinenModalDialog
import com.framely.android.ui.components.LinenSegmentedPillRow
import com.framely.android.ui.components.LinenSwitchRow
import com.framely.android.ui.components.linenEdgeArrivalHaptics
import com.framely.android.ui.haptics.LocalLinenHaptics
import com.framely.android.ui.theme.ContinuousRoundedCornerShape
import com.framely.android.ui.theme.DisplayFontFamily
import com.framely.android.ui.theme.LinenColorScheme
import com.framely.android.ui.theme.LinenThemeMode
import com.framely.android.ui.theme.LocalLinenColors
import com.framely.android.ui.theme.LocalLinenTypography
import com.framely.android.ui.theme.rememberReducedMotion
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.withContext
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val ColorSchemeLabels = listOf("雾紫", "黑白")
private val ThemeModeLabels = listOf("自动", "浅色", "深色")

private fun displayModelName(model: String): String =
    if (model.equals("PMW110", ignoreCase = true)) "Find X10 ($model)" else model

@Composable
fun SettingsTopBar() {
    HzPageHeader(title = "设置")
}

@Composable
fun DiagnosticsScreen(
    uiState: HzUiState,
    serviceReady: Boolean,
    scrollState: ScrollState,
    onToggleSuppressAdfr: (Boolean) -> Unit,
    onToggleBootRestore: (Boolean) -> Unit,
    onTogglePowerSaveRelease: (Boolean) -> Unit,
    onToggleTile144: (Boolean) -> Unit,
    onToggleExcludeFromRecents: (Boolean) -> Unit,
    onToggleShowNotification: (Boolean) -> Unit,
    onSelectColorScheme: (LinenColorScheme) -> Unit,
    onSelectThemeMode: (LinenThemeMode) -> Unit,
    onRequestSelfTest: () -> Unit,
    onRequestOnboarding: () -> Unit,
    onRequestUsageLog: () -> Unit,
    onRequestRestoreDefault: () -> Unit,
    onShowToast: (String, Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLinenColors.current
    val typography = LocalLinenTypography.current
    val haptics = LocalLinenHaptics.current
    val topContentPadding = rememberHzTopContentPadding()
    val themeModeIndex = when (uiState.themeMode) {
        LinenThemeMode.SYSTEM -> 0
        LinenThemeMode.LIGHT -> 1
        LinenThemeMode.DARK -> 2
    }

    val rowTitleStyle = typography.rowLabel.copy(
        fontFamily = DisplayFontFamily,
        fontSize = 14.5.sp,
        fontWeight = FontWeight.SemiBold,
        lineHeight = 19.sp,
    )
    val rowValueStyle = typography.rowSub.copy(
        fontFamily = DisplayFontFamily,
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium,
        fontFeatureSettings = "tnum",
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .linenEdgeArrivalHaptics(scrollState)
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp),
    ) {
        Spacer(Modifier.height(topContentPadding))

        // 1. 功能开关组
        LinenFormCaption(text = "功能")
        LinenGroupedCard {
            LinenSwitchRow(
                icon = CadenceLineIcons.MotionSpeed,
                label = "防止静止降频",
                description = "关闭后，静止画面可自动降频更省电",
                checked = uiState.suppressAdfr,
                onCheckedChange = onToggleSuppressAdfr,
            )
            CardDivider(startIndent = 50.dp)
            LinenSwitchRow(
                icon = CadenceLineIcons.Restore,
                label = "重启手机后自动恢复",
                checked = uiState.bootRestore,
                onCheckedChange = onToggleBootRestore,
            )
            CardDivider(startIndent = 50.dp)
            LinenSwitchRow(
                icon = HzExtraIcons.BatterySaver,
                label = "省电时暂停，退出后恢复",
                checked = uiState.autoReleaseOnPowerSave,
                onCheckedChange = onTogglePowerSaveRelease,
            )
            CardDivider(startIndent = 50.dp)
            LinenSwitchRow(
                icon = CadenceLineIcons.Widgets,
                label = "快捷开关支持 144Hz",
                description = "可在手机控制中心添加快捷开关",
                checked = uiState.tileCycle144,
                onCheckedChange = onToggleTile144,
            )
            CardDivider(startIndent = 50.dp)
            LinenSwitchRow(
                icon = HzExtraIcons.VisibilityOff,
                label = "最近任务中隐藏",
                checked = uiState.excludeFromRecents,
                onCheckedChange = onToggleExcludeFromRecents,
            )
            CardDivider(startIndent = 50.dp)
            LinenSwitchRow(
                icon = CadenceLineIcons.Bell,
                label = "显示常驻通知",
                description = "关闭后不显示通知，刷新率依然生效",
                checked = uiState.showNotification,
                onCheckedChange = onToggleShowNotification,
            )
        }

        Spacer(Modifier.height(20.dp))

        // 2. 外观
        LinenFormCaption(text = "外观")
        LinenGroupedCard {
            AppearanceSegmentedRow(
                title = "配色",
                titleStyle = rowTitleStyle,
                options = ColorSchemeLabels,
                selectedIndex = if (uiState.colorScheme == LinenColorScheme.PURE_MONO) 1 else 0,
                onSelect = { index ->
                    val target = if (index == 1) LinenColorScheme.PURE_MONO else LinenColorScheme.SOFT_BENTO
                    onSelectColorScheme(target)
                    onShowToast("已换成${ColorSchemeLabels[index]}配色", false)
                },
            )
            CardDivider(startIndent = 16.dp)
            AppearanceSegmentedRow(
                title = "模式",
                titleStyle = rowTitleStyle,
                options = ThemeModeLabels,
                selectedIndex = themeModeIndex,
                onSelect = { index ->
                    val target = when (index) {
                        0 -> LinenThemeMode.SYSTEM
                        1 -> LinenThemeMode.LIGHT
                        else -> LinenThemeMode.DARK
                    }
                    onSelectThemeMode(target)
                    val message = if (target == LinenThemeMode.SYSTEM) {
                        "已切换为跟随系统"
                    } else {
                        "已切换为${ThemeModeLabels[index]}模式"
                    }
                    onShowToast(message, false)
                },
            )
        }

        Spacer(Modifier.height(20.dp))

        // 3. 工具与帮助
        LinenFormCaption(text = "工具与帮助")
        LinenGroupedCard {
            val testInteraction = remember { MutableInteractionSource() }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = testInteraction,
                        indication = null,
                    ) {
                        haptics.tick()
                        onRequestSelfTest()
                    }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = CadenceLineIcons.MotionSpeed,
                    contentDescription = null,
                    tint = colors.secondary,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = "测试刷新率",
                    style = rowTitleStyle,
                    color = colors.ink,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = CadenceLineIcons.ChevronRight,
                    contentDescription = null,
                    tint = colors.tertiary,
                    modifier = Modifier.size(16.dp),
                )
            }
            CardDivider(startIndent = 50.dp)
            val guideInteraction = remember { MutableInteractionSource() }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = guideInteraction,
                        indication = null,
                    ) {
                        haptics.tick()
                        onRequestOnboarding()
                    }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = CadenceLineIcons.Info,
                    contentDescription = null,
                    tint = colors.secondary,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = "使用引导",
                    style = rowTitleStyle,
                    color = colors.ink,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = CadenceLineIcons.ChevronRight,
                    contentDescription = null,
                    tint = colors.tertiary,
                    modifier = Modifier.size(16.dp),
                )
            }
            CardDivider(startIndent = 50.dp)
            val logInteraction = remember { MutableInteractionSource() }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = logInteraction,
                        indication = null,
                    ) {
                        haptics.tick()
                        onRequestUsageLog()
                    }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = CadenceLineIcons.Note,
                    contentDescription = null,
                    tint = colors.secondary,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = "使用日志",
                    style = rowTitleStyle,
                    color = colors.ink,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "查看",
                    style = rowValueStyle,
                    color = colors.secondary,
                )
            }
            CardDivider(startIndent = 50.dp)
            val restoreInteraction = remember { MutableInteractionSource() }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = restoreInteraction,
                        indication = null,
                    ) {
                        haptics.tick()
                        onRequestRestoreDefault()
                    }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = HzExtraIcons.RotateCcw,
                    contentDescription = null,
                    tint = colors.secondary,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = "恢复默认设置",
                    style = rowTitleStyle,
                    color = colors.ink,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "回到自动",
                    style = rowValueStyle,
                    color = colors.secondary,
                )
            }
        }

        Spacer(Modifier.height(20.dp))

        // 4. 设备信息
        LinenFormCaption(text = "设备信息")
        LinenGroupedCard {
            InfoRow(
                title = "手机型号",
                titleStyle = rowTitleStyle,
                valueStyle = rowValueStyle,
                value = displayModelName(Build.MODEL),
            )
            CardDivider(startIndent = 16.dp)
            InfoRow(
                title = "系统版本",
                titleStyle = rowTitleStyle,
                valueStyle = rowValueStyle,
                value = "Android ${Build.VERSION.RELEASE}",
            )
            CardDivider(startIndent = 16.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "支持状态",
                    style = rowTitleStyle,
                    color = colors.ink,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .background(if (serviceReady) colors.success else colors.danger, ContinuousRoundedCornerShape(3.dp)),
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = if (serviceReady) "已支持" else "暂不支持",
                    style = rowValueStyle.copy(fontWeight = FontWeight.SemiBold),
                    color = if (serviceReady) colors.success else colors.danger,
                )
            }
        }

        Spacer(Modifier.height(8.dp))
        LinenBottomDockContentSpacer()
    }
}

@Composable
private fun AppearanceSegmentedRow(
    title: String,
    titleStyle: androidx.compose.ui.text.TextStyle,
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
) {
    val colors = LocalLinenColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = titleStyle,
            color = colors.ink,
            modifier = Modifier.weight(1f),
        )
        LinenSegmentedPillRow(
            options = options,
            selectedIndex = selectedIndex,
            onSelect = onSelect,
            unselectedFontWeight = FontWeight.Normal,
            height = 34.dp,
            cornerRadius = 12.dp,
            modifier = Modifier.width(if (options.size >= 3) 168.dp else 148.dp),
        )
    }
}

@Composable
private fun InfoRow(
    title: String,
    titleStyle: androidx.compose.ui.text.TextStyle,
    valueStyle: androidx.compose.ui.text.TextStyle,
    value: String,
) {
    val colors = LocalLinenColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = titleStyle,
            color = colors.ink,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            style = valueStyle,
            color = colors.secondary,
        )
    }
}

/** 使用日志弹窗：查看、复制与清空本机诊断日志（作为兄弟浮层渲染）。 */
@Composable
fun UsageLogDialog(
    visible: Boolean,
    onDismiss: () -> Unit,
) {
    val colors = LocalLinenColors.current
    val typography = LocalLinenTypography.current
    val haptics = LocalLinenHaptics.current
    val context = LocalContext.current
    val logScroll = rememberScrollState()
    val logShape = remember { ContinuousRoundedCornerShape(14.dp) }
    var logText by remember { mutableStateOf("") }
    var eventCount by remember { mutableStateOf(0) }
    var clearArmed by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf("") }
    var feedbackIsError by remember { mutableStateOf(false) }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) {
            val exported = runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(AppLog.exportJson(context).toByteArray(Charsets.UTF_8))
                    true
                } ?: false
            }.getOrDefault(false)
            feedbackIsError = !exported
            feedback = if (exported) "已导出日志文件" else "导出失败，请重试"
            if (exported) haptics.confirm() else haptics.reject()
        }
    }

    LaunchedEffect(visible) {
        if (visible) {
            clearArmed = false
            feedback = ""
            logText = AppLog.snapshot().ifBlank { "暂无日志" }
            eventCount = AppLog.entryCount()
        }
    }
    // 打开或刷新后滚到最新一条
    LaunchedEffect(visible, logText) {
        if (!visible) return@LaunchedEffect
        snapshotFlow { logScroll.maxValue }
            .filter { it > 0 }
            .firstOrNull()
        logScroll.scrollTo(logScroll.maxValue)
    }
    LaunchedEffect(feedback) {
        if (feedback.isNotEmpty()) {
            delay(2200L)
            feedback = ""
        }
    }

    LinenModalDialog(
        visible = visible,
        onDismissRequest = onDismiss,
        title = "使用日志",
        dismissButton = {
            HzDialogButton(
                text = if (clearArmed) "确认清空" else "清空日志",
                primary = false,
                onClick = {
                    if (!clearArmed) {
                        clearArmed = true
                        haptics.tick()
                    } else {
                        AppLog.clear()
                        clearArmed = false
                        logText = AppLog.snapshot().ifBlank { "暂无日志" }
                        eventCount = AppLog.entryCount()
                        feedbackIsError = false
                        feedback = "日志已清空"
                        haptics.confirm()
                    }
                },
                modifier = Modifier.weight(1f),
            )
        },
        confirmButton = {
            HzDialogButton(
                text = "复制全部",
                primary = true,
                onClick = {
                    val text = AppLog.snapshot().ifBlank { "暂无日志" }
                    val copied = runCatching {
                        val clipboard = context.getSystemService(ClipboardManager::class.java)
                        clipboard?.setPrimaryClip(ClipData.newPlainText("帧律使用日志", text))
                        clipboard != null
                    }.getOrDefault(false)
                    if (copied) {
                        feedbackIsError = false
                        feedback = "已复制全部日志（${text.length} 字）"
                        haptics.confirm()
                    } else {
                        feedbackIsError = true
                        feedback = "复制失败，请长按日志手动复制"
                        haptics.reject()
                    }
                },
                modifier = Modifier.weight(1f),
            )
        },
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "仅存在手机本地，不会上传；遇到问题时可复制或导出发送。",
                style = typography.caption.copy(
                    fontFamily = DisplayFontFamily,
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight.Normal,
                ),
                color = colors.secondary,
            )
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = feedback.ifEmpty { "共 $eventCount 条记录" },
                    style = typography.caption.copy(
                        fontFamily = DisplayFontFamily,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                        fontWeight = if (feedback.isEmpty()) FontWeight.Normal else FontWeight.SemiBold,
                    ),
                    color = when {
                        feedback.isEmpty() -> colors.secondary
                        feedbackIsError -> colors.danger
                        else -> colors.success
                    },
                    modifier = Modifier.weight(1f),
                )
                HzPill(
                    text = "导出文件",
                    containerColor = colors.cobaltSoft,
                    contentColor = colors.cobalt,
                    onClick = {
                        haptics.tick()
                        runCatching {
                            exportLauncher.launch(
                                "framely-log-${LocalDateTime.now().format(
                                    DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss", Locale.US),
                                )}.json",
                            )
                        }.onFailure {
                            feedbackIsError = true
                            feedback = "无法打开文件保存界面"
                        }
                    },
                )
            }
            Spacer(Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp)
                    .clip(logShape)
                    .background(colors.paper)
                    .border(1.dp, colors.hairline, logShape),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(logScroll)
                        .padding(12.dp),
                ) {
                    SelectionContainer {
                        Text(
                            text = logText.ifBlank { "暂无日志" },
                            style = typography.caption.copy(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                lineHeight = 15.sp,
                                fontWeight = FontWeight.Normal,
                            ),
                            color = colors.ink,
                        )
                    }
                }
            }
        }
    }
}

/** 恢复默认二次确认弹窗（复用 LinenModalDialog，作为兄弟浮层渲染）。 */
@Composable
fun RestoreDefaultDialog(
    visible: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val colors = LocalLinenColors.current
    val typography = LocalLinenTypography.current
    val haptics = LocalLinenHaptics.current
    LinenModalDialog(
        visible = visible,
        onDismissRequest = onDismiss,
        title = "恢复默认设置？",
        dismissButton = {
            HzDialogButton(
                text = "取消",
                primary = false,
                onClick = onDismiss,
                modifier = Modifier.weight(1f),
            )
        },
        confirmButton = {
            HzDialogButton(
                text = "确认恢复",
                primary = true,
                onClick = {
                    haptics.confirm()
                    onConfirm()
                },
                modifier = Modifier.weight(1f),
            )
        },
    ) {
        Text(
            text = "会将全局刷新率恢复为「自动」，不会清除各应用的单独设置和其他偏好。",
            style = typography.rowSub.copy(
                fontFamily = DisplayFontFamily,
                fontSize = 13.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Normal,
            ),
            color = colors.secondary,
        )
    }
}

/** 屏幕刷新率实时自检弹窗：真实循环检测 120/144/60Hz 并展示实时读数。 */
@Composable
fun RefreshSelfTestDialog(
    visible: Boolean,
    onDismiss: () -> Unit,
    onProbeRate: (RateTier) -> Unit,
    onEndProbe: () -> Unit,
    onReadLiveHz: () -> Float,
) {
    val colors = LocalLinenColors.current
    val typography = LocalLinenTypography.current
    val haptics = LocalLinenHaptics.current
    val displayFont = DisplayFontFamily
    var testing by remember { mutableStateOf(false) }
    var readout by remember { mutableStateOf("-- Hz") }
    var resultText by remember { mutableStateOf("") }
    var allPass by remember { mutableStateOf(true) }

    LaunchedEffect(visible) {
        if (!visible) return@LaunchedEffect
        testing = true
        readout = "-- Hz"
        resultText = ""
        allPass = true
        val parts = mutableListOf<String>()
        try {
            for (tier in listOf(RateTier.HZ_120, RateTier.HZ_144, RateTier.HZ_60)) {
                onProbeRate(tier)
                delay(450L)
                val measured = onReadLiveHz().roundToInt()
                readout = "$measured Hz"
                val pass = abs(measured - tier.hz) <= 2
                if (!pass) allPass = false
                parts += "${tier.shortLabel} 实测 $measured"
                delay(140L)
            }
            resultText = if (allPass) {
                "测试通过：${parts.joinToString("、")}"
            } else {
                "部分未达标：${parts.joinToString("、")}"
            }
            if (allPass) haptics.confirm() else haptics.reject()
        } finally {
            withContext(NonCancellable) {
                onEndProbe()
            }
            testing = false
        }
    }

    val shape = ContinuousRoundedCornerShape(16.dp)
    LinenModalDialog(
        visible = visible,
        onDismissRequest = onDismiss,
        title = "刷新率测试",
        confirmButton = {
            HzDialogButton(
                text = if (testing) "取消" else "完成",
                primary = true,
                onClick = onDismiss,
                modifier = Modifier.weight(1f),
            )
        },
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "依次测试 120Hz、144Hz 和 60Hz，确认当前屏幕的实际刷新率：",
                style = typography.rowSub.copy(
                    fontFamily = displayFont,
                    fontSize = 13.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Normal,
                ),
                color = colors.secondary,
            )
            Spacer(Modifier.height(12.dp))
            // 仅在弹窗内容真正挂载且处于检测态时才创建无限动画，避免隐藏时每帧唤醒主线程
            SelfTestRunnerTrack(
                active = testing,
                containerColor = colors.paper,
                borderColor = colors.hairline,
                runnerColor = colors.warning,
                shape = shape,
            )
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "当前实测",
                    style = typography.rowSub.copy(
                        fontFamily = displayFont,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    color = colors.ink,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = readout,
                    style = typography.rowSub.copy(
                        fontFamily = displayFont,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold,
                        fontFeatureSettings = "tnum",
                    ),
                    color = colors.warning,
                )
            }
            if (testing) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "测试中，请稍候…",
                    style = typography.caption.copy(
                        fontFamily = displayFont,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Normal,
                    ),
                    color = colors.tertiary,
                )
            } else if (resultText.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = resultText,
                    style = typography.rowSub.copy(
                        fontFamily = displayFont,
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    color = if (allPass) colors.success else colors.danger,
                    textAlign = TextAlign.Start,
                )
            }
        }
    }
}

@Composable
private fun SelfTestRunnerTrack(
    active: Boolean,
    containerColor: Color,
    borderColor: Color,
    runnerColor: Color,
    shape: Shape,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(68.dp)
            .clip(shape)
            .background(containerColor)
            .border(1.dp, borderColor, shape),
    ) {
        val maxOffsetPx = with(density) {
            (constraints.maxWidth - 32.dp.toPx() - 36.dp.toPx()).coerceAtLeast(0f)
        }
        if (active) {
            AnimatedSelfTestRunner(maxOffsetPx = maxOffsetPx, color = runnerColor)
        } else {
            SelfTestRunnerBlock(offsetX = 0f, color = runnerColor)
        }
    }
}

@Composable
private fun BoxScope.AnimatedSelfTestRunner(maxOffsetPx: Float, color: Color) {
    if (rememberReducedMotion()) {
        SelfTestRunnerBlock(offsetX = 0f, color = color)
        return
    }
    val transition = rememberInfiniteTransition(label = "selfTestRunner")
    val runnerFraction by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 700, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "selfTestRunnerX",
    )
    SelfTestRunnerBlock(offsetX = runnerFraction * maxOffsetPx, color = color)
}

@Composable
private fun BoxScope.SelfTestRunnerBlock(offsetX: Float, color: Color) {
    Box(
        modifier = Modifier
            .align(Alignment.CenterStart)
            .padding(start = 16.dp)
            .graphicsLayer { translationX = offsetX }
            .size(36.dp)
            .clip(ContinuousRoundedCornerShape(12.dp))
            .background(color),
    )
}

@Composable
private fun CardDivider(startIndent: Dp = 16.dp) {
    val colors = LocalLinenColors.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = startIndent, end = 16.dp)
            .height(1.dp)
            .background(colors.hairline),
    )
}
