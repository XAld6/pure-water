package com.water.pure.ui.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.WarningAmber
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.water.pure.data.PourStep
import com.water.pure.ui.PouringState
import com.water.pure.ui.designsystem.AppleCard
import com.water.pure.ui.designsystem.AppleDivider
import com.water.pure.ui.designsystem.AppleKeyValueRow
import com.water.pure.ui.designsystem.ApplePrimaryButton
import com.water.pure.ui.designsystem.AppleStatusPill
import com.water.pure.ui.designsystem.OpticalWaterEmblem
import com.water.pure.ui.theme.LocalAppleColors
import com.water.pure.ui.theme.tabular
import com.water.pure.util.DurationFormat
import java.util.Locale

/**
 * 接水进行中实时活动面板（Apple Live Activity 风格）。
 *
 * - 保持屏幕常亮，防止息屏挂起轮询；
 * - 光学水波球 + 超大等宽计时数字 + 真实四阶段节点（绝不伪造百分比进度）；
 * - 弱证据提示 + 90 秒自动结算倒计时 + 结算阶段锁止取消。
 */
@Composable
fun PouringPanel(
    state: PouringState,
    onCancel: () -> Unit,
    onConfirmStopped: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val apple = LocalAppleColors.current
    val view = LocalView.current
    val canCancel = state.step != PourStep.Settling &&
        state.step != PourStep.LoadingDetail &&
        state.step != PourStep.Done

    DisposableEffect(view) {
        val previous = view.keepScreenOn
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = previous }
    }

    val shape = RoundedCornerShape(26.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = if (apple.isDark) 6.dp else 14.dp,
                shape = shape,
                ambientColor = apple.walletEnd.copy(alpha = 0.25f),
                spotColor = apple.walletEnd.copy(alpha = 0.25f),
            )
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(apple.walletStart, apple.walletMid, apple.walletEnd),
                ),
            )
            .border(
                width = 0.8.dp,
                color = Color.White.copy(alpha = 0.16f),
                shape = shape,
            ),
    ) {
        Column(modifier = Modifier.padding(22.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f),
                ) {
                    OpticalWaterEmblem(size = 46.dp, animated = state.step != PourStep.Done)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            text = state.deviceName,
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.height(2.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (state.step != PourStep.Done) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(12.dp),
                                    strokeWidth = 1.8.dp,
                                    color = apple.aqua,
                                )
                                Spacer(Modifier.width(6.dp))
                            }
                            Text(
                                text = state.step.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White.copy(alpha = 0.82f),
                            )
                        }
                    }
                }
                if (canCancel) {
                    TextButton(onClick = onCancel, enabled = !state.cancelling) {
                        Icon(
                            imageVector = Icons.Rounded.Stop,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = Color.White.copy(alpha = 0.85f),
                        )
                        Spacer(Modifier.width(3.dp))
                        Text(
                            text = if (state.cancelling) "停止中" else "停止等待",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.88f),
                        )
                    }
                }
            }

            Spacer(Modifier.height(22.dp))

            // 大号等宽计时器
            Text(
                text = DurationFormat.formatDuration(state.elapsedSeconds),
                style = MaterialTheme.typography.displayLarge.tabular(),
                color = Color.White,
            )
            Text(
                text = "已接水时长",
                style = MaterialTheme.typography.labelMedium,
                color = Color.White.copy(alpha = 0.68f),
            )

            Spacer(Modifier.height(20.dp))

            // 四阶段横排指示器
            HorizontalStages(current = state.step)

            AnimatedVisibility(
                visible = state.step == PourStep.Running,
                enter = fadeIn(),
                exit = fadeOut(),
            ) {
                Text(
                    text = "请在机旁确认出水并保持页面打开；「停止等待」仅结束手机端轮询，不会关闭设备。",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.74f),
                    modifier = Modifier.padding(top = 14.dp),
                )
            }

            if (state.step == PourStep.ConfirmStopped) {
                Spacer(Modifier.height(16.dp))
                if (state.weakEvidence) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.White.copy(alpha = 0.14f))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = Color(0xFFFFD60A),
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "未取得本笔订单标识（仅凭设备已停水判断），请先在机旁确认已停水再结算。",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White,
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                }

                ApplePrimaryButton(
                    text = "已停水，继续结算",
                    onClick = onConfirmStopped,
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = Color.White,
                    contentColor = apple.walletStart,
                    height = 50.dp,
                    cornerRadius = 15.dp,
                )
                Spacer(Modifier.height(8.dp))
                val secondsLeft = state.confirmSecondsLeft ?: 90
                Text(
                    text = "若 ${secondsLeft}s 内未确认将自动继续结算（金额以服务端计量为准）",
                    style = MaterialTheme.typography.bodySmall.tabular(),
                    color = Color.White.copy(alpha = 0.76f),
                )
            }
        }
    }
}

@Composable
private fun HorizontalStages(current: PourStep) {
    val stages = listOf(
        "启动" to listOf(PourStep.FetchingSku, PourStep.FetchingImei, PourStep.CheckingRisk, PourStep.Unlocking),
        "接水" to listOf(PourStep.Running),
        "确认" to listOf(PourStep.ConfirmStopped),
        "结算" to listOf(PourStep.Settling, PourStep.LoadingDetail, PourStep.Done),
    )
    val currentIndex = stages.indexOfFirst { it.second.contains(current) }.coerceAtLeast(0)

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        stages.forEachIndexed { index, (label, _) ->
            val done = index < currentIndex || current == PourStep.Done
            val active = index == currentIndex && current != PourStep.Done
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.Start,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                done -> Color(0xFF64D2FF)
                                active -> Color.White
                                else -> Color.White.copy(alpha = 0.22f)
                            },
                        ),
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = if (done || active) 1f else 0.50f),
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                )
            }
        }
    }
}

/** 接水完成电子收据卡（Apple Wallet 凭证风格） */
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
    val apple = LocalAppleColors.current

    AppleCard(modifier = modifier, cornerRadius = 24.dp) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = apple.green,
                        modifier = Modifier.size(22.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "接水完成",
                            style = MaterialTheme.typography.titleMedium,
                            color = apple.labelPrimary,
                        )
                        Text(
                            text = deviceName,
                            style = MaterialTheme.typography.bodySmall,
                            color = apple.labelSecondary,
                        )
                    }
                }
                if (showLiters && liters != null) {
                    AppleStatusPill(
                        text = "约 %.2f L".format(Locale.ROOT, liters),
                        tint = apple.aqua,
                    )
                }
            }

            Spacer(Modifier.height(16.dp))

            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = "¥",
                    style = MaterialTheme.typography.titleLarge,
                    color = apple.labelPrimary,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = paid ?: "待确认",
                    style = MaterialTheme.typography.displayMedium.tabular(),
                    color = apple.labelPrimary,
                )
            }

            Spacer(Modifier.height(14.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(apple.cardSecondary),
            ) {
                AppleKeyValueRow("接水时长", DurationFormat.formatDuration(durationSeconds))
                if (originPrice != "-") {
                    AppleDivider()
                    AppleKeyValueRow("订单原价", "¥$originPrice")
                }
                if (ticketCost != "-") {
                    AppleDivider()
                    AppleKeyValueRow("小票抵扣", "-¥$ticketCost", valueColor = apple.green)
                }
                if (integralCost != "-") {
                    AppleDivider()
                    AppleKeyValueRow("积分抵扣", "-¥$integralCost", valueColor = apple.green)
                }
            }

            Spacer(Modifier.height(16.dp))

            ApplePrimaryButton(
                text = "完成",
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
                height = 46.dp,
            )
        }
    }
}
