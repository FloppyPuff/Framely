package com.framely.android.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.framely.android.ui.haptics.LocalLinenHaptics
import com.framely.android.ui.motion.rememberEffectiveMotionSpeed
import com.framely.android.ui.theme.CadenceMotion
import com.framely.android.ui.theme.ContinuousRoundedCornerShape
import com.framely.android.ui.theme.DisplayFontFamily
import com.framely.android.ui.theme.LocalLinenColors
import com.framely.android.ui.theme.LocalLinenTypography
import com.framely.android.ui.theme.rememberReducedMotion
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Immutable
data class LinenToastMessage(
    val id: Long,
    val message: String,
    val isError: Boolean = false,
    val durationMs: Long = if (isError) 3_600L else 1_900L,
)

/**
 * 高保真原型同款底部浮动 Toast：
 * - 深色墨底微圆角胶囊（深色模式为抬升炭灰 + 极细描边），支持可选「撤销」操作按钮；
 * - 单一连续进度驱动透明度、缩放与纵向位移，逐帧仅刷新 graphicsLayer 零重组。
 */
@Composable
fun LinenToastOverlay(
    toast: LinenToastMessage?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    bottomPadding: Dp = 84.dp,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val colors = LocalLinenColors.current
    val typography = LocalLinenTypography.current
    val haptics = LocalLinenHaptics.current
    val effectiveSpeed = rememberEffectiveMotionSpeed()
    val motionOff = rememberReducedMotion()
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    val currentActionLabel by rememberUpdatedState(actionLabel)
    val currentOnAction by rememberUpdatedState(onAction)
    val animatedBottomPadding by animateDpAsState(
        targetValue = bottomPadding,
        animationSpec = if (motionOff) {
            snap()
        } else {
            CadenceMotion.spatialSpecDp(CadenceMotion.Spatial.Surface, effectiveSpeed)
        },
        label = "toastBottomPadding",
    )

    var renderedToast by remember { mutableStateOf<LinenToastMessage?>(null) }
    val visibility = remember { Animatable(0f) }

    LaunchedEffect(toast?.id) {
        val incoming = toast
        if (incoming == null) {
            if (renderedToast != null) {
                if (motionOff) {
                    visibility.snapTo(0f)
                } else {
                    visibility.animateTo(
                        targetValue = 0f,
                        animationSpec = CadenceMotion.Effects.exitSpec(
                            preset = effectiveSpeed,
                            spatial = CadenceMotion.Spatial.Compact,
                            ratio = 0.42f,
                        ),
                    )
                }
                renderedToast = null
            }
            return@LaunchedEffect
        }

        renderedToast = incoming
        if (motionOff) {
            visibility.snapTo(1f)
        } else if (visibility.value < 0.999f) {
            visibility.animateTo(
                targetValue = 1f,
                animationSpec = CadenceMotion.spatialSpring(
                    CadenceMotion.Spatial.Micro,
                    effectiveSpeed,
                ),
            )
        }

        val holdMs = if (currentActionLabel != null) {
            3_600L
        } else {
            maxOf(
                incoming.durationMs,
                1_500L + incoming.message.length * 42L,
            ).coerceAtMost(5_200L)
        }
        delay(holdMs)

        if (motionOff) {
            visibility.snapTo(0f)
        } else {
            visibility.animateTo(
                targetValue = 0f,
                animationSpec = CadenceMotion.Effects.exitSpec(
                    preset = effectiveSpeed,
                    spatial = CadenceMotion.Spatial.Compact,
                    ratio = 0.42f,
                ),
            )
        }
        if (renderedToast?.id == incoming.id) {
            renderedToast = null
            currentOnDismiss()
        }
    }

    val current = renderedToast ?: return
    val toastShape = CircleShape
    val containerColor = if (colors.isDark) colors.bgPressed else colors.ink
    val contentColor = if (colors.isDark) colors.ink else colors.paper
    val actionBg = if (colors.isDark) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.16f)
    val actionInteraction = remember { MutableInteractionSource() }

    Box(
        modifier = modifier
            .navigationBarsPadding()
            .padding(bottom = animatedBottomPadding)
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .widthIn(max = 344.dp)
                .defaultMinSize(minHeight = 38.dp)
                .graphicsLayer {
                    val p = visibility.value
                    val clamped = p.coerceIn(0f, 1f)
                    alpha = (clamped * 1.55f).coerceIn(0f, 1f)
                    val scale = 0.94f + 0.06f * p
                    scaleX = scale
                    scaleY = scale
                    translationY = (1f - p) * 14.dp.toPx()
                }
                .clip(toastShape)
                .background(containerColor)
                .then(
                    if (colors.isDark) {
                        Modifier.border(1.dp, Color.White.copy(alpha = 0.10f), toastShape)
                    } else {
                        Modifier
                    },
                )
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = current.message,
                color = contentColor,
                style = typography.rowSub.copy(
                    fontFamily = DisplayFontFamily,
                    fontSize = 12.5.sp,
                    lineHeight = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = "tnum",
                ),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            val label = currentActionLabel
            if (label != null) {
                Spacer(Modifier.width(10.dp))
                Box(
                    modifier = Modifier
                        .clip(ContinuousRoundedCornerShape(8.dp))
                        .background(actionBg)
                        .clickable(
                            interactionSource = actionInteraction,
                            indication = null,
                        ) {
                            haptics.tick()
                            currentOnAction?.invoke()
                            currentOnDismiss()
                        }
                        .padding(horizontal = 9.dp, vertical = 4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        color = contentColor,
                        style = typography.caption.copy(
                            fontFamily = DisplayFontFamily,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
