package com.water.pure.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.water.pure.data.OrderRecord
import com.water.pure.data.SettingsStore
import com.water.pure.data.Stats
import com.water.pure.ui.UiState
import com.water.pure.ui.designsystem.AppleCard
import com.water.pure.ui.designsystem.AppleCircleIconButton
import com.water.pure.ui.designsystem.AppleDivider
import com.water.pure.ui.designsystem.AppleEmptyState
import com.water.pure.ui.designsystem.AppleInsetGroup
import com.water.pure.ui.designsystem.AppleLargeHeader
import com.water.pure.ui.designsystem.AppleSectionHeader
import com.water.pure.ui.designsystem.AppleSegmentedControl
import com.water.pure.ui.designsystem.AppleStatusPill
import com.water.pure.ui.designsystem.InteractiveAppleBarChart
import com.water.pure.ui.theme.LocalAppleColors
import com.water.pure.ui.theme.tabular
import com.water.pure.util.DateFormats
import com.water.pure.util.DurationFormat
import java.util.Locale

/**
 * 统计页：Apple Health + Apple Card 风格消费与饮水洞察。
 *
 * - iOS 弹簧滑动分段控制器（今日 / 近7天 / 本月 / 本年 / 全部）
 * - 纯白/炭黑高对比核心消费卡 + 环比提示 + 三列精准指标
 * - Apple Health 可交互 7 天柱状图（点击查单日详情，支持消费/水量切换）
 * - 点击设备分布直接联动筛选账单 + iOS 搜索框 + 一键分享/导出
 */
@Composable
fun StatsScreen(
    state: UiState,
    onRangeChange: (Stats.Range) -> Unit,
    onSync: () -> Unit,
    onShareSummary: () -> Unit,
    onSearchChange: (String) -> Unit,
    onSelectDeviceFilter: (String?) -> Unit,
    onOpenOrder: (OrderRecord) -> Unit,
    onGoLogin: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val apple = LocalAppleColors.current
    val summary = state.statsSummary
    val aliasByKey = remember(state.devices) {
        state.devices.filter { it.key.isNotBlank() }.associate { it.key to it.displayName }
    }

    // 7 天图默认选中最近有记录的一天（若都没有则选今天）
    val defaultSelectedDay = remember(state.weekTrend) {
        val lastActive = state.weekTrend.indexOfLast { it.count > 0 }
        if (lastActive >= 0) lastActive else (state.weekTrend.lastIndex).coerceAtLeast(0)
    }
    var selectedDayIndex by remember(defaultSelectedDay) { mutableIntStateOf(defaultSelectedDay) }
    var chartLitersMode by remember { mutableStateOf(false) }

    if (state.authChecking) {
        Box(modifier = modifier.fillMaxSize().background(apple.canvas))
        return
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(apple.canvas),
        contentPadding = PaddingValues(bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "header") {
            AppleLargeHeader(
                title = "统计",
                eyebrow = "消费与饮水洞察",
                actions = {
                    if (state.loggedIn) {
                        if (state.rangeOrders.isNotEmpty()) {
                            AppleCircleIconButton(
                                icon = Icons.Rounded.Share,
                                contentDescription = "分享消费简报",
                                onClick = onShareSummary,
                            )
                        }
                        AppleCircleIconButton(
                            icon = Icons.Rounded.CloudSync,
                            contentDescription = "同步服务端记录",
                            onClick = onSync,
                            enabled = !state.syncingOrders,
                            tint = apple.accent,
                        )
                    }
                },
            )
        }

        if (!state.loggedIn) {
            item(key = "logged_out") {
                AppleCard(modifier = Modifier.padding(horizontal = 20.dp)) {
                    AppleEmptyState(
                        title = "登录后查看消费与饮水统计",
                        description = "所有统计都在你的手机本地完成，记录不会上传至任何第三方服务器。",
                        icon = Icons.Rounded.BarChart,
                        actionLabel = "前往登录",
                        onAction = onGoLogin,
                    )
                }
            }
            return@LazyColumn
        }

        // 1. iOS 滑动分段控制器
        item(key = "range_segment") {
            AppleSegmentedControl(
                items = Stats.Range.entries,
                selected = state.statsRange,
                label = { it.label },
                onSelect = onRangeChange,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
        }

        // 2. Apple Card 风格核心消费汇总卡
        item(key = "summary_card") {
            val delta = if (state.statsRange == Stats.Range.MONTH) state.habitSummary?.monthDeltaYuan else null
            AppleCard(modifier = Modifier.padding(horizontal = 20.dp), cornerRadius = 24.dp) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "${state.statsRange.label}实付 · ${summary?.knownPrices ?: 0}/${summary?.count ?: 0} 笔",
                            style = MaterialTheme.typography.labelMedium.tabular(),
                            color = apple.labelSecondary,
                        )
                        if (delta != null && kotlin.math.abs(delta) >= 0.01) {
                            val saved = delta < 0
                            AppleStatusPill(
                                text = if (saved) "较上月省 ¥%.2f".format(Locale.ROOT, -delta)
                                else "较上月多 ¥%.2f".format(Locale.ROOT, delta),
                                tint = if (saved) apple.green else apple.orange,
                            )
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            text = "¥",
                            style = MaterialTheme.typography.headlineSmall,
                            color = apple.labelPrimary,
                            modifier = Modifier.padding(bottom = 6.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (summary != null && summary.count > 0 && summary.knownPrices == 0) "待确认"
                            else "%.2f".format(Locale.ROOT, summary?.totalYuan ?: 0.0),
                            style = MaterialTheme.typography.displayLarge.tabular(),
                            color = apple.labelPrimary,
                        )
                    }

                    Spacer(Modifier.height(18.dp))

                    // 三列简洁指标栏
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(apple.cardSecondary)
                            .padding(vertical = 12.dp, horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        MetricTile(
                            label = "单次均值",
                            value = if ((summary?.knownPrices ?: 0) > 0) {
                                "¥%.2f".format(Locale.ROOT, summary?.avgYuan ?: 0.0)
                            } else "—",
                            modifier = Modifier.weight(1f),
                        )
                        Box(Modifier.width(0.5.dp).height(28.dp).background(apple.separator))
                        if (state.showWaterEstimate && summary?.totalLiters != null) {
                            MetricTile(
                                label = if (summary.litersKnown < summary.count) {
                                    "估量(${summary.litersKnown}笔)"
                                } else "估算水量",
                                value = "%.1f L".format(Locale.ROOT, summary.totalLiters),
                                valueColor = apple.aqua,
                                modifier = Modifier.weight(1f),
                            )
                        } else {
                            MetricTile(
                                label = "单次最高",
                                value = if ((summary?.knownPrices ?: 0) > 0) {
                                    "¥%.2f".format(Locale.ROOT, summary?.maxYuan ?: 0.0)
                                } else "—",
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Box(Modifier.width(0.5.dp).height(28.dp).background(apple.separator))
                        MetricTile(
                            label = "累计时长",
                            value = DurationFormat.formatDuration(summary?.totalSeconds ?: 0L),
                            modifier = Modifier.weight(1f),
                        )
                    }

                    if ((summary?.timeUnknown ?: 0) > 0) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "有 ${summary?.timeUnknown} 条服务端时间未知的记录，已保留在「全部」中且不计入日/周/月统计。",
                            style = MaterialTheme.typography.bodySmall,
                            color = apple.labelTertiary,
                        )
                    }
                }
            }
        }

        // 3. Apple Health 可交互 7 天柱状图
        if (state.weekTrend.any { it.count > 0 }) {
            item(key = "trend_chart") {
                val canShowLiters = state.showWaterEstimate && state.weekTrend.any { it.estimatedLiters > 0.0 }
                val effectiveLitersMode = chartLitersMode && canShowLiters

                AppleCard(modifier = Modifier.padding(horizontal = 20.dp), cornerRadius = 22.dp) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "近 7 天趋势",
                                style = MaterialTheme.typography.titleSmall,
                                color = apple.labelPrimary,
                            )
                            if (canShowLiters) {
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(apple.fillSecondary)
                                        .padding(2.dp),
                                ) {
                                    MiniModeTab("花费", !effectiveLitersMode) { chartLitersMode = false }
                                    MiniModeTab("水量", effectiveLitersMode) { chartLitersMode = true }
                                }
                            }
                        }

                        Spacer(Modifier.height(12.dp))

                        InteractiveAppleBarChart(
                            days = state.weekTrend,
                            selectedIndex = selectedDayIndex,
                            showLitersMode = effectiveLitersMode,
                            onSelectDay = { selectedDayIndex = it },
                        )

                        state.habitSummary?.peakPeriodLabel?.let { peak ->
                            Spacer(Modifier.height(12.dp))
                            AppleDivider(startIndent = 0.dp)
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = "高频接水时段：$peak · 点按柱条查看每日明细",
                                style = MaterialTheme.typography.bodySmall,
                                color = apple.labelSecondary,
                            )
                        }
                    }
                }
            }
        }

        // 4. 设备分布（支持点按按设备筛选明细）
        if (state.deviceStats.isNotEmpty()) {
            item(key = "device_dist_header") {
                AppleSectionHeader(
                    title = "设备分布（点按筛选明细）",
                    actionLabel = if (state.selectedDeviceFilterKey != null) "清除筛选" else null,
                    onAction = { onSelectDeviceFilter(null) },
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
            }
            item(key = "device_dist_group") {
                val maxCount = state.deviceStats.maxOfOrNull { it.count }?.coerceAtLeast(1) ?: 1
                AppleInsetGroup(modifier = Modifier.padding(horizontal = 20.dp)) {
                    val topDevices = state.deviceStats.take(6)
                    topDevices.forEachIndexed { index, stat ->
                        val isSelected = state.selectedDeviceFilterKey == stat.deviceKey
                        DeviceStatRow(
                            stat = stat,
                            fraction = (stat.count.toFloat() / maxCount.toFloat()).coerceIn(0.08f, 1f),
                            selected = isSelected,
                            onClick = { onSelectDeviceFilter(stat.deviceKey) },
                        )
                        if (index < topDevices.lastIndex) {
                            AppleDivider()
                        }
                    }
                }
            }
        }

        // 5. 账单明细 + 搜索栏
        item(key = "orders_header") {
            AppleSectionHeader(
                title = "${state.statsRange.label}接水明细（${state.filteredRangeOrders.size}）",
                modifier = Modifier.padding(horizontal = 20.dp),
            )
        }

        if (state.rangeOrders.isNotEmpty()) {
            item(key = "order_search") {
                AppleSearchBar(
                    query = state.orderSearchQuery,
                    onQueryChange = onSearchChange,
                    placeholder = "搜索设备名或订单号",
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
            }
        }

        if (state.filteredRangeOrders.isNotEmpty()) {
            item(key = "orders_list") {
                AppleInsetGroup(modifier = Modifier.padding(horizontal = 20.dp)) {
                    state.filteredRangeOrders.forEachIndexed { index, order ->
                        OrderHistoryRow(
                            order = order,
                            displayName = aliasByKey[order.deviceKey] ?: order.goodsName,
                            onClick = { onOpenOrder(order) },
                        )
                        if (index < state.filteredRangeOrders.lastIndex) {
                            AppleDivider(startIndent = 44.dp)
                        }
                    }
                }
            }
        } else {
            item(key = "no_orders") {
                AppleCard(modifier = Modifier.padding(horizontal = 20.dp)) {
                    AppleEmptyState(
                        title = if (state.orderSearchQuery.isNotBlank() || state.selectedDeviceFilterKey != null) {
                            "没有匹配的订单"
                        } else {
                            "这个时段暂无接水记录"
                        },
                        description = if (state.orderSearchQuery.isNotBlank() || state.selectedDeviceFilterKey != null) {
                            "试试清除搜索关键词或设备筛选条件。"
                        } else {
                            "可切换到「全部」，或点击右上角云同步按钮拉取历史订单。"
                        },
                        icon = Icons.Rounded.WaterDrop,
                        actionLabel = if (state.orderSearchQuery.isNotBlank() || state.selectedDeviceFilterKey != null) {
                            "重置筛选"
                        } else null,
                        onAction = {
                            onSearchChange("")
                            onSelectDeviceFilter(null)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun MetricTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: androidx.compose.ui.graphics.Color? = null,
) {
    val apple = LocalAppleColors.current
    Column(
        modifier = modifier.padding(horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.tabular(),
            color = valueColor ?: apple.labelPrimary,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = apple.labelTertiary,
            maxLines = 1,
        )
    }
}

@Composable
private fun MiniModeTab(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val apple = LocalAppleColors.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(
                if (selected) {
                    if (apple.isDark) androidx.compose.ui.graphics.Color(0xFF3A3A3C)
                    else androidx.compose.ui.graphics.Color.White
                } else androidx.compose.ui.graphics.Color.Transparent,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) apple.labelPrimary else apple.labelSecondary,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        )
    }
}

@Composable
private fun DeviceStatRow(
    stat: Stats.DeviceStat,
    fraction: Float,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val apple = LocalAppleColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (selected) apple.accent.copy(alpha = if (apple.isDark) 0.14f else 0.07f) else apple.card)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 13.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stat.deviceName,
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (selected) apple.accent else apple.labelPrimary,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "${stat.count} 次 · ${DurationFormat.formatDuration(stat.totalSeconds)}",
                    style = MaterialTheme.typography.bodySmall.tabular(),
                    color = apple.labelSecondary,
                )
            }
            Text(
                text = "¥%.2f".format(Locale.ROOT, stat.totalYuan),
                style = MaterialTheme.typography.titleMedium.tabular(),
                color = apple.labelPrimary,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Spacer(Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(CircleShape)
                .background(apple.fillSecondary),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(if (selected) apple.accent else apple.aqua),
            )
        }
    }
}

@Composable
private fun AppleSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
) {
    val apple = LocalAppleColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(42.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(apple.fillSecondary)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Rounded.Search,
            contentDescription = null,
            tint = apple.labelTertiary,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(8.dp))
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (query.isEmpty()) {
                Text(
                    text = placeholder,
                    style = MaterialTheme.typography.bodyMedium,
                    color = apple.labelTertiary,
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = apple.labelPrimary),
                cursorBrush = SolidColor(apple.accent),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (query.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(apple.labelTertiary.copy(alpha = 0.25f))
                    .clickable { onQueryChange("") },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "清除搜索",
                    tint = apple.labelSecondary,
                    modifier = Modifier.size(13.dp),
                )
            }
        }
    }
}

@Composable
private fun OrderHistoryRow(
    order: OrderRecord,
    displayName: String,
    onClick: () -> Unit,
) {
    val apple = LocalAppleColors.current
    val isHot = SettingsStore.isHotWater(order.goodsName) || SettingsStore.isHotWater(displayName)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(if (isHot) apple.orange else apple.aqua),
        )
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = displayName,
                style = MaterialTheme.typography.bodyLarge,
                color = apple.labelPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = if (order.timeUnknown) {
                    if (order.durationSeconds > 0) "时间未知 · ${DurationFormat.formatDuration(order.durationSeconds)}"
                    else "时间未知"
                } else {
                    DateFormats.formatMonthDayTime(order.completedAt) +
                        if (order.durationSeconds > 0) " · ${DurationFormat.formatDuration(order.durationSeconds)}" else ""
                },
                style = MaterialTheme.typography.bodySmall.tabular(),
                color = apple.labelSecondary,
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = order.paidYuan?.let { "¥%.2f".format(Locale.ROOT, it) } ?: "待确认",
            style = MaterialTheme.typography.titleSmall.tabular(),
            color = apple.labelPrimary,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.width(4.dp))
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = apple.labelTertiary,
            modifier = Modifier.size(18.dp),
        )
    }
}
