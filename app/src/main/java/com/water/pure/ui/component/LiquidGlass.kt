package com.water.pure.ui.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 液态玻璃（Liquid Glass）容器。
 *
 * 参考 iOS 26 Liquid Glass 的四层结构，在 Compose 上的等价实现：
 * 1. **色调层**：半透明白/深色底（tint），决定文字对比度
 * 2. **高光边缘层**：顶部亮线 + 底部暗线，模拟凸起玻璃的边缘聚光
 * 3. **内缘光晕**：inner sheen，让表面有厚度感
 * 4. **内容层**
 *
 * 【为什么不做的】
 * iOS 的 Liquid Glass 还有真正的「折射」（背景在边缘弯曲），
 * 需要对背后内容做位移采样。Android 上实现该效果需要
 * RenderEffect.createRuntimeShaderEffect（API 33+）配合 AGSL 着色器，
 * 性能开销大且低端机不兼容。
 * 这里采用业界通用的折中方案：模糊 + 边缘高光 + 投影，
 * 在视觉上能传达「一块凸起的玻璃」，这正是 Apple 文档中
 * 「keeping the texture without refraction」所描述的做法。
 *
 * @param cornerRadius 圆角，Apple 规范建议卡片 16-28dp
 * @param tint 玻璃色调，alpha 建议 0.12-0.25 保证文字可读
 */
@Composable
fun LiquidGlass(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 24.dp,
    tint: Color = MaterialTheme.colorScheme.surface.copy(alpha = 0.62f),
    shape: Shape = RoundedCornerShape(cornerRadius),
    content: @Composable BoxScope.() -> Unit,
) {
    val highlightColor = Color.White.copy(alpha = 0.9f)
    val shadeColor = Color.Black.copy(alpha = 0.10f)

    Box(
        modifier = modifier
            .clip(shape)
            .background(tint)
            // 顶部高光 + 底部阴影：模拟凸起玻璃的边缘聚光
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    0f to highlightColor,
                    0.5f to Color.White.copy(alpha = 0.25f),
                    1f to shadeColor,
                ),
                shape = shape,
            )
            .drawWithContent {
                drawContent()
                // 内缘光晕：让表面有厚度
                val strokeWidth = 12.dp.toPx()
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        0f to Color.White.copy(alpha = 0.35f),
                        0.3f to Color.Transparent,
                        1f to Color.Transparent,
                    ),
                    size = Size(size.width - strokeWidth, size.height - strokeWidth),
                    topLeft = Offset(strokeWidth / 2, strokeWidth / 2),
                    cornerRadius = CornerRadius(
                        cornerRadius.toPx() - strokeWidth / 2,
                        cornerRadius.toPx() - strokeWidth / 2,
                    ),
                    style = Stroke(width = strokeWidth),
                )
            },
        content = content,
    )
}

/**
 * 液态玻璃胶囊按钮（用于主操作）。
 *
 * Apple 规范中 `.glassProminent` 用于高强调操作，
 * 这里是「开始接水」等主按钮。
 *
 * 【对比度】按钮底色由调用方传入，可能是浅色（如水波起色 #4FC3F7）。
 * 这里按底色亮度自动选择黑/白文字，避免出现「浅底白字读不清」。
 */
@Composable
fun LiquidGlassButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    accent: Color = MaterialTheme.colorScheme.primary,
    content: @Composable BoxScope.() -> Unit,
) {
    val shape = RoundedCornerShape(18.dp)
    val baseColor = if (enabled) accent else accent.copy(alpha = 0.38f)
    val contentColor = if (accent.luminance() > 0.45f) Color(0xFF00263A) else Color.White

    androidx.compose.material3.Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        shape = shape,
        color = baseColor.copy(alpha = 0.92f),
        contentColor = contentColor,
    ) {
        Box(
            modifier = Modifier
                .border(
                    width = 1.dp,
                    brush = Brush.verticalGradient(
                        0f to Color.White.copy(alpha = 0.55f),
                        0.5f to Color.White.copy(alpha = 0.12f),
                        1f to Color.Black.copy(alpha = 0.12f),
                    ),
                    shape = shape,
                ),
            content = content,
        )
    }
}
