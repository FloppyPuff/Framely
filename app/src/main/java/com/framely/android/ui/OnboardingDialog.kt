package com.framely.android.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.framely.android.ui.components.CadenceLineIcons
import com.framely.android.ui.components.CadenceNavIcons
import com.framely.android.ui.components.HzExtraIcons
import com.framely.android.ui.components.LinenModalDialog
import com.framely.android.ui.haptics.LocalLinenHaptics
import com.framely.android.ui.motion.rememberEffectiveMotionSpeed
import com.framely.android.ui.theme.CadenceMotion
import com.framely.android.ui.theme.ContinuousRoundedCornerShape
import com.framely.android.ui.theme.DisplayFontFamily
import com.framely.android.ui.theme.LocalLinenColors
import com.framely.android.ui.theme.LocalLinenTypography
import com.framely.android.ui.theme.rememberReducedMotion
import kotlinx.coroutines.launch

internal data class OnboardingTip(
    val title: String,
    val detail: String,
)

internal enum class OnboardingAccent { COBALT, WARNING, SUCCESS }

internal data class OnboardingStep(
    val badge: String,
    val title: String,
    val subtitle: String,
    val accent: OnboardingAccent,
    val tips: List<OnboardingTip>,
)

internal val OnboardingSteps: List<OnboardingStep> = listOf(
    OnboardingStep(
        badge = "全局高刷",
        title = "点一下，全程顺滑",
        subtitle = "轻松开启全局 120Hz 或 144Hz",
        accent = OnboardingAccent.COBALT,
        tips = listOf(
            OnboardingTip(
                title = "自由选择刷新率",
                detail = "在首页点选 120Hz 或 144Hz，立刻全局生效。",
            ),
            OnboardingTip(
                title = "不用留后台",
                detail = "设好就能关掉应用，没有常驻通知，也不占后台。",
            ),
            OnboardingTip(
                title = "重启自动恢复",
                detail = "重启手机后自动生效，随时点「自动」就能还原。",
            ),
        ),
    ),
    OnboardingStep(
        badge = "按应用设置",
        title = "不同应用，各自顺手",
        subtitle = "视频、游戏、相机都能单独调整",
        accent = OnboardingAccent.WARNING,
        tips = listOf(
            OnboardingTip(
                title = "一键套用推荐",
                detail = "在「应用」页查看常见软件建议，点一下即可设置。",
            ),
            OnboardingTip(
                title = "灵活指定档位",
                detail = "例如相机设为「自动」，常玩的游戏单独开 144Hz。",
            ),
            OnboardingTip(
                title = "打开自动切档",
                detail = "开启辅助开关即可自动切换；多任务里给帧律加锁可防误划失效。",
            ),
        ),
    ),
    OnboardingStep(
        badge = "日常小技巧",
        title = "切换顺手，用得放心",
        subtitle = "几个实用细节，按习惯随心调",
        accent = OnboardingAccent.SUCCESS,
        tips = listOf(
            OnboardingTip(
                title = "下拉快捷开关",
                detail = "在手机控制中心添加「帧律」，随时一键切换档位。",
            ),
            OnboardingTip(
                title = "省电时自动暂停",
                detail = "开启省电模式时自动暂停，退出后再帮你恢复。",
            ),
            OnboardingTip(
                title = "卸载前点回「自动」",
                detail = "想恢复默认随时点「自动」，重启手机也会自动还原。",
            ),
        ),
    ),
)

private fun stepIcon(index: Int): ImageVector = when (index) {
    0 -> HzExtraIcons.GaugeFilled
    1 -> CadenceNavIcons.ScheduleFilled
    else -> CadenceLineIcons.Widgets
}

/**
 * 首次启动引导弹窗（以及设置页“新手引导”重看入口）：
 * 必须放置在 `MainActivity` 中 `cadenceGlassSource` 之外的同级兄弟浮层区。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun OnboardingDialog(
    visible: Boolean,
    onFinish: () -> Unit,
) {
    val colors = LocalLinenColors.current
    val typography = LocalLinenTypography.current
    val haptics = LocalLinenHaptics.current
    val reducedMotion = rememberReducedMotion()
    val effectiveSpeed = rememberEffectiveMotionSpeed()
    val scope = rememberCoroutineScope()
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { OnboardingSteps.size })

    LaunchedEffect(visible) {
        if (visible && pagerState.currentPage != 0) {
            pagerState.scrollToPage(0)
        }
    }

    val isFirstPage = pagerState.currentPage == 0
    val isLastPage = pagerState.currentPage == OnboardingSteps.lastIndex
    val pagerSpec = if (reducedMotion) {
        snap()
    } else {
        CadenceMotion.spatialSpring(CadenceMotion.Spatial.PagerSnap, effectiveSpeed)
    }

    LinenModalDialog(
        visible = visible,
        onDismissRequest = onFinish,
        title = "欢迎使用帧律 (${pagerState.currentPage + 1}/${OnboardingSteps.size})",
        dismissButton = {
            HzDialogButton(
                text = if (isFirstPage) "跳过" else "上一步",
                primary = false,
                onClick = {
                    haptics.tick()
                    if (isFirstPage) {
                        onFinish()
                    } else {
                        scope.launch {
                            pagerState.animateScrollToPage(
                                page = (pagerState.currentPage - 1).coerceAtLeast(0),
                                animationSpec = pagerSpec,
                            )
                        }
                    }
                },
                modifier = Modifier.weight(1f),
            )
        },
        confirmButton = {
            HzDialogButton(
                text = if (isLastPage) "开始使用" else "下一步",
                primary = true,
                onClick = {
                    if (isLastPage) {
                        haptics.confirm()
                        onFinish()
                    } else {
                        haptics.click()
                        scope.launch {
                            pagerState.animateScrollToPage(
                                page = (pagerState.currentPage + 1).coerceAtMost(OnboardingSteps.lastIndex),
                                animationSpec = pagerSpec,
                            )
                        }
                    }
                },
                modifier = Modifier.weight(1f),
            )
        },
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 284.dp),
                verticalAlignment = Alignment.Top,
                pageSpacing = 12.dp,
                key = { it },
            ) { page ->
                OnboardingStepPage(
                    step = OnboardingSteps[page],
                    icon = stepIcon(page),
                )
            }

            Spacer(Modifier.height(14.dp))

            // 底部药丸式进度指示器
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OnboardingSteps.indices.forEach { index ->
                    val selected = index == pagerState.currentPage
                    val dotWidth by animateDpAsState(
                        targetValue = if (selected) 20.dp else 6.dp,
                        label = "onboardingDotWidth",
                    )
                    val dotColor by animateColorAsState(
                        targetValue = if (selected) colors.cobalt else colors.hairline,
                        label = "onboardingDotColor",
                    )
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 3.dp)
                            .width(dotWidth)
                            .height(6.dp)
                            .clip(CircleShape)
                            .background(dotColor),
                    )
                }
            }
        }
    }
}

@Composable
private fun OnboardingStepPage(
    step: OnboardingStep,
    icon: ImageVector,
) {
    val colors = LocalLinenColors.current
    val typography = LocalLinenTypography.current
    val displayFont = DisplayFontFamily
    val (accentColor: Color, accentSoft: Color) = when (step.accent) {
        OnboardingAccent.COBALT -> colors.cobalt to colors.cobaltSoft
        OnboardingAccent.WARNING -> colors.warning to colors.warningSoft
        OnboardingAccent.SUCCESS -> colors.success to colors.successSoft
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        // 顶部主题视觉头卡
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(ContinuousRoundedCornerShape(16.dp))
                .background(accentSoft)
                .border(
                    width = 1.dp,
                    color = accentColor.copy(alpha = if (colors.isDark) 0.28f else 0.18f),
                    shape = ContinuousRoundedCornerShape(16.dp),
                )
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(ContinuousRoundedCornerShape(12.dp))
                    .background(accentColor.copy(alpha = if (colors.isDark) 0.22f else 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(22.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = step.badge,
                    style = typography.caption.copy(
                        fontFamily = displayFont,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = accentColor,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = step.title,
                    style = typography.rowLabel.copy(
                        fontFamily = displayFont,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    color = colors.ink,
                )
                Spacer(Modifier.height(1.dp))
                Text(
                    text = step.subtitle,
                    style = typography.caption.copy(
                        fontFamily = displayFont,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                    ),
                    color = colors.secondary,
                )
            }
        }

        // 要点列表卡片
        step.tips.forEach { tip ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(ContinuousRoundedCornerShape(14.dp))
                    .background(colors.paper)
                    .padding(horizontal = 12.dp, vertical = 9.dp),
            ) {
                Text(
                    text = tip.title,
                    style = typography.rowSub.copy(
                        fontFamily = displayFont,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    color = colors.ink,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = tip.detail,
                    style = typography.rowSub.copy(
                        fontFamily = displayFont,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Normal,
                        lineHeight = 17.sp,
                    ),
                    color = colors.secondary,
                )
            }
        }
    }
}
