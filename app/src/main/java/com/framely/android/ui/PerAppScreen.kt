package com.framely.android.ui

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import com.framely.android.core.FindX10Profile
import com.framely.android.core.HzUiState
import com.framely.android.core.RateTier
import com.framely.android.ui.components.CadenceLineIcons
import com.framely.android.ui.components.CadencePressScaleIndication
import com.framely.android.ui.components.LinenBottomDockContentSpacer
import com.framely.android.ui.components.LinenGroupedCard
import com.framely.android.ui.components.LinenModalDialog
import com.framely.android.ui.components.LinenSegmentedPillRow
import com.framely.android.ui.haptics.LocalLinenHaptics
import com.framely.android.ui.motion.rememberEffectiveMotionSpeed
import com.framely.android.ui.theme.CadenceMotion
import com.framely.android.ui.theme.ContinuousRoundedCornerShape
import com.framely.android.ui.theme.DisplayFontFamily
import com.framely.android.ui.theme.LocalLinenColors
import com.framely.android.ui.theme.LocalLinenTypography
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class InstalledAppItem(
    val packageName: String,
    val label: String,
    val icon: ImageBitmap?,
    val oemNote: String?,
    val recommendedTier: RateTier? = null,
)

private enum class AppFilter(val label: String) {
    RECOMMENDED("推荐"),
    CONFIGURED("已设置"),
    ALL("全部"),
}

private val PerAppTierOptions: List<Pair<String, RateTier?>> = listOf(
    "同首页" to null,
    "自动" to RateTier.AUTO,
    "60" to RateTier.HZ_60,
    "90" to RateTier.HZ_90,
    "120" to RateTier.HZ_120,
    "144" to RateTier.HZ_144,
)
private val TierOptionShape = ContinuousRoundedCornerShape(10.dp)

internal fun formatModeLabel(tier: RateTier?): String = when (tier) {
    null -> "同首页"
    RateTier.AUTO -> "自动"
    else -> tier.shortLabel
}

/** 展开抽屉底部推荐条的行动提示（不再重复行副标题里的掉帧原因）。 */
private fun recommendationActionHint(tier: RateTier?): String = when (tier) {
    null -> "建议：同首页（跟随全局）"
    RateTier.AUTO -> "建议：自动（避免相机异常）"
    RateTier.HZ_144 -> "建议：144Hz（更顺滑）"
    RateTier.HZ_120 -> "建议：120Hz（防掉帧）"
    RateTier.HZ_90 -> "建议：90Hz（流畅兼顾省电）"
    RateTier.HZ_60 -> "建议：60Hz（更省电）"
}

@Composable
fun PerAppTopBar(
    a11yRunning: Boolean,
    onOpenAccessibility: () -> Unit,
    onShowHelp: () -> Unit,
    pulseActive: Boolean = true,
) {
    val colors = LocalLinenColors.current
    val typography = LocalLinenTypography.current
    val haptics = LocalLinenHaptics.current
    val helpShape = ContinuousRoundedCornerShape(12.dp)
    val helpInteraction = remember { MutableInteractionSource() }
    HzPageHeader(title = "应用刷新率") {
        if (a11yRunning) {
            HzPill(
                text = "自动切换中",
                containerColor = colors.successSoft,
                contentColor = colors.success,
                pulseDot = true,
                pulseActive = pulseActive,
                onClick = {
                    haptics.click()
                    onOpenAccessibility()
                },
            )
            Spacer(Modifier.width(8.dp))
        }
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(helpShape)
                .background(colors.card)
                .border(1.dp, colors.hairline, helpShape)
                .clickable(
                    interactionSource = helpInteraction,
                    indication = null,
                ) {
                    haptics.click()
                    onShowHelp()
                },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "?",
                style = typography.optionTitle.copy(
                    fontFamily = DisplayFontFamily,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                ),
                color = colors.secondary,
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PerAppScreen(
    uiState: HzUiState,
    apps: List<InstalledAppItem>?,
    a11yRunning: Boolean,
    onSetPerAppRule: (String, RateTier?) -> Unit,
    onClearAll: () -> Unit,
    onOpenAccessibility: () -> Unit,
    onShowToast: (String, Boolean) -> Unit,
    onShowActionToast: (String, String, () -> Unit) -> Unit,
    listState: LazyListState,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLinenColors.current
    val typography = LocalLinenTypography.current
    val haptics = LocalLinenHaptics.current
    val topContentPadding = rememberHzTopContentPadding()
    val pressIndication = remember { CadencePressScaleIndication() }

    var query by rememberSaveable { mutableStateOf("") }
    var filterOrdinal by rememberSaveable { mutableIntStateOf(AppFilter.RECOMMENDED.ordinal) }
    var expandedAppId by rememberSaveable { mutableStateOf<String?>(null) }
    val filter = AppFilter.entries[filterOrdinal.coerceIn(AppFilter.entries.indices)]

    val pendingRecommended = remember(apps, uiState.perAppRules) {
        apps.orEmpty().filter { item ->
            val rec = item.recommendedTier
            rec != null && uiState.perAppRules[item.packageName] != rec
        }
    }

    val filtered = remember(apps, query, filter, uiState.perAppRules) {
        val source = apps.orEmpty()
        val byFilter = when (filter) {
            AppFilter.RECOMMENDED -> source.filter { it.recommendedTier != null || it.packageName in uiState.perAppRules }
            AppFilter.CONFIGURED -> source.filter { it.packageName in uiState.perAppRules }
            AppFilter.ALL -> source
        }
        val q = query.trim().lowercase()
        val matched = if (q.isEmpty()) {
            byFilter
        } else {
            byFilter.filter { it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q) }
        }
        matched.sortedWith(
            compareByDescending<InstalledAppItem> { it.packageName in uiState.perAppRules }
                .thenByDescending { it.recommendedTier != null }
                .thenBy { it.label.lowercase() },
        )
    }

    val filterLabels = remember(uiState.perAppRules.size) {
        listOf(
            AppFilter.RECOMMENDED.label,
            "${AppFilter.CONFIGURED.label} (${uiState.perAppRules.size})",
            AppFilter.ALL.label,
        )
    }

    val applyBatchRecommend = {
        val backup = pendingRecommended.associate { it.packageName to uiState.perAppRules[it.packageName] }
        val changed = pendingRecommended.mapNotNull { item ->
            item.recommendedTier?.let { tier -> item.packageName to tier }
        }
        changed.forEach { (pkg, tier) -> onSetPerAppRule(pkg, tier) }
        onShowActionToast(
            "已为 ${changed.size} 个应用套用推荐",
            "撤销",
        ) {
            changed.forEach { (pkg, _) ->
                onSetPerAppRule(pkg, backup[pkg])
            }
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        state = listState,
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = topContentPadding,
            bottom = 0.dp,
        ),
    ) {
        // 无障碍引导条（仅未开启时显示）
        if (!a11yRunning) {
            item(key = "a11y_banner") {
                Box(modifier = Modifier.padding(bottom = 10.dp)) {
                    LinenGroupedCard {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 14.dp, end = 12.dp, top = 11.dp, bottom = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "开启自动切换，打开应用自动生效",
                                    style = typography.rowSub.copy(
                                        fontFamily = DisplayFontFamily,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        lineHeight = 17.sp,
                                    ),
                                    color = colors.ink,
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = "开启后建议在多任务中锁定帧律，避免划掉失效",
                                    style = typography.caption.copy(
                                        fontFamily = DisplayFontFamily,
                                        fontSize = 11.sp,
                                        lineHeight = 15.sp,
                                        fontWeight = FontWeight.Normal,
                                    ),
                                    color = colors.secondary,
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            HzPill(
                                text = "去开启 →",
                                containerColor = colors.cobaltSoft,
                                contentColor = colors.cobalt,
                                onClick = {
                                    haptics.click()
                                    onOpenAccessibility()
                                },
                            )
                        }
                    }
                }
            }
        }

        // 吸顶搜索与筛选区
        stickyHeader(key = "sticky_controls") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.paper)
                    .padding(bottom = 10.dp),
            ) {
                LinenSearchField(
                    value = query,
                    onValueChange = { query = it },
                )
                Spacer(Modifier.height(9.dp))
                LinenSegmentedPillRow(
                    options = filterLabels,
                    selectedIndex = filter.ordinal,
                    onSelect = { index -> filterOrdinal = index },
                    unselectedFontWeight = FontWeight.Normal,
                    height = 40.dp,
                    cornerRadius = 14.dp,
                )
            }
        }

        // 推荐批处理条 / 已设置清空条
        if (query.isBlank() && filter == AppFilter.RECOMMENDED && pendingRecommended.isNotEmpty()) {
            item(key = "batch_rec") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp)
                        .clip(ContinuousRoundedCornerShape(16.dp))
                        .background(colors.cobaltSoft)
                        .padding(start = 14.dp, end = 12.dp, top = 9.dp, bottom = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "发现 ${pendingRecommended.size} 个常见掉帧应用",
                        style = typography.rowSub.copy(
                            fontFamily = DisplayFontFamily,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = colors.cobalt,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    HzPill(
                        text = "一键应用推荐",
                        containerColor = colors.cobaltFill,
                        contentColor = colors.onCobalt,
                        fontSize = 11.5f,
                        onClick = {
                            haptics.click()
                            applyBatchRecommend()
                        },
                    )
                }
            }
        } else if (query.isBlank() && filter == AppFilter.CONFIGURED && uiState.perAppRules.isNotEmpty()) {
            item(key = "batch_clear") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp)
                        .clip(ContinuousRoundedCornerShape(16.dp))
                        .background(colors.well)
                        .padding(start = 14.dp, end = 12.dp, top = 9.dp, bottom = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "已单独设置 ${uiState.perAppRules.size} 个应用",
                        style = typography.rowSub.copy(
                            fontFamily = DisplayFontFamily,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = colors.secondary,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    HzPill(
                        text = "清空",
                        containerColor = colors.dangerSoft,
                        contentColor = colors.danger,
                        fontSize = 11.5f,
                        onClick = {
                            haptics.click()
                            onClearAll()
                            onShowToast("已清除所有应用的单独设置", false)
                        },
                    )
                }
            }
        }

        if (apps == null) {
            item(key = "loading") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 42.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(26.dp),
                        color = colors.cobalt,
                        strokeWidth = 2.5.dp,
                    )
                }
            }
        } else if (filtered.isEmpty()) {
            item(key = "empty") {
                val configuredEmpty = filter == AppFilter.CONFIGURED && query.isBlank()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 42.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = if (configuredEmpty) {
                            "还没有单独设置的应用\n点任意应用即可为它选档位"
                        } else {
                            "没有找到匹配的应用"
                        },
                        style = typography.rowSub.copy(
                            fontFamily = DisplayFontFamily,
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            fontWeight = FontWeight.Normal,
                        ),
                        color = colors.tertiary,
                        textAlign = TextAlign.Center,
                    )
                    if (configuredEmpty) {
                        Spacer(Modifier.height(12.dp))
                        HzPill(
                            text = "去查看推荐 →",
                            containerColor = colors.cobaltSoft,
                            contentColor = colors.cobalt,
                            fontSize = 12f,
                            onClick = {
                                haptics.click()
                                filterOrdinal = AppFilter.RECOMMENDED.ordinal
                            },
                        )
                    }
                }
            }
        } else {
            items(filtered, key = { it.packageName }) { item ->
                Box(modifier = Modifier.padding(bottom = 8.dp)) {
                    PerAppAccordionCard(
                        item = item,
                        currentRule = uiState.perAppRules[item.packageName],
                        expanded = expandedAppId == item.packageName,
                        pressIndication = pressIndication,
                        onToggle = {
                            haptics.tick()
                            expandedAppId = if (expandedAppId == item.packageName) null else item.packageName
                        },
                        onSelect = { tier ->
                            onSetPerAppRule(item.packageName, tier)
                            onShowToast("${item.label}：已设为 ${formatModeLabel(tier)}", false)
                        },
                        onAdopt = { tier ->
                            onSetPerAppRule(item.packageName, tier)
                            onShowToast("${item.label}：已套用推荐 ${formatModeLabel(tier)}", false)
                        },
                    )
                }
            }
        }

        item(key = "dock_spacer") {
            LinenBottomDockContentSpacer()
        }
    }
}

@Composable
private fun TierLegendRow(
    label: String,
    description: String,
) {
    val colors = LocalLinenColors.current
    val typography = LocalLinenTypography.current
    val displayFont = DisplayFontFamily
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = label,
            style = typography.caption.copy(
                fontFamily = displayFont,
                fontWeight = FontWeight.SemiBold,
            ),
            color = colors.ink,
            maxLines = 1,
            modifier = Modifier.width(64.dp),
        )
        Text(
            text = description,
            style = typography.caption.copy(fontWeight = FontWeight.Normal),
            color = colors.secondary,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun LinenSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLinenColors.current
    val typography = LocalLinenTypography.current
    val haptics = LocalLinenHaptics.current
    val displayFont = DisplayFontFamily
    val clearInteraction = remember { MutableInteractionSource() }
    val shape = ContinuousRoundedCornerShape(15.dp)
    var focused by remember { mutableStateOf(false) }

    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        textStyle = typography.field.copy(
            color = colors.ink,
            fontFamily = displayFont,
            fontSize = 13.5.sp,
        ),
        cursorBrush = SolidColor(colors.cobalt),
        modifier = modifier
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused },
        decorationBox = { innerTextField ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp)
                    .background(colors.card, shape)
                    .border(
                        width = 1.dp,
                        color = if (focused) colors.cobaltRest else colors.hairline,
                        shape = shape,
                    )
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SearchGlyph(color = colors.tertiary)
                Spacer(Modifier.width(8.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (value.isEmpty()) {
                        Text(
                            text = "搜索应用",
                            style = typography.rowSub.copy(
                                fontFamily = displayFont,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Normal,
                            ),
                            color = colors.tertiary,
                        )
                    }
                    innerTextField()
                }
                if (value.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(colors.well)
                            .clickable(
                                interactionSource = clearInteraction,
                                indication = null,
                            ) {
                                haptics.tick()
                                onValueChange("")
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = CadenceLineIcons.Close,
                            contentDescription = "清除搜索内容",
                            tint = colors.secondary,
                            modifier = Modifier.size(10.dp),
                        )
                    }
                }
            }
        },
    )
}

@Composable
private fun SearchGlyph(
    color: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.size(16.dp)) {
        val strokeWidth = 2.dp.toPx()
        val radius = size.minDimension * 0.33f
        val center = Offset(size.width * 0.42f, size.height * 0.42f)
        drawCircle(
            color = color,
            radius = radius,
            center = center,
            style = Stroke(width = strokeWidth),
        )
        drawLine(
            color = color,
            start = Offset(center.x + radius * 0.72f, center.y + radius * 0.72f),
            end = Offset(size.width * 0.92f, size.height * 0.92f),
            strokeWidth = strokeWidth,
            cap = StrokeCap.Round,
        )
    }
}

@Composable
private fun PerAppAccordionCard(
    item: InstalledAppItem,
    currentRule: RateTier?,
    expanded: Boolean,
    pressIndication: CadencePressScaleIndication,
    onToggle: () -> Unit,
    onSelect: (RateTier?) -> Unit,
    onAdopt: (RateTier) -> Unit,
) {
    val colors = LocalLinenColors.current
    val typography = LocalLinenTypography.current
    val haptics = LocalLinenHaptics.current
    val displayFont = DisplayFontFamily
    val effectiveSpeed = rememberEffectiveMotionSpeed()
    val shape = ContinuousRoundedCornerShape(20.dp)
    val headInteraction = remember { MutableInteractionSource() }
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = CadenceMotion.spatialSpec(CadenceMotion.Spatial.Micro, effectiveSpeed),
        label = "appChevronRotation",
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.card)
            .border(
                width = 1.dp,
                color = if (expanded) colors.cobaltRest else colors.hairline,
                shape = shape,
            ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    interactionSource = headInteraction,
                    indication = null,
                    role = Role.Button,
                    onClick = onToggle,
                )
                .padding(horizontal = 13.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val iconShape = ContinuousRoundedCornerShape(11.dp)
            if (item.icon != null) {
                Image(
                    bitmap = item.icon,
                    contentDescription = item.label,
                    modifier = Modifier
                        .size(38.dp)
                        .clip(iconShape),
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(iconShape)
                        .background(colors.cobaltSoft),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = item.label.take(1),
                        style = typography.optionTitle.copy(
                            fontFamily = displayFont,
                            fontWeight = FontWeight.Bold,
                        ),
                        color = colors.cobalt,
                    )
                }
            }
            Spacer(Modifier.width(11.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.label,
                    style = typography.optionTitle.copy(
                        fontFamily = displayFont,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = item.oemNote ?: "默认跟随首页设置",
                    style = typography.rowSub.copy(
                        fontFamily = displayFont,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Normal,
                    ),
                    color = colors.tertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            val badgeBg: Color
            val badgeFg: Color
            when {
                currentRule == null -> {
                    badgeBg = colors.well
                    badgeFg = colors.secondary
                }
                currentRule == RateTier.HZ_144 -> {
                    badgeBg = colors.warning.copy(alpha = 0.13f)
                    badgeFg = colors.warning
                }
                else -> {
                    badgeBg = colors.cobaltSoft
                    badgeFg = colors.cobalt
                }
            }
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(badgeBg)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = formatModeLabel(currentRule),
                    style = typography.caption.copy(
                        fontFamily = displayFont,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFeatureSettings = "tnum",
                    ),
                    color = badgeFg,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.width(6.dp))
            Icon(
                imageVector = CadenceLineIcons.ChevronDown,
                contentDescription = if (expanded) "收起" else "展开",
                tint = if (expanded) colors.cobalt else colors.tertiary,
                modifier = Modifier
                    .size(15.dp)
                    .graphicsLayer { rotationZ = chevronRotation },
            )
        }

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(
                animationSpec = CadenceMotion.spatialSpecIntSize(CadenceMotion.Spatial.Compact, effectiveSpeed),
            ) + fadeIn(
                animationSpec = CadenceMotion.Effects.enterSpec(
                    preset = effectiveSpeed,
                    spatial = CadenceMotion.Spatial.Compact,
                    ratio = 0.45f,
                ),
            ),
            exit = shrinkVertically(
                animationSpec = CadenceMotion.spatialSpecIntSize(CadenceMotion.Spatial.Compact, effectiveSpeed),
            ) + fadeOut(
                animationSpec = CadenceMotion.Effects.exitSpec(
                    preset = effectiveSpeed,
                    spatial = CadenceMotion.Spatial.Compact,
                    ratio = 0.4f,
                ),
            ),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 13.dp, end = 13.dp, bottom = 13.dp),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(colors.hairline),
                )
                Spacer(Modifier.height(11.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .selectableGroup(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    PerAppTierOptions.forEach { (label, tier) ->
                        val selected = currentRule == tier
                        val isFollow = tier == null
                        val bg: Color
                        val fg: Color
                        val borderModifier: Modifier
                        when {
                            selected && isFollow -> {
                                bg = colors.bgPressed
                                fg = colors.ink
                                borderModifier = Modifier.border(1.dp, colors.borderControl, TierOptionShape)
                            }
                            selected && tier == RateTier.HZ_144 -> {
                                bg = colors.warning
                                fg = colors.onWarning
                                borderModifier = Modifier
                            }
                            selected -> {
                                bg = colors.cobaltFill
                                fg = colors.onCobalt
                                borderModifier = Modifier
                            }
                            else -> {
                                bg = colors.well
                                fg = colors.secondary
                                borderModifier = Modifier
                            }
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(34.dp)
                                .clip(TierOptionShape)
                                .background(bg)
                                .then(borderModifier)
                                .selectable(
                                    selected = selected,
                                    interactionSource = null,
                                    indication = pressIndication,
                                    role = Role.RadioButton,
                                    onClick = {
                                        haptics.segmentTick()
                                        onSelect(tier)
                                    },
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = label,
                                style = typography.monoSmall.copy(
                                    fontFamily = displayFont,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                                color = fg,
                                maxLines = 1,
                            )
                            val rec = item.recommendedTier
                            if (tier != null && tier == rec && !selected) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(top = 4.dp, end = 4.dp)
                                        .size(4.5.dp)
                                        .background(colors.cobalt, CircleShape),
                                )
                            }
                        }
                    }
                }
                val recommended = item.recommendedTier
                if (recommended != null && currentRule != recommended) {
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(ContinuousRoundedCornerShape(11.dp))
                            .background(colors.paper)
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = recommendationActionHint(recommended),
                            style = typography.rowSub.copy(
                                fontFamily = displayFont,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Normal,
                            ),
                            color = colors.secondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        HzPill(
                            text = "一键采用",
                            containerColor = colors.cobaltSoft,
                            contentColor = colors.cobalt,
                            fontSize = 11f,
                            onClick = {
                                haptics.click()
                                onAdopt(recommended)
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun PerAppHelpDialog(
    visible: Boolean,
    currentGlobalLabel: String,
    onDismiss: () -> Unit,
) {
    val colors = LocalLinenColors.current
    val typography = LocalLinenTypography.current
    val displayFont = DisplayFontFamily
    LinenModalDialog(
        visible = visible,
        onDismissRequest = onDismiss,
        title = "选项说明",
        confirmButton = {
            HzDialogButton(
                text = "我知道了",
                primary = true,
                onClick = onDismiss,
                modifier = Modifier.weight(1f),
            )
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf(
                "同首页" to "跟随首页的刷新率设置（当前 $currentGlobalLabel）",
                "自动" to "打开该应用时恢复系统自动调节",
                "固定档位（60–144Hz）" to "打开该应用时自动切到指定刷新率",
                "自动切换防失效" to "按应用自动切换需开启系统辅助开关；建议在多任务中锁定帧律卡片（或在设置中隐藏卡片），避免划掉后失效",
            ).forEach { (title, description) ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(ContinuousRoundedCornerShape(14.dp))
                        .background(colors.paper)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    Text(
                        text = title,
                        style = typography.rowSub.copy(
                            fontFamily = displayFont,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        color = colors.ink,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = description,
                        style = typography.rowSub.copy(
                            fontFamily = displayFont,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Normal,
                            lineHeight = 18.sp,
                        ),
                        color = colors.secondary,
                    )
                }
            }
        }
    }
}

/**
 * 进程级应用列表缓存：
 * - 首次启动在 IO 线程扫描并解码图标，之后切页直接命中内存缓存，零重复扫描与解码；
 * - Mutex 防并发重复加载。
 */
internal object LaunchableAppsCache {
    @Volatile
    private var cached: List<InstalledAppItem>? = null
    private val mutex = Mutex()

    fun peek(): List<InstalledAppItem>? = cached

    suspend fun getOrLoad(context: Context): List<InstalledAppItem> {
        cached?.let { return it }
        return mutex.withLock {
            cached?.let { it } ?: withContext(Dispatchers.IO) {
                loadLaunchableApps(context.applicationContext).also { cached = it }
            }
        }
    }
}

private fun loadLaunchableApps(context: Context): List<InstalledAppItem> {
    val pm = context.packageManager
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    val resolved = pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
    val seen = HashSet<String>()
    val out = ArrayList<InstalledAppItem>(resolved.size)
    for (ri in resolved) {
        val pkg = ri.activityInfo?.packageName ?: continue
        if (pkg == context.packageName || !seen.add(pkg)) continue
        val label = runCatching { ri.loadLabel(pm).toString() }.getOrDefault(pkg)
        val icon = runCatching { ri.loadIcon(pm).toBitmap(96, 96).asImageBitmap() }.getOrNull()
        val hint = FindX10Profile.CURATED_HINTS[pkg]
        out += InstalledAppItem(
            packageName = pkg,
            label = label,
            icon = icon,
            oemNote = hint?.oemNote,
            recommendedTier = hint?.suggestedTier,
        )
    }
    return out
}
