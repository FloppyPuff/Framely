package com.framely.android.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.framely.android.core.DisplayTelemetry
import com.framely.android.core.HzPrefsStore
import com.framely.android.core.HzUiState
import com.framely.android.core.LockStrategy
import com.framely.android.core.RateTier
import com.framely.android.ui.components.CadenceLineIcons
import com.framely.android.ui.components.CadenceNavIcons
import com.framely.android.ui.components.LinenBottomDockContentSpacer
import com.framely.android.ui.components.LinenFormCaption
import com.framely.android.ui.components.LinenGroupedCard
import com.framely.android.ui.components.LinenSegmentedPillRow
import com.framely.android.ui.components.linenEdgeArrivalHaptics
import com.framely.android.ui.components.linenPressScale
import com.framely.android.ui.haptics.LocalLinenHaptics
import com.framely.android.ui.theme.ContinuousRoundedCornerShape
import com.framely.android.ui.theme.DisplayFontFamily
import com.framely.android.ui.theme.LocalLinenColors
import com.framely.android.ui.theme.LocalLinenTypography
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val SecondaryTiers = listOf(RateTier.AUTO, RateTier.HZ_90, RateTier.HZ_60)
private val SecondaryTierLabels = listOf("自动", "90 Hz", "60 Hz")
private val StrategyLabels = LockStrategy.entries.map { it.title }

private fun strategyDescription(strategy: LockStrategy): String = when (strategy) {
    LockStrategy.FRIENDLY_70 -> "仅修改系统偏好，功耗与兼容性最佳"
    LockStrategy.STRONG_140 -> "常规锁帧策略，平衡高刷流畅与续航"
    LockStrategy.ULTRA_150 -> "持续覆写系统限制，防止应用强制降帧"
}

private enum class HeroBadgeStyle { STABLE, DROP, PAUSED }

@Composable
fun DashboardTopBar(serviceReady: Boolean, pulseActive: Boolean = true) {
    HzPageHeader(title = "帧律") {
        HzPill(
            text = if (serviceReady) "Find X10 · 已连接" else "Find X10 · 未连接",
            containerColor = if (serviceReady) {
                LocalLinenColors.current.successSoft
            } else {
                LocalLinenColors.current.well
            },
            contentColor = if (serviceReady) {
                LocalLinenColors.current.success
            } else {
                LocalLinenColors.current.secondary
            },
            pulseDot = true,
            pulseActive = pulseActive,
        )
    }
}

@Composable
fun DashboardScreen(
    uiState: HzUiState,
    telemetry: DisplayTelemetry,
    hzHistory: List<Float>,
    serviceReady: Boolean,
    a11yRunning: Boolean,
    pendingRecommendedCount: Int,
    onSelectRate: (RateTier) -> Unit,
    onSelectStrategy: (LockStrategy) -> Unit,
    onOpenApps: () -> Unit,
    onShowToast: (String, Boolean) -> Unit,
    scrollState: ScrollState,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLinenColors.current
    val typography = LocalLinenTypography.current
    val haptics = LocalLinenHaptics.current
    val displayFont = DisplayFontFamily
    val topContentPadding = rememberHzTopContentPadding()

    val activeRate = uiState.effectiveTargetRate
    val paused = uiState.pausedByPowerSave
    val isAuto = activeRate == RateTier.AUTO
    val isDrop = !paused && !isAuto && telemetry.physicalHz > 0f &&
        telemetry.physicalHz < activeRate.hz - 8f

    val strategyText = if (isAuto) {
        "智能自动模式"
    } else {
        "目标锁定 ${activeRate.shortLabel} · ${uiState.strategy.title}"
    }
    val badgeText = when {
        paused -> "省电已暂停"
        isDrop -> "系统降频 · 覆写中"
        isAuto -> "自适应运行"
        else -> "稳帧运行"
    }
    val badgeStyle = when {
        paused -> HeroBadgeStyle.PAUSED
        isDrop -> HeroBadgeStyle.DROP
        else -> HeroBadgeStyle.STABLE
    }
    val accent = when {
        paused -> colors.ink
        isDrop || activeRate == RateTier.HZ_144 -> colors.warning
        else -> colors.cobalt
    }
    val strategyDotColor = when {
        paused -> colors.tertiary
        isDrop || activeRate == RateTier.HZ_144 -> colors.warning
        else -> colors.cobalt
    }

    val stabilityText = when {
        paused -> "省电模式"
        isAuto -> "自动调节"
        else -> {
            val samples = hzHistory.filter { it > 0f }
            if (samples.isEmpty()) {
                "帧稳 100%"
            } else {
                val tolerance = maxOf(2f, activeRate.hz * 0.05f)
                val ratio = samples.count { abs(it - activeRate.hz) <= tolerance }.toFloat() / samples.size
                "帧稳 ${String.format(Locale.US, "%.1f", ratio * 100f)}%"
            }
        }
    }

    val targetHz = if (isAuto) 120 else activeRate.hz
    val sparkValues = remember(hzHistory, targetHz) {
        val fallback = targetHz.toFloat()
        val base = if (hzHistory.isEmpty()) {
            List(28) { fallback }
        } else {
            hzHistory.map { if (it > 0f) it else fallback }
        }
        if (base.size >= 28) base.takeLast(28) else List(28 - base.size) { base.first() } + base
    }

    val selectRateWithToast: (RateTier) -> Unit = { tier ->
        onSelectRate(tier)
        val latest = HzPrefsStore.state.value
        if (latest.lastActionOk && latest.globalRate == tier) {
            onShowToast(
                if (tier == RateTier.AUTO) "已切换为智能自动刷新率" else "全局刷新率已设为 ${tier.hz}Hz",
                false,
            )
        } else {
            haptics.reject()
        }
    }
    val applyPrimaryRate: (RateTier) -> Unit = { tier ->
        haptics.click()
        selectRateWithToast(tier)
        val latest = HzPrefsStore.state.value
        if (latest.lastActionOk && latest.globalRate == tier) {
            haptics.confirm()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .linenEdgeArrivalHaptics(scrollState)
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp),
    ) {
        Spacer(Modifier.height(topContentPadding))

        // 模块 A：Hero 帧率遥测仪表盘卡
        LinenGroupedCard {
            Column(
                modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .background(strategyDotColor, CircleShape),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = strategyText,
                        style = typography.rowSub.copy(
                            fontFamily = displayFont,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFeatureSettings = "tnum",
                        ),
                        color = colors.secondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    HeroStatusBadge(text = badgeText, style = badgeStyle)
                }

                Spacer(Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            text = if (telemetry.physicalHz > 0f) {
                                telemetry.physicalHz.roundToInt().toString()
                            } else {
                                "--"
                            },
                            style = typography.heroFigure.copy(
                                fontFamily = displayFont,
                                fontSize = 52.sp,
                                lineHeight = 52.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = (-0.04).em,
                                fontFeatureSettings = "tnum",
                            ),
                            color = accent,
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "Hz",
                            style = typography.rowSub.copy(
                                fontFamily = displayFont,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                            ),
                            color = colors.secondary,
                            modifier = Modifier.padding(bottom = 4.dp),
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    Column(
                        horizontalAlignment = Alignment.End,
                        modifier = Modifier.padding(bottom = 2.dp),
                    ) {
                        Text(
                            text = if (telemetry.renderFps > 0) {
                                "实时画面 ${telemetry.renderFps} FPS"
                            } else {
                                "实时画面 -- FPS"
                            },
                            style = typography.rowSub.copy(
                                fontFamily = displayFont,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                fontFeatureSettings = "tnum",
                            ),
                            color = colors.ink,
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = "${telemetry.width}×${telemetry.height} · $stabilityText",
                            style = typography.chartLabel.copy(
                                fontFamily = displayFont,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                fontFeatureSettings = "tnum",
                            ),
                            color = colors.tertiary,
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))
                HzSparkline(
                    values = sparkValues,
                    accent = accent,
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        // 模块 B：统一刷新率档位 Bento 托盘
        LinenGroupedCard {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "刷新率档位",
                        style = typography.rowSub.copy(
                            fontFamily = displayFont,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = colors.secondary,
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = "全局生效",
                        style = typography.caption.copy(fontWeight = FontWeight.Medium),
                        color = colors.tertiary,
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    PrimaryRateCard(
                        tier = RateTier.HZ_120,
                        tag = "日常",
                        selected = uiState.globalRate == RateTier.HZ_120,
                        accentColor = colors.cobalt,
                        accentSoft = colors.cobaltSoft,
                        accentBorder = colors.cobaltRest,
                        onClick = { applyPrimaryRate(RateTier.HZ_120) },
                        modifier = Modifier.weight(1f),
                    )
                    PrimaryRateCard(
                        tier = RateTier.HZ_144,
                        tag = "极速",
                        selected = uiState.globalRate == RateTier.HZ_144,
                        accentColor = colors.warning,
                        accentSoft = colors.warningSoft,
                        accentBorder = colors.warning.copy(alpha = 0.42f),
                        onClick = { applyPrimaryRate(RateTier.HZ_144) },
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(10.dp))
                LinenSegmentedPillRow(
                    options = SecondaryTierLabels,
                    selectedIndex = SecondaryTiers.indexOf(uiState.globalRate),
                    onSelect = { index -> selectRateWithToast(SecondaryTiers[index]) },
                    unselectedFontWeight = FontWeight.Normal,
                    height = 40.dp,
                    cornerRadius = 14.dp,
                )
            }
        }

        Spacer(Modifier.height(16.dp))

        // 模块 C：锁定策略三列 Bento 微卡
        Text(
            text = "锁定方式",
            style = typography.rowSub.copy(
                fontFamily = displayFont,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
            ),
            color = colors.secondary,
            modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            LockStrategy.entries.forEach { strategy ->
                StrategyCard(
                    strategy = strategy,
                    selected = uiState.strategy == strategy,
                    onClick = {
                        haptics.click()
                        onSelectStrategy(strategy)
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = strategyDescription(uiState.strategy),
            style = typography.rowSub.copy(
                fontFamily = displayFont,
                fontSize = 11.5.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.Normal,
            ),
            color = colors.tertiary,
            modifier = Modifier.padding(horizontal = 4.dp),
        )

        Spacer(Modifier.height(16.dp))

        // 模块 D：跨页联动「应用独立规则」摘要卡
        val customCount = uiState.perAppRules.size
        val summarySub = when {
            !a11yRunning && pendingRecommendedCount > 0 ->
                "无障碍未开启 · $pendingRecommendedCount 项推荐待应用"
            !a11yRunning -> "无障碍未开启 · 已配置 $customCount 个应用"
            customCount > 0 -> "运行中 · 已自定义 $customCount 个应用"
            else -> "运行中 · 全部应用跟随首页"
        }
        val summaryInteraction = remember { MutableInteractionSource() }
        LinenGroupedCard(
            modifier = Modifier
                .linenPressScale(summaryInteraction)
                .clickable(
                    interactionSource = summaryInteraction,
                    indication = null,
                ) {
                    haptics.tick()
                    onOpenApps()
                },
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(ContinuousRoundedCornerShape(12.dp))
                        .background(colors.cobaltSoft),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = CadenceNavIcons.ScheduleOutline,
                        contentDescription = null,
                        tint = colors.cobalt,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "应用独立规则",
                        style = typography.rowSub.copy(
                            fontFamily = displayFont,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        color = colors.ink,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = summarySub,
                        style = typography.rowSub.copy(
                            fontFamily = displayFont,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Normal,
                        ),
                        color = colors.secondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(12.dp))
                HzPill(
                    text = "管理 →",
                    containerColor = colors.cobaltSoft,
                    contentColor = colors.cobalt,
                    fontSize = 12.5f,
                )
            }
        }

        Spacer(Modifier.height(16.dp))
        LinenBottomDockContentSpacer()
    }
}

@Composable
private fun HeroStatusBadge(
    text: String,
    style: HeroBadgeStyle,
) {
    val colors = LocalLinenColors.current
    val typography = LocalLinenTypography.current
    val (bg, fg) = when (style) {
        HeroBadgeStyle.STABLE -> colors.successSoft to colors.success
        HeroBadgeStyle.DROP -> colors.warning.copy(alpha = 0.13f) to colors.warning
        HeroBadgeStyle.PAUSED -> colors.well to colors.secondary
    }
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(bg)
            .padding(horizontal = 9.dp, vertical = 3.5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = typography.caption.copy(
                fontFamily = DisplayFontFamily,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = "tnum",
            ),
            color = fg,
            maxLines = 1,
        )
    }
}

@Composable
private fun HzSparkline(
    values: List<Float>,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLinenColors.current
    val typography = LocalLinenTypography.current
    val shape = ContinuousRoundedCornerShape(14.dp)
    val dashed = remember { PathEffect.dashPathEffect(floatArrayOf(7f, 7f), 0f) }
    val labelStyle = remember(typography) {
        typography.chartLabel.copy(
            fontSize = 9.sp,
            fontWeight = FontWeight.SemiBold,
            fontFeatureSettings = "tnum",
        )
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(shape)
            .background(colors.well),
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 2.dp),
        ) {
            val chartRight = (size.width - 26.dp.toPx()).coerceAtLeast(1f)
            val bottomPad = 6.dp.toPx()
            val topPad = 6.dp.toPx()
            fun yOf(v: Float): Float {
                val clamped = v.coerceIn(50f, 152f)
                return size.height - ((clamped - 50f) / (152f - 50f)) * (size.height - topPad - bottomPad) - bottomPad
            }
            val refs = listOf(144f, 120f, 60f)
            refs.forEachIndexed { index, ref ->
                val y = yOf(ref)
                drawLine(
                    color = colors.ink.copy(alpha = if (index == 0) 0.10f else 0.08f),
                    start = Offset(0f, y),
                    end = Offset(chartRight, y),
                    strokeWidth = 1.dp.toPx(),
                    pathEffect = dashed,
                )
            }
            val count = values.size.coerceAtLeast(2)
            val linePath = Path()
            var prevX = 0f
            var prevY = yOf(values.first())
            linePath.moveTo(prevX, prevY)
            for (index in 1 until values.size) {
                val x = index.toFloat() / (count - 1) * chartRight
                val y = yOf(values[index])
                // 水平切线三次贝塞尔平滑：消除折线尖角，同时保持相邻采样点之间的单调过渡
                val ctrlX = (prevX + x) * 0.5f
                linePath.cubicTo(ctrlX, prevY, ctrlX, y, x, y)
                prevX = x
                prevY = y
            }
            val areaPath = Path().apply {
                addPath(linePath)
                lineTo(chartRight, size.height)
                lineTo(0f, size.height)
                close()
            }
            drawPath(
                path = areaPath,
                brush = Brush.verticalGradient(
                    colors = listOf(accent.copy(alpha = 0.28f), accent.copy(alpha = 0f)),
                    startY = 0f,
                    endY = size.height,
                ),
            )
            drawPath(
                path = linePath,
                color = accent,
                style = Stroke(
                    width = 2.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
            )
        }
        Column(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .fillMaxHeight()
                .padding(top = 4.dp, end = 8.dp, bottom = 4.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.End,
        ) {
            Text("144", style = labelStyle, color = colors.tertiary)
            Text("120", style = labelStyle, color = colors.tertiary)
            Text("60", style = labelStyle, color = colors.tertiary)
        }
    }
}

@Composable
private fun PrimaryRateCard(
    tier: RateTier,
    tag: String,
    selected: Boolean,
    accentColor: Color,
    accentSoft: Color,
    accentBorder: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLinenColors.current
    val typography = LocalLinenTypography.current
    val displayFont = DisplayFontFamily
    val interactionSource = remember { MutableInteractionSource() }
    val shape = ContinuousRoundedCornerShape(18.dp)
    val tagBg = if (selected) {
        accentColor.copy(alpha = if (colors.isDark) 0.18f else 0.12f)
    } else {
        colors.well
    }
    val tagFg = if (selected) accentColor else colors.secondary

    Column(
        modifier = modifier
            .linenPressScale(interactionSource, pressedScale = 0.97f)
            .clip(shape)
            .background(if (selected) accentSoft else colors.paper)
            .border(
                width = 1.5.dp,
                color = if (selected) accentBorder else colors.hairline,
                shape = shape,
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 15.dp),
    ) {
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(tagBg)
                .padding(horizontal = 9.dp, vertical = 3.dp),
        ) {
            Text(
                text = tag,
                style = typography.caption.copy(
                    fontFamily = displayFont,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                color = tagFg,
                maxLines = 1,
            )
        }
        Spacer(Modifier.height(12.dp))
        Text(
            text = tier.label,
            style = typography.statFigure.copy(
                fontFamily = displayFont,
                fontSize = 24.sp,
                lineHeight = 26.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.02).em,
                fontFeatureSettings = "tnum",
            ),
            color = if (selected) accentColor else colors.ink,
            maxLines = 1,
        )
    }
}

@Composable
private fun StrategyCard(
    strategy: LockStrategy,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLinenColors.current
    val typography = LocalLinenTypography.current
    val displayFont = DisplayFontFamily
    val interactionSource = remember { MutableInteractionSource() }
    val shape = ContinuousRoundedCornerShape(18.dp)
    Column(
        modifier = modifier
            .linenPressScale(interactionSource, pressedScale = 0.96f)
            .clip(shape)
            .background(if (selected) colors.cobaltSoft else colors.card)
            .border(
                width = 1.5.dp,
                color = if (selected) colors.cobaltRest else colors.hairline,
                shape = shape,
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 10.dp, vertical = 12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = strategy.title,
                style = typography.optionTitle.copy(
                    fontFamily = displayFont,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                ),
                color = if (selected) colors.cobalt else colors.ink,
                maxLines = 1,
            )
            Spacer(Modifier.weight(1f))
            if (selected) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .background(colors.cobalt, CircleShape),
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = strategy.shortTag,
            style = typography.caption.copy(
                fontFamily = displayFont,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
            ),
            color = colors.secondary,
            maxLines = 1,
        )
    }
}
