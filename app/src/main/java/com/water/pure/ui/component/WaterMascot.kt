package com.water.pure.ui.component

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import com.water.pure.ui.theme.LocalGlassColors

/**
 * 登录吉祥物：水滴「小滴」。
 *
 * 设计参考哔哩哔哩登录页的 2233 娘彩蛋：
 * - 平时睁着眼睛，并随输入内容左右张望
 * - **输入密码/验证码时自觉捂住眼睛**（隐私保护的隐喻）
 * - 登录成功时开心地笑
 *
 * 状态机：
 * - [MascotState.Idle]：待机，眨眼
 * - [MascotState.Watching]：输入手机号，眼睛跟随输入长度左右移动
 * - [MascotState.Covering]：输入验证码，抬手捂眼
 * - [MascotState.Happy]：登录成功，眯眼笑
 */
enum class MascotState { Idle, Watching, Covering, Happy }

@Composable
fun WaterMascot(
    state: MascotState,
    modifier: Modifier = Modifier,
    /** 0f-1f，眼睛水平偏移（输入进度） */
    lookProgress: Float = 0f,
) {
    val glass = LocalGlassColors.current

    // 手臂抬起程度：0 放下 / 1 完全捂住
    val coverAmount by animateFloatAsState(
        targetValue = if (state == MascotState.Covering) 1f else 0f,
        animationSpec = tween(320),
        label = "cover",
    )

    // 眼睛水平位置
    val eyeOffset by animateFloatAsState(
        targetValue = when (state) {
            MascotState.Watching -> (lookProgress - 0.5f) * 2f
            MascotState.Happy -> 0f
            else -> 0f
        },
        animationSpec = tween(220),
        label = "eyeOffset",
    )

    // 身体轻微呼吸缩放
    val breathe by animateFloatAsState(
        targetValue = if (state == MascotState.Happy) 1.06f else 1f,
        animationSpec = tween(300),
        label = "breathe",
    )

    Box(modifier = modifier.size(120.dp), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.size(120.dp)) {
            val w = size.width
            val h = size.height
            val cx = w / 2

            // 水滴身体：下部圆 + 上部尖
            val bodyPath = Path().apply {
                val radius = w * 0.36f * breathe
                val cy = h * 0.60f
                moveTo(cx, h * 0.12f)
                cubicTo(
                    cx + radius * 0.2f, h * 0.26f,
                    cx + radius * 1.15f, cy - radius * 0.55f,
                    cx + radius, cy,
                )
                cubicTo(
                    cx + radius, cy + radius * 0.55f,
                    cx + radius * 0.55f, cy + radius,
                    cx, cy + radius,
                )
                cubicTo(
                    cx - radius * 0.55f, cy + radius,
                    cx - radius, cy + radius * 0.55f,
                    cx - radius, cy,
                )
                cubicTo(
                    cx - radius * 1.15f, cy - radius * 0.55f,
                    cx - radius * 0.2f, h * 0.26f,
                    cx, h * 0.12f,
                )
                close()
            }

            // 渐变填充
            drawPath(
                path = bodyPath,
                brush = Brush.linearGradient(
                    colors = listOf(glass.waveStart, glass.waveEnd),
                    start = Offset(0f, 0f),
                    end = Offset(w, h),
                ),
            )

            // 顶部高光（玻璃感）
            drawCircle(
                color = Color.White.copy(alpha = 0.28f),
                radius = w * 0.09f,
                center = Offset(cx - w * 0.14f, h * 0.40f),
            )

            val eyeY = h * 0.58f
            val eyeSpacing = w * 0.13f
            val eyeShift = eyeOffset * w * 0.035f

            if (state == MascotState.Happy) {
                // 开心：眯眼弧线
                drawArc(
                    color = Color.White,
                    startAngle = 200f,
                    sweepAngle = 140f,
                    useCenter = false,
                    topLeft = Offset(cx - eyeSpacing - w * 0.045f, eyeY - w * 0.03f),
                    size = Size(w * 0.09f, w * 0.09f),
                    style = Stroke(width = w * 0.022f, cap = androidx.compose.ui.graphics.StrokeCap.Round),
                )
                drawArc(
                    color = Color.White,
                    startAngle = 200f,
                    sweepAngle = 140f,
                    useCenter = false,
                    topLeft = Offset(cx + eyeSpacing - w * 0.045f, eyeY - w * 0.03f),
                    size = Size(w * 0.09f, w * 0.09f),
                    style = Stroke(width = w * 0.022f, cap = androidx.compose.ui.graphics.StrokeCap.Round),
                )
            } else {
                // 睁眼：眼白 + 瞳孔
                listOf(-1f, 1f).forEach { side ->
                    val ex = cx + side * eyeSpacing
                    drawOval(
                        color = Color.White,
                        topLeft = Offset(ex - w * 0.05f, eyeY - w * 0.062f),
                        size = Size(w * 0.10f, w * 0.124f),
                    )
                    drawCircle(
                        color = Color(0xFF0E3B52),
                        radius = w * 0.026f,
                        center = Offset(ex + eyeShift, eyeY + w * 0.008f),
                    )
                }
            }

            // 嘴巴
            val mouthY = h * 0.70f
            if (state == MascotState.Happy) {
                drawArc(
                    color = Color.White,
                    startAngle = 20f,
                    sweepAngle = 140f,
                    useCenter = false,
                    topLeft = Offset(cx - w * 0.06f, mouthY - w * 0.07f),
                    size = Size(w * 0.12f, w * 0.12f),
                    style = Stroke(width = w * 0.02f, cap = androidx.compose.ui.graphics.StrokeCap.Round),
                )
            } else {
                drawArc(
                    color = Color.White.copy(alpha = 0.9f),
                    startAngle = 20f,
                    sweepAngle = 140f,
                    useCenter = false,
                    topLeft = Offset(cx - w * 0.04f, mouthY - w * 0.045f),
                    size = Size(w * 0.08f, w * 0.08f),
                    style = Stroke(width = w * 0.018f, cap = androidx.compose.ui.graphics.StrokeCap.Round),
                )
            }

            // 捂眼的手臂：从身体两侧抬起
            if (coverAmount > 0.01f) {
                val armColor = glass.waveEnd
                val armLength = w * 0.30f
                // 左手
                drawArm(
                    startX = cx - w * 0.30f,
                    startY = h * 0.74f,
                    endX = cx - eyeSpacing * 0.9f,
                    endY = eyeY,
                    progress = coverAmount,
                    length = armLength,
                    color = armColor,
                    thickness = w * 0.075f,
                )
                // 右手
                drawArm(
                    startX = cx + w * 0.30f,
                    startY = h * 0.74f,
                    endX = cx + eyeSpacing * 0.9f,
                    endY = eyeY,
                    progress = coverAmount,
                    length = armLength,
                    color = armColor,
                    thickness = w * 0.075f,
                )
            }
        }
    }
}

/** 绘制手臂：随 progress 从身体两侧抬起遮住眼睛 */
private fun DrawScope.drawArm(
    startX: Float,
    startY: Float,
    endX: Float,
    endY: Float,
    progress: Float,
    length: Float,
    color: Color,
    thickness: Float,
) {
    // 起点固定在身体侧，终点从身体外侧移动到眼睛
    val restX = startX
    val restY = startY + length * 0.3f
    val curX = restX + (endX - restX) * progress
    val curY = restY + (endY - restY) * progress

    drawLine(
        color = color,
        start = Offset(startX, startY),
        end = Offset(curX, curY),
        strokeWidth = thickness,
        cap = androidx.compose.ui.graphics.StrokeCap.Round,
    )
    // 手掌
    drawCircle(
        color = color,
        radius = thickness * 0.85f,
        center = Offset(curX, curY),
    )
}
