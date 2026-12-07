package com.water.pure.ui.designsystem

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.water.pure.data.Stats
import com.water.pure.ui.theme.LocalAppleColors
import com.water.pure.ui.theme.tabular
import com.water.pure.util.DurationFormat
import java.util.Locale
import kotlin.math.PI
import kotlin.math.sin

/**
 * Apple Fitness / Health 风格饮水圆环。
 */
@Composable
fun HydrationRing(
    progress: Float,
    modifier: Modifier = Modifier,
    size: Dp = 74.dp,
    strokeWidth: Dp = 8.dp,
    centerContent: @Composable () -> Unit = {},
) {
    val apple = LocalAppleColors.current
    val animatedProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessLow),
        label = "hydrationRing",
    )

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = strokeWidth.toPx()
            val inset = strokePx / 2f
            val arcSize = Size(this.size.width - strokePx, this.size.height - strokePx)
            val topLeft = Offset(inset, inset)

            // 轨道底环
            drawArc(
                color = apple.aqua.copy(alpha = if (apple.isDark) 0.20f else 0.16f),
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round),
            )

            // 渐变进度弧
            if (animatedProgress > 0.005f) {
                drawArc(
                    brush = Brush.sweepGradient(
                        0.0f to apple.aqua,
                        0.5f to apple.accent,
                        1.0f to apple.aqua,
                    ),
                    startAngle = -90f,
                    sweepAngle = 360f * animatedProgress,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round),
                )
            }
        }
        centerContent()
    }
}

/**
 * Apple 光学水波徽章（用于登录页品牌主视觉与接水进行中动效）。
 * 彻底取代简笔画卡通水滴，采用多层径向光学渐变 + 顶部镜面弧光 + 柔和液面波动。
 */
@Composable
fun OpticalWaterEmblem(
    modifier: Modifier = Modifier,
    size: Dp = 84.dp,
    animated: Boolean = true,
) {
    val apple = LocalAppleColors.current
    val transition = rememberInfiniteTransition(label = "waterOrb")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "wavePhase",
    )
    val pulse by transition.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "haloPulse",
    )

    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val cx = w / 2f
        val cy = h / 2f
        val r = w * 0.42f

        // 柔和外环境光晕
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    apple.aqua.copy(alpha = 0.28f),
                    apple.accent.copy(alpha = 0.08f),
                    Color.Transparent,
                ),
                center = Offset(cx, cy),
                radius = w * 0.50f * (if (animated) pulse else 1f),
            ),
            radius = w * 0.50f * (if (animated) pulse else 1f),
            center = Offset(cx, cy),
        )

        // 主玻璃水滴球体
        drawCircle(
            brush = Brush.linearGradient(
                colors = listOf(Color(0xFF5AC8FA), apple.accent, Color(0xFF0051B5)),
                start = Offset(cx - r, cy - r),
                end = Offset(cx + r, cy + r),
            ),
            radius = r,
            center = Offset(cx, cy),
        )

        // 内部柔和正弦液面波纹（半透明光学层）
        if (animated) {
            val wavePath = Path().apply {
                val baseY = cy + r * 0.12f
                val amp = r * 0.11f
                moveTo(cx - r * 0.85f, baseY)
                var x = -0.85f
                while (x <= 0.86f) {
                    val px = cx + r * x
                    val py = baseY + sin(x * 3.5f + phase) * amp
                    lineTo(px, py)
                    x += 0.15f
                }
                lineTo(cx + r * 0.85f, cy + r)
                lineTo(cx - r * 0.85f, cy + r)
                close()
            }
            drawPath(
                path = wavePath,
                color = Color.White.copy(alpha = 0.16f),
            )
        }

        // 精致中心极简水滴轮廓
        val dropR = r * 0.34f
        val dropCy = cy + r * 0.10f
        val dropPath = Path().apply {
            moveTo(cx, cy - r * 0.48f)
            cubicTo(
                cx + dropR * 0.30f, cy - r * 0.20f,
                cx + dropR * 1.15f, dropCy - dropR * 0.25f,
                cx + dropR, dropCy,
            )
            cubicTo(
                cx + dropR, dropCy + dropR * 0.62f,
                cx + dropR * 0.52f, dropCy + dropR,
                cx, dropCy + dropR,
            )
            cubicTo(
                cx - dropR * 0.52f, dropCy + dropR,
                cx - dropR, dropCy + dropR * 0.62f,
                cx - dropR, dropCy,
            )
            cubicTo(
                cx - dropR * 1.15f, dropCy - dropR * 0.25f,
                cx - dropR * 0.30f, cy - r * 0.20f,
                cx, cy - r * 0.48f,
            )
            close()
        }
        drawPath(
            path = dropPath,
            color = Color.White.copy(alpha = 0.94f),
        )

        // 顶部镜面高光弧（光学透镜质感）
        drawArc(
            brush = Brush.verticalGradient(
                listOf(Color.White.copy(alpha = 0.58f), Color.Transparent),
            ),
            startAngle = 215f,
            sweepAngle = 110f,
            useCenter = false,
            topLeft = Offset(cx - r * 0.86f, cy - r * 0.86f),
            size = Size(r * 1.72f, r * 1.72f),
            style = Stroke(width = w * 0.028f, cap = StrokeCap.Round),
        )
    }
}

/**
 * Dynamic Island / Live Activity 风格接水实时条：
 * 当用户在接水过程中切换到统计/设置页时，悬浮提示正在接水并支持一键返回。
 */
@Composable
fun LivePouringBanner(
    deviceName: String,
    stepLabel: String,
    elapsedSeconds: Long,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val apple = LocalAppleColors.current
    val transition = rememberInfiniteTransition(label = "liveDot")
    val dotAlpha by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "dotAlpha",
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp)
            .shadow(10.dp, RoundedCornerShape(24.dp), ambientColor = Color.Black.copy(alpha = 0.25f))
            .clip(RoundedCornerShape(24.dp))
            .background(Color(0xFF141820))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f),
        ) {
            Box(
                modifier = Modifier
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(apple.aqua.copy(alpha = dotAlpha)),
            )
            Spacer(Modifier.width(10.dp))
            Column {
                Text(
                    text = deviceName,
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White,
                    maxLines = 1,
                )
                Text(
                    text = stepLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.72f),
                    maxLines = 1,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Text(
            text = DurationFormat.formatDuration(elapsedSeconds),
            style = MaterialTheme.typography.titleMedium.tabular(),
            color = apple.aqua,
            fontWeight = FontWeight.Bold,
        )
    }
}

/**
 * Apple Health 风格可交互近 7 天柱状图。
 *
 * 支持点击任意日期柱子高亮查看当天明细（次数 / 金额 / 水量），并支持在「消费」与「水量」视图间切换。
 */
@Composable
fun InteractiveAppleBarChart(
    days: List<Stats.DayStat>,
    selectedIndex: Int,
    showLitersMode: Boolean,
    onSelectDay: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (days.isEmpty()) return
    val apple = LocalAppleColors.current
    val haptic = LocalHapticFeedback.current
    val values = days.map { if (showLitersMode) it.estimatedLiters else it.totalYuan }
    val maxVal = values.maxOrNull()?.takeIf { it > 0.0 } ?: 1.0
    val avgVal = values.filter { it > 0.0 }.takeIf { it.isNotEmpty() }?.average()
    val safeIndex = selectedIndex.coerceIn(0, days.lastIndex)
    val selectedDay = days[safeIndex]

    Column(modifier = modifier.fillMaxWidth()) {
        // 顶部 Apple Health 风格选中日读数条
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom,
        ) {
            Column {
                Text(
                    text = "${selectedDay.label} · ${selectedDay.count} 次接水",
                    style = MaterialTheme.typography.labelMedium,
                    color = apple.labelSecondary,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = if (showLitersMode) {
                        if (selectedDay.estimatedLiters > 0) {
                            "%.2f 升".format(Locale.ROOT, selectedDay.estimatedLiters)
                        } else {
                            "0.00 升"
                        }
                    } else {
                        "¥%.2f".format(Locale.ROOT, selectedDay.totalYuan)
                    },
                    style = MaterialTheme.typography.headlineSmall.tabular(),
                    color = apple.labelPrimary,
                    fontWeight = FontWeight.Bold,
                )
            }
            if (avgVal != null) {
                Text(
                    text = if (showLitersMode) {
                        "日均 %.2f L".format(Locale.ROOT, avgVal)
                    } else {
                        "日均 ¥%.2f".format(Locale.ROOT, avgVal)
                    },
                    style = MaterialTheme.typography.labelSmall.tabular(),
                    color = apple.labelTertiary,
                )
            }
        }

        Spacer(Modifier.height(16.dp))

        // 柱状图画布 + 均值虚线 + 触控选柱
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(124.dp),
        ) {
            if (avgVal != null && maxVal > 0.0) {
                val avgFraction = (avgVal / maxVal).toFloat().coerceIn(0.12f, 0.92f)
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(92.dp)
                        .align(Alignment.TopCenter),
                ) {
                    val y = size.height * (1f - avgFraction)
                    drawLine(
                        color = apple.separator,
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = 1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom,
            ) {
                days.forEachIndexed { index, day ->
                    val raw = values[index]
                    val targetFraction = if (raw > 0.0) {
                        (raw / maxVal).toFloat().coerceIn(0.10f, 1f)
                    } else if (day.count > 0) {
                        0.10f
                    } else {
                        0.05f
                    }
                    val animatedFraction by animateFloatAsState(
                        targetValue = targetFraction,
                        animationSpec = spring(dampingRatio = 0.80f, stiffness = Spring.StiffnessMediumLow),
                        label = "bar_$index",
                    )
                    val isSelected = index == safeIndex
                    val barColor = when {
                        day.count == 0 -> apple.fillSecondary
                        isSelected -> if (showLitersMode) apple.aqua else apple.accent
                        else -> (if (showLitersMode) apple.aqua else apple.accent)
                            .copy(alpha = if (apple.isDark) 0.42f else 0.34f)
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelectDay(index)
                                },
                            )
                            .clearAndSetSemantics {
                                contentDescription = "${day.label}，${day.count} 次，实付 %.2f 元".format(
                                    Locale.ROOT,
                                    day.totalYuan,
                                )
                            },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            modifier = Modifier.height(92.dp),
                            contentAlignment = Alignment.BottomCenter,
                        ) {
                            Canvas(
                                modifier = Modifier
                                    .width(22.dp)
                                    .height((92f * animatedFraction).dp),
                            ) {
                                val r = 7.dp.toPx().coerceAtMost(size.width / 2f)
                                drawRoundRect(
                                    color = barColor,
                                    cornerRadius = CornerRadius(r, r),
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = day.label,
                            fontSize = 11.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) apple.labelPrimary else apple.labelTertiary,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}
