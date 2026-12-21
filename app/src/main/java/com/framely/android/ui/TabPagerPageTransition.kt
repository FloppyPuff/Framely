package com.framely.android.ui

import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import kotlin.math.abs

/**
 * 主 Tab 切页过渡动画（仅在绘制阶段读取 Pager 连续进度，120Hz 零重组）：
 * - 居中页保持 100% 缩放与不透明；
 * - 跟随手指拖动、点击切页及弹簧收尾时，相邻页面按距离平滑缩小、轻微下沉并淡入淡出，
 *   形成有层次的景深卡片切换感；
 * - 不引入实时模糊 / RenderEffect / 额外离屏层，系统「减弱动态效果」时自动直通。
 */
@Composable
fun Modifier.tabPagerPageTransition(
    pagerState: PagerState,
    page: Int,
    reducedMotion: Boolean,
): Modifier {
    if (reducedMotion) return this
    return this.graphicsLayer {
        val pagePosition = pagerState.currentPage + pagerState.currentPageOffsetFraction
        val distance = abs(page - pagePosition).coerceIn(0f, 1f)
        val proximity = 1f - distance
        val eased = proximity * proximity * (3f - 2f * proximity)
        val scale = lerp(0.935f, 1f, eased)
        scaleX = scale
        scaleY = scale
        alpha = lerp(0.35f, 1f, eased)
        translationY = lerp(14.dp.toPx(), 0f, eased)
    }
}
