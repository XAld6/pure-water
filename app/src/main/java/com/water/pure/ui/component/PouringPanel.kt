package com.water.pure.ui.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.water.pure.data.PourStep
import com.water.pure.ui.PouringState
import com.water.pure.ui.theme.LocalGlassColors
import com.water.pure.util.DurationFormat
import java.util.Locale

/**
 * 接水进行中面板。
 *
 * 关键体验设计：
 * - 大号正计时数字，用户余光即可确认「还在出水」；
 * - **真实的阶段指示**：早期版本用一条按步骤插值的进度条，
 *   看起来像「进度 70%」，实际上只是把 7 个技术步骤映射成百分比 —— 用户会误以为
 *   接水完成度是 70%。现在改为「阶段清单 + 进行中转圈」，不伪造进度；
 * - 提供「停止等待」逃生出口，避免用户被困在无法退出的等待中。
 */
@Composable
fun PouringPanel(
    state: PouringState,
    onCancel: () -> Unit,
    onConfirmStopped: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val glass = LocalGlassColors.current
    val view = LocalView.current
    val canCancel = state.step != PourStep.Settling &&
        state.step != PourStep.LoadingDetail &&
        state.step != PourStep.Done

    // 接水期间保持屏幕常亮，避免息屏后轮询被国产 ROM 挂起或错过停水确认
    DisposableEffect(view) {
        val previous = view.keepScreenOn
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = previous }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(Brush.linearGradient(listOf(glass.heroStart, glass.heroEnd))),
    ) {
        Column(modifier = Modifier.padding(24.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Outlined.WaterDrop,
                    contentDescription = null,
                    tint = glass.onHero.copy(alpha = 0.9f),
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.size(8.dp))
                Text(
                    text = state.deviceName,
                    style = MaterialTheme.typography.titleMedium,
                    color = glass.onHero,
                )
            }

            Spacer(Modifier.height(20.dp))

            Text(
                text = DurationFormat.formatDuration(state.elapsedSeconds),
                style = MaterialTheme.typography.displaySmall,
                color = glass.onHero,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "已接水时长",
                style = MaterialTheme.typography.bodySmall,
                color = glass.onHero.copy(alpha = 0.8f),
            )

            Spacer(Modifier.height(20.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (state.step != PourStep.Done) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = glass.onHero,
                    )
                    Spacer(Modifier.size(10.dp))
                }
                Text(
                    text = state.step.label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = glass.onHero,
                )
            }

            Spacer(Modifier.height(16.dp))

            StageList(current = state.step, onHero = glass.onHero)

            AnimatedVisibility(
                visible = state.step == PourStep.Running,
                enter = fadeIn(),
                exit = fadeOut(),
            ) {
                Column {
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = "请在机旁确认出水，保持本页打开直到结算完成。停止等待只会结束手机上的查询。",
                        style = MaterialTheme.typography.bodySmall,
                        color = glass.onHero.copy(alpha = 0.85f),
                    )
                }
            }

            Spacer(Modifier.height(20.dp))

            if (state.step == PourStep.ConfirmStopped) {
                if (state.weakEvidence) {
                    Text(
                        text = "未取得本笔订单标识（仅根据设备已停水判断），请先在机旁确认已停水再结算。",
                        style = MaterialTheme.typography.bodySmall,
                        color = glass.onHero,
                        fontWeight = FontWeight.Medium,
                    )
                    Spacer(Modifier.height(10.dp))
                }
                Button(
                    onClick = onConfirmStopped,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = glass.onHero,
                        contentColor = glass.heroEnd,
                    ),
                ) {
                    Text("已停水，继续结算", fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.height(8.dp))
                val secondsLeft = state.confirmSecondsLeft ?: 90
                Text(
                    text = "若 ${secondsLeft} 秒内没有确认，将自动继续结算（金额以服务端计量为准）。",
                    style = MaterialTheme.typography.bodySmall,
                    color = glass.onHero.copy(alpha = 0.8f),
                )
                Spacer(Modifier.height(8.dp))
            }

            if (canCancel) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(onClick = onCancel, enabled = !state.cancelling) {
                        Icon(
                            imageVector = Icons.Filled.Stop,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = glass.onHero,
                        )
                        Spacer(Modifier.size(4.dp))
                        Text(if (state.cancelling) "正在停止…" else "停止等待", color = glass.onHero)
                    }
                }
            }
        }
    }
}

/** 阶段清单：把技术步骤压成用户能理解的四步 */
@Composable
private fun StageList(current: PourStep, onHero: Color) {
    val stages = listOf(
        "启动设备" to listOf(
            PourStep.FetchingSku,
            PourStep.FetchingImei,
            PourStep.CheckingRisk,
            PourStep.Unlocking,
        ),
        "接水中" to listOf(PourStep.Running),
        "确认停水" to listOf(PourStep.ConfirmStopped),
        "结算账单" to listOf(PourStep.Settling, PourStep.LoadingDetail, PourStep.Done),
    )
    val currentIndex = stages.indexOfFirst { it.second.contains(current) }.coerceAtLeast(0)

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        stages.forEachIndexed { index, (label, _) ->
            val done = index < currentIndex || current == PourStep.Done
            val active = index == currentIndex && current != PourStep.Done
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (done) Icons.Filled.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                    contentDescription = null,
                    tint = onHero.copy(alpha = if (done || active) 1f else 0.45f),
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.size(8.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodySmall,
                    color = onHero.copy(alpha = if (done || active) 1f else 0.6f),
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                )
            }
        }
    }
}

/** 接水完成结果面板 */
@Composable
fun ResultPanel(
    deviceName: String,
    paid: String?,
    ticketCost: String,
    originPrice: String,
    integralCost: String,
    durationSeconds: Long,
    liters: Double?,
    showLiters: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val glass = LocalGlassColors.current

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(modifier = Modifier.padding(24.dp)) {
            Text(
                text = "接水完成",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = deviceName,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.height(20.dp))

            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = "¥",
                    style = MaterialTheme.typography.titleMedium,
                    color = glass.money,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
                Spacer(Modifier.size(4.dp))
                Text(
                    text = paid ?: "待确认",
                    style = MaterialTheme.typography.displaySmall,
                    color = glass.money,
                    fontWeight = FontWeight.Bold,
                )
            }

            Spacer(Modifier.height(16.dp))

            if (ticketCost != "-") DataRow("小票抵扣", "¥$ticketCost")
            DataRow("接水时长", DurationFormat.formatDuration(durationSeconds))
            if (showLiters && liters != null) {
                DataRow("估算水量", "约 %.2f 升".format(Locale.ROOT, liters))
            }
            if (originPrice != "-") {
                DataRow("订单原价", "¥$originPrice")
            }
            if (integralCost != "-") {
                DataRow("积分抵扣", "¥$integralCost")
            }

            Spacer(Modifier.height(20.dp))

            Button(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                ),
            ) {
                Text("知道了")
            }
        }
    }
}
