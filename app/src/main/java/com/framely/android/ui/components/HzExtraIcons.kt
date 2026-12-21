package com.framely.android.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * 帧律专用线性图标集（无第三方依赖）：
 * - 首页底栏「仪表盘」双态图标：线宽 / 视口 / 光学包围盒与 [CadenceNavIcons] 其余图标对齐；
 * - 设置页 [BatterySaver]、[VisibilityOff]：补齐 CadenceLineIcons 未内置的语义图标，线宽 2.0f 圆头描边。
 */
object HzExtraIcons {

    // 仪表盘几何：圆心 (12, 12.5)、外半径 9.0、260° 圆弧（底部仅留 100° 小缺口），
    // 与四宫格/齿轮图标的光学高度和视觉份量对齐。
    private const val GAUGE_CX = 12f
    private const val GAUGE_CY = 12.5f
    private const val GAUGE_OUTER_R = 9.0f
    private const val GAUGE_INNER_R = 6.2f
    private const val GAUGE_START_X = 5.106f
    private const val GAUGE_END_X = 18.894f
    private const val GAUGE_OUTER_END_Y = 18.285f
    private const val GAUGE_INNER_START_X = 7.25f
    private const val GAUGE_INNER_END_X = 16.75f
    private const val GAUGE_INNER_END_Y = 16.49f

    /** 首页（未选中）：圆头线性速度仪表盘（260° 近整圆） */
    val GaugeOutline: ImageVector by lazy {
        ImageVector.Builder(
            name = "HzGaugeOutline",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.1f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                // 260° 近整圆仪表弧（底部仅留小缺口）
                moveTo(GAUGE_START_X, GAUGE_OUTER_END_Y)
                arcTo(GAUGE_OUTER_R, GAUGE_OUTER_R, 0f, true, true, GAUGE_END_X, GAUGE_OUTER_END_Y)
                // 指针
                moveTo(GAUGE_CX, GAUGE_CY)
                lineTo(16.1f, 8.3f)
            }
            path(fill = SolidColor(Color.Black)) {
                // 中心轴点
                moveTo(GAUGE_CX + 1.4f, GAUGE_CY)
                arcTo(1.4f, 1.4f, 0f, true, true, GAUGE_CX - 1.4f, GAUGE_CY)
                arcTo(1.4f, 1.4f, 0f, true, true, GAUGE_CX + 1.4f, GAUGE_CY)
                close()
            }
        }.build()
    }

    /** 首页（选中）：实心弧形表盘 + 指针 + 中心轴 */
    val GaugeFilled: ImageVector by lazy {
        ImageVector.Builder(
            name = "HzGaugeFilled",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(fill = SolidColor(Color.Black)) {
                // 实心弧形表带（260°）
                moveTo(GAUGE_START_X, GAUGE_OUTER_END_Y)
                arcTo(GAUGE_OUTER_R, GAUGE_OUTER_R, 0f, true, true, GAUGE_END_X, GAUGE_OUTER_END_Y)
                lineTo(GAUGE_INNER_END_X, GAUGE_INNER_END_Y)
                arcTo(GAUGE_INNER_R, GAUGE_INNER_R, 0f, true, false, GAUGE_INNER_START_X, GAUGE_INNER_END_Y)
                close()
            }
            path(fill = SolidColor(Color.Black)) {
                // 实心指针
                moveTo(11.0f, 13.0f)
                lineTo(15.7f, 7.5f)
                lineTo(16.8f, 8.4f)
                lineTo(12.9f, 13.7f)
                close()
            }
            path(fill = SolidColor(Color.Black)) {
                // 中心轴
                moveTo(GAUGE_CX + 2.1f, GAUGE_CY)
                arcTo(2.1f, 2.1f, 0f, true, true, GAUGE_CX - 2.1f, GAUGE_CY)
                arcTo(2.1f, 2.1f, 0f, true, true, GAUGE_CX + 2.1f, GAUGE_CY)
                close()
            }
        }.build()
    }

    /** 设置页：纯重置 / 回退（无时钟指针的逆时针环形箭头，RotateCcw 样式） */
    val RotateCcw: ImageVector by lazy {
        ImageVector.Builder(
            name = "HzRotateCcw",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                // 逆时针主弧（左侧 → 底部 → 右侧 → 顶部）
                moveTo(3f, 12f)
                arcTo(9f, 9f, 0f, true, false, 12f, 3f)
                arcTo(9.75f, 9.75f, 0f, false, false, 5.26f, 5.74f)
                lineTo(3f, 8f)
                // 左上角箭头（3,3 → 3,8 → 8,8）
                moveTo(3f, 3f)
                lineTo(3f, 8f)
                lineTo(8f, 8f)
            }
        }.build()
    }

    /** 设置页：省电模式（电池 + 闪电） */
    val BatterySaver: ImageVector by lazy {
        ImageVector.Builder(
            name = "HzBatterySaver",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                // 电池主体
                moveTo(5.8f, 7.4f)
                horizontalLineTo(15.8f)
                curveTo(17.3f, 7.4f, 18.4f, 8.5f, 18.4f, 10f)
                verticalLineTo(14f)
                curveTo(18.4f, 15.5f, 17.3f, 16.6f, 15.8f, 16.6f)
                horizontalLineTo(5.8f)
                curveTo(4.3f, 16.6f, 3.2f, 15.5f, 3.2f, 14f)
                verticalLineTo(10f)
                curveTo(3.2f, 8.5f, 4.3f, 7.4f, 5.8f, 7.4f)
                close()
            }
            path(fill = SolidColor(Color.Black)) {
                // 电池正极
                moveTo(18.6f, 10.2f)
                horizontalLineTo(19.9f)
                curveTo(20.6f, 10.2f, 21.2f, 10.8f, 21.2f, 11.5f)
                verticalLineTo(12.5f)
                curveTo(21.2f, 13.2f, 20.6f, 13.8f, 19.9f, 13.8f)
                horizontalLineTo(18.6f)
                close()
            }
            path(fill = SolidColor(Color.Black)) {
                // 闪电
                moveTo(11.4f, 9.1f)
                lineTo(8.1f, 12.4f)
                horizontalLineTo(10.4f)
                lineTo(9.6f, 14.9f)
                lineTo(13.0f, 11.4f)
                horizontalLineTo(10.7f)
                close()
            }
        }.build()
    }

    /** 设置页：隐藏 / 不可见（带斜杠的眼睛） */
    val VisibilityOff: ImageVector by lazy {
        ImageVector.Builder(
            name = "HzVisibilityOff",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                // 眼眶
                moveTo(2.9f, 12.2f)
                curveTo(5.2f, 8.2f, 8.4f, 6.3f, 12f, 6.3f)
                curveTo(15.6f, 6.3f, 18.8f, 8.2f, 21.1f, 12.2f)
                curveTo(18.8f, 16.2f, 15.6f, 18.1f, 12f, 18.1f)
                curveTo(8.4f, 18.1f, 5.2f, 16.2f, 2.9f, 12.2f)
                close()
                // 瞳孔
                moveTo(15f, 12.2f)
                arcTo(3f, 3f, 0f, true, true, 9f, 12.2f)
                arcTo(3f, 3f, 0f, true, true, 15f, 12.2f)
                close()
                // 斜杠
                moveTo(4.2f, 4.2f)
                lineTo(19.8f, 19.8f)
            }
        }.build()
    }
}
