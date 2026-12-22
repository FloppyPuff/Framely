package com.framely.android.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.framely.android.ui.haptics.LocalLinenHaptics
import com.framely.android.ui.theme.ContinuousRoundedCornerShape
import com.framely.android.ui.theme.DisplayFontFamily
import com.framely.android.ui.theme.LocalLinenColors
import com.framely.android.ui.theme.LocalLinenTypography
import com.framely.android.ui.theme.rememberReducedMotion

/** 原型统一顶部内容避让（状态栏 + 贴纸标题栏高度）。 */
@Composable
fun rememberHzTopContentPadding(): Dp {
    val density = LocalDensity.current
    val statusTop = WindowInsets.statusBars.getTop(density)
    return with(density) { statusTop.toDp() } + 66.dp
}

/**
 * 高保真原型贴纸标题栏：纯纸色底 + 底部 10dp 渐隐，右侧可挂状态胶囊或操作按钮。
 * 作为同级兄弟浮层渲染，避免内容透色穿帮。
 */
@Composable
fun HzPageHeader(
    title: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    val colors = LocalLinenColors.current
    val typography = LocalLinenTypography.current
    val fadeBrush = remember(colors.paper) {
        Brush.verticalGradient(listOf(colors.paper, colors.paper.copy(alpha = 0f)))
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.paper),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = typography.largeTitle.copy(
                    fontFamily = DisplayFontFamily,
                    fontSize = 27.sp,
                    lineHeight = 31.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.025).em,
                ),
                color = colors.ink,
                maxLines = 1,
            )
            if (trailing != null) {
                Spacer(Modifier.weight(1f))
                trailing()
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .background(fadeBrush),
        )
    }
}

/**
 * 原型小圆点脉冲指示（用于设备连接 / 无障碍监听状态）。
 * [pulsing] 为 false 时完全退出无限动画，避免离屏顶栏持续请求帧。
 */
@Composable
fun HzPulseDot(
    color: Color,
    modifier: Modifier = Modifier,
    size: Dp = 6.5.dp,
    pulsing: Boolean = true,
) {
    if (!pulsing) {
        Box(modifier = modifier.size(size).background(color, CircleShape))
        return
    }
    val reducedMotion = rememberReducedMotion()
    if (reducedMotion) {
        Box(modifier = modifier.size(size).background(color, CircleShape))
        return
    }
    val transition = rememberInfiniteTransition(label = "hzPulseDot")
    val scale by transition.animateFloat(
        initialValue = 1f,
        targetValue = 0.85f,
        animationSpec = infiniteRepeatable(tween(1100), RepeatMode.Reverse),
        label = "hzPulseScale",
    )
    val alpha by transition.animateFloat(
        initialValue = 1f,
        targetValue = 0.45f,
        animationSpec = infiniteRepeatable(tween(1100), RepeatMode.Reverse),
        label = "hzPulseAlpha",
    )
    Box(
        modifier = modifier
            .size(size)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                this.alpha = alpha
            }
            .background(color, CircleShape),
    )
}

/** 原型弹窗同款等宽圆角按钮（高 42dp / 14dp 连续圆角）。 */
@Composable
fun HzDialogButton(
    text: String,
    primary: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = LocalLinenColors.current
    val typography = LocalLinenTypography.current
    val haptics = LocalLinenHaptics.current
    val shape = ContinuousRoundedCornerShape(14.dp)
    val interaction = remember { MutableInteractionSource() }
    val bg = when {
        !enabled -> colors.well
        primary -> colors.cobaltFill
        else -> colors.well
    }
    val fg = when {
        !enabled -> colors.tertiary
        primary -> colors.onCobalt
        else -> colors.ink
    }
    Box(
        modifier = modifier
            .defaultMinSize(minHeight = 42.dp)
            .height(42.dp)
            .clip(shape)
            .background(bg)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
            ) {
                haptics.click()
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = typography.action.copy(
                fontFamily = DisplayFontFamily,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Bold,
                fontFeatureSettings = "tnum",
            ),
            color = fg,
            maxLines = 1,
        )
    }
}

/** 原型轻量胶囊（状态徽标 / 小操作）。 */
@Composable
fun HzPill(
    text: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    pulseDot: Boolean = false,
    pulseActive: Boolean = true,
    borderColor: Color? = null,
    fontSize: Float = 12f,
) {
    val typography = LocalLinenTypography.current
    val base = modifier
        .clip(CircleShape)
        .background(containerColor)
        .then(if (borderColor != null) Modifier.border(1.dp, borderColor, CircleShape) else Modifier)
    val clickModifier = if (onClick != null) {
        Modifier.clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = onClick,
        )
    } else {
        Modifier
    }
    Row(
        modifier = base.then(clickModifier).padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (pulseDot) {
            HzPulseDot(color = contentColor, pulsing = pulseActive)
            Spacer(Modifier.width(5.dp))
        }
        Text(
            text = text,
            style = typography.caption.copy(
                fontFamily = DisplayFontFamily,
                fontSize = fontSize.sp,
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = "tnum",
            ),
            color = contentColor,
            maxLines = 1,
        )
    }
}
