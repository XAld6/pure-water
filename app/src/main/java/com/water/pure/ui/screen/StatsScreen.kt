package com.water.pure.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.water.pure.data.OrderRecord
import com.water.pure.data.Stats
import com.water.pure.ui.UiState
import com.water.pure.ui.component.EmptyState
import com.water.pure.ui.component.StatCard
import com.water.pure.ui.theme.LocalGlassColors
import com.water.pure.util.DateFormats
import com.water.pure.util.DurationFormat
import java.util.Locale

/**
 * 统计页：回答用户真正关心的问题——「我花了多少钱」。
 *
 * 设计依据（真实用户原话）：
 * 「我想看到每次我的使用了多少钱的水，而不是账户余额」
 * 因此本页以「花费」为第一视觉层级，余额不作为核心指标。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatsScreen(
    state: UiState,
    onRangeChange: (Stats.Range) -> Unit,
    onSync: () -> Unit,
    onOpenOrder: (OrderRecord) -> Unit,
    onGoLogin: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val glass = LocalGlassColors.current
    val summary = state.statsSummary

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text("消费统计", style = MaterialTheme.typography.titleLarge) },
                actions = {
                    IconButton(onClick = onSync, enabled = state.loggedIn && !state.syncingOrders) {
                        Icon(Icons.Outlined.CloudSync, contentDescription = "同步服务端记录")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                ),
            )
        },
    ) { padding ->
        if (state.authChecking) {
            Box(modifier = Modifier.fillMaxSize().padding(padding))
            return@Scaffold
        }
        if (!state.loggedIn) {
            Box(modifier = Modifier.fillMaxSize().padding(padding)) {
                EmptyState(
                    title = "登录后查看统计",
                    description = "所有记录只保存在你的手机本地，不会上传到任何服务器。",
                    icon = Icons.Outlined.BarChart,
                    actionLabel = "去登录",
                    onAction = onGoLogin,
                )
            }
            return@Scaffold
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 时间范围筛选
            item(key = "range") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Stats.Range.entries.forEach { range ->
                        FilterChip(
                            selected = state.statsRange == range,
                            onClick = { onRangeChange(range) },
                            label = { Text(range.label) },
                            shape = RoundedCornerShape(12.dp),
                        )
                    }
                }
            }

            // 核心指标：总花费
            item(key = "total") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                    ),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                ) {
                    Column(modifier = Modifier.padding(24.dp)) {
                        Text(
                            text = "${state.statsRange.label}已知实付 · ${summary?.knownPrices ?: 0}/${summary?.count ?: 0} 笔有金额",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(
                                text = "¥",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(bottom = 6.dp),
                            )
                            Spacer(Modifier.size(4.dp))
                            Text(
                                text = if (summary != null && summary.count > 0 && summary.knownPrices == 0) "待确认"
                                    else "%.2f".format(Locale.ROOT, summary?.totalYuan ?: 0.0),
                                style = MaterialTheme.typography.displaySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = if ((summary?.knownPrices ?: 0) > 0) "有金额订单均值 ¥%.2f".format(Locale.ROOT, summary?.avgYuan ?: 0.0)
                                else "暂无可计算的实付金额",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                        )
                    }
                }
            }

            // 次要指标
            item(key = "metrics") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    StatCard(
                        label = "已记录时长",
                        value = DurationFormat.formatDuration(summary?.totalSeconds ?: 0L),
                        modifier = Modifier.weight(1f),
                    )
                    if (state.showWaterEstimate && summary?.totalLiters != null) {
                        StatCard(
                            label = if (summary.litersKnown < summary.count) {
                                "估算水量（${summary.litersKnown}/${summary.count} 笔）"
                            } else {
                                "估算总水量"
                            },
                            value = "%.1f".format(Locale.ROOT, summary.totalLiters),
                            unit = "升",
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        StatCard(
                            label = "单次最高",
                            value = if ((summary?.knownPrices ?: 0) > 0) "¥%.2f".format(Locale.ROOT, summary?.maxYuan ?: 0.0) else "—",
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            // 时间未知的记录说明（只在「全部」范围可能出现）
            if ((summary?.timeUnknown ?: 0) > 0) {
                item(key = "unknown_time") {
                    Text(
                        text = "有 ${summary?.timeUnknown} 条记录的服务端时间无法解析，已保留在「全部」里；" +
                            "它们不会计入今日/本月/本年。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // 近 7 天趋势
            if (state.weekTrend.any { it.count > 0 }) {
                item(key = "trend") {
                    TrendCard(days = state.weekTrend)
                }
            }

            // 设备分布
            if (state.deviceStats.isNotEmpty()) {
                item(key = "device_header") {
                    Text(
                        text = "设备分布",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                items(state.deviceStats.take(5), key = { "device_${it.deviceKey}" }) { stat ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        ),
                        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stat.deviceName,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "${stat.count} 次 · ${DurationFormat.formatDuration(stat.totalSeconds)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text(
                                text = "¥%.2f".format(Locale.ROOT, stat.totalYuan),
                                style = MaterialTheme.typography.titleMedium,
                                color = glass.money,
                            )
                        }
                    }
                }
            }

            // 订单明细
            if (state.rangeOrders.isNotEmpty()) {
                item(key = "orders_header") {
                    Text(
                        text = "${state.statsRange.label}接水明细",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                items(state.rangeOrders, key = { "order_${it.orderNo}" }) { order ->
                    OrderRow(order = order, onClick = { onOpenOrder(order) })
                }
            } else {
                item(key = "no_orders") {
                    EmptyState(
                        title = "这个时段没有接水记录",
                        description = "可切换到「全部」，或点右上角同步最近订单。",
                        icon = Icons.Outlined.WaterDrop,
                    )
                }
            }
        }
    }
}

/** 近 7 天消费趋势（简洁柱状图） */
@Composable
private fun TrendCard(days: List<Stats.DayStat>) {
    val maxYuan = days.maxOfOrNull { it.totalYuan }?.takeIf { it > 0 } ?: 1.0

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "近 7 天",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(16.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(116.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.Bottom,
            ) {
                days.forEach { day ->
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.weight(1f).clearAndSetSemantics {
                            contentDescription = "${day.label}，${day.count} 次，已知实付 %.2f 元".format(Locale.ROOT, day.totalYuan)
                        },
                    ) {
                        if (day.count > 0) {
                            Text(
                                text = if (day.totalYuan > 0) "%.2f".format(Locale.ROOT, day.totalYuan)
                                else "${day.count}次",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                            Spacer(Modifier.height(4.dp))
                        }
                        val fraction = (day.totalYuan / maxYuan).toFloat().coerceIn(0.06f, 1f)
                        Box(
                            modifier = Modifier
                                .width(20.dp)
                                .height((68 * fraction).dp)
                                .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                                .background(
                                    if (day.count > 0) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outlineVariant,
                                ),
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = day.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

/** 订单行 */
@Composable
private fun OrderRow(order: OrderRecord, onClick: () -> Unit) {
    val glass = LocalGlassColors.current

    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = order.goodsName,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = if (order.timeUnknown) {
                        // 服务端时间解析失败的记录不谎报时间，只保留时长
                        if (order.durationSeconds > 0) "时间未知 · ${DurationFormat.formatDuration(order.durationSeconds)}"
                        else "时间未知"
                    } else {
                        DateFormats.formatMonthDayTime(order.completedAt) +
                            if (order.durationSeconds > 0) " · ${DurationFormat.formatDuration(order.durationSeconds)}" else ""
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = order.paidYuan?.let { "¥%.2f".format(Locale.ROOT, it) } ?: "-",
                style = MaterialTheme.typography.titleMedium,
                color = glass.money,
            )
        }
    }
}
