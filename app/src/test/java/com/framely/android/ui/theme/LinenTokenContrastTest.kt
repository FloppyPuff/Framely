package com.framely.android.ui.theme

import androidx.compose.ui.graphics.Color
import kotlin.math.pow
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 四套配色 × 浅/深共 6 张色票的文本与语义色对比度回归：
 * - 正文/弱化文字、warning/success/danger 语义文字在 card/paper/well 及同色系浅底上 >= 4.5:1；
 * - 实色按钮/警告芯片前景 onCobalt / onWarning 相对底色 >= 4.5:1；
 * - 开关滑块与轨道（非文本控件）>= 3:1。
 */
class LinenTokenContrastTest {

    private fun linearize(channel: Float): Double {
        val c = channel.toDouble()
        return if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    }

    private fun relativeLuminance(color: Color): Double =
        0.2126 * linearize(color.red) +
            0.7152 * linearize(color.green) +
            0.0722 * linearize(color.blue)

    private fun contrastRatio(a: Color, b: Color): Double {
        val l1 = relativeLuminance(a)
        val l2 = relativeLuminance(b)
        val lighter = maxOf(l1, l2)
        val darker = minOf(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    private fun compositeOver(foreground: Color, background: Color): Color {
        val alpha = foreground.alpha.coerceIn(0f, 1f)
        return Color(
            red = foreground.red * alpha + background.red * (1f - alpha),
            green = foreground.green * alpha + background.green * (1f - alpha),
            blue = foreground.blue * alpha + background.blue * (1f - alpha),
            alpha = 1f,
        )
    }

    private fun assertContrast(label: String, foreground: Color, background: Color, minimum: Double) {
        val ratio = contrastRatio(foreground, background)
        assertTrue("$label contrast=$ratio must be >= $minimum", ratio >= minimum)
    }

    @Test
    fun `text and semantic tokens meet contrast across all palettes`() {
        for (scheme in LinenColorScheme.entries) {
            for (isDark in listOf(false, true)) {
                val colors = resolveLinenColors(scheme, isDark)
                val label = "$scheme/${if (isDark) "dark" else "light"}"
                val surfaces = listOf(
                    "card" to colors.card,
                    "paper" to colors.paper,
                    "well" to colors.well,
                )

                for ((surfaceName, surface) in surfaces) {
                    assertContrast("$label ink on $surfaceName", colors.ink, surface, 4.5)
                    assertContrast("$label secondary on $surfaceName", colors.secondary, surface, 4.5)
                    assertContrast("$label tertiary on $surfaceName", colors.tertiary, surface, 4.5)
                    assertContrast("$label warning on $surfaceName", colors.warning, surface, 4.5)
                    assertContrast("$label success on $surfaceName", colors.success, surface, 4.5)
                    assertContrast("$label danger on $surfaceName", colors.danger, surface, 4.5)
                }

                // 语义浅底 / 同色系淡色底
                assertContrast("$label warning on warningSoft", colors.warning, colors.warningSoft, 4.5)
                assertContrast("$label danger on dangerSoft", colors.danger, colors.dangerSoft, 4.5)
                for ((surfaceName, surface) in surfaces) {
                    assertContrast(
                        "$label warning on 13% tint over $surfaceName",
                        colors.warning,
                        compositeOver(colors.warning.copy(alpha = 0.13f), surface),
                        4.5,
                    )
                    assertContrast(
                        "$label success on successSoft over $surfaceName",
                        colors.success,
                        compositeOver(colors.successSoft, surface),
                        4.5,
                    )
                }

                // 实色底前景
                assertContrast("$label onCobalt on cobaltFill", colors.onCobalt, colors.cobaltFill, 4.5)
                assertContrast("$label onWarning on warning", colors.onWarning, colors.warning, 4.5)

                // 非文本控件：开关滑块/轨道
                assertContrast("$label switchOffThumb on switchOffTrack", colors.switchOffThumb, colors.switchOffTrack, 3.0)
                assertContrast("$label switchOnThumb on switchOnTrack", colors.switchOnThumb, colors.switchOnTrack, 3.0)
            }
        }
    }
}
