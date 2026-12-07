package com.water.pure.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.water.pure.data.DeviceItem
import com.water.pure.data.PourSession
import com.water.pure.data.ReleaseUpdate
import com.water.pure.data.SettingsStore
import com.water.pure.domain.HydrationInsights
import com.water.pure.ui.UiState
import com.water.pure.ui.component.PouringPanel
import com.water.pure.ui.component.ResultPanel
import com.water.pure.ui.designsystem.AppleCard
import com.water.pure.ui.designsystem.AppleCircleIconButton
import com.water.pure.ui.designsystem.AppleDivider
import com.water.pure.ui.designsystem.AppleEmptyState
import com.water.pure.ui.designsystem.AppleIconBadge
import com.water.pure.ui.designsystem.AppleInsetGroup
import com.water.pure.ui.designsystem.AppleLargeHeader
import com.water.pure.ui.designsystem.AppleLoadingState
import com.water.pure.ui.designsystem.ApplePrimaryButton
import com.water.pure.ui.designsystem.AppleSectionHeader
import com.water.pure.ui.designsystem.AppleStatusPill
import com.water.pure.ui.designsystem.AppleTonalButton
import com.water.pure.ui.designsystem.HydrationRing
import com.water.pure.ui.theme.LocalAppleColors
import com.water.pure.ui.theme.tabular
import com.water.pure.util.DateFormats
import java.util.Locale
import kotlin.math.roundToInt

/**
 * 首页：Apple Wallet + Apple Health 风格接水控制台。
 *
 * - 顶部大标题导航 + 悬浮圆形扫码/刷新按钮
 * - 深邃蓝宝石 Apple Wallet 余额卡（带智能续航预测与低余额提示）
 * - 今日饮水进度环卡片（Apple Fitness Ring 风格）
 * - 置顶主设备焦点卡 + 紧凑 iOS 分组其余设备列表
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    state: UiState,
    onRequestPour: (DeviceItem) -> Unit,
    onRefresh: () -> Unit,
    onScan: () -> Unit,
    onManageDevice: (DeviceItem) -> Unit,
    onOpenGoalSheet: () -> Unit,
    onOpenManualHydration: () -> Unit,
    onCancelPour: () -> Unit,
    onConfirmStopped: () -> Unit,
    onSettleSession: (PourSession) -> Unit,
    onCheckSession: (PourSession) -> Unit,
    onAbandonSession: (PourSession) -> Unit,
    onDismissResult: () -> Unit,
    onOpenUpdate: () -> Unit,
    onDismissUpdateBanner: () -> Unit,
    onGoLogin: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val apple = LocalAppleColors.current
    var abandonTarget by remember { mutableStateOf<PourSession?>(null) }

    abandonTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { abandonTarget = null },
            shape = RoundedCornerShape(24.dp),
            containerColor = apple.card,
            title = { Text("解除这条接水提醒？", color = apple.labelPrimary) },
            text = {
                Text(
                    buildString {
                        append("仅清除本机对「${target.deviceName}」的提醒记录，不会控制设备，也不会改变支付状态。")
                        target.orderNo?.let { append("\n\n订单号：$it（解除后将不再在此处显示）") }
                    },
                    color = apple.labelSecondary,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    abandonTarget = null
                    onAbandonSession(target)
                }) { Text("确认解除", color = apple.red, fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = {
                TextButton(onClick = { abandonTarget = null }) { Text("取消", color = apple.accent) }
            },
        )
    }

    if (state.authChecking) {
        Box(modifier = modifier.fillMaxSize().background(apple.canvas))
        return
    }

    val streak = state.todayHydration?.activeStreakDays ?: 0
    val eyebrowText = when {
        !state.loggedIn -> "纯净饮水"
        streak >= 2 -> "纯净饮水 · 连续饮水 $streak 天"
        else -> "纯净饮水"
    }

    val listContent: @Composable () -> Unit = {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(apple.canvas),
            contentPadding = PaddingValues(bottom = 112.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "header") {
                AppleLargeHeader(
                    title = "接水",
                    eyebrow = eyebrowText,
                    actions = {
                        if (state.loggedIn) {
                            AppleCircleIconButton(
                                icon = Icons.Rounded.QrCodeScanner,
                                contentDescription = "扫码接水",
                                onClick = onScan,
                                tint = apple.accent,
                            )
                            AppleCircleIconButton(
                                icon = Icons.Rounded.Refresh,
                                contentDescription = "刷新",
                                onClick = onRefresh,
                                enabled = !state.loadingDevices && !state.loadingBalance,
                            )
                        }
                    },
                )
            }

            // 0. 非阻塞软件更新横幅（不打断接水流程）
            val pendingUpdate = state.availableUpdate
            if (state.showUpdateBanner && pendingUpdate != null && state.pouring == null) {
                item(key = "update_banner") {
                    UpdateBannerCard(
                        update = pendingUpdate,
                        onOpen = onOpenUpdate,
                        onDismiss = onDismissUpdateBanner,
                        modifier = Modifier.padding(horizontal = 20.dp),
                    )
                }
            }

            // 1. Apple Wallet 蓝宝石余额卡
            val balance = state.balance
            if (state.loggedIn && balance != null) {
                item(key = "wallet_hero") {
                    WalletBalanceCard(
                        ticket = balance.ticketText,
                        points = balance.pointsText,
                        loading = state.loadingBalance,
                        updatedAt = state.balanceUpdatedAt,
                        forecast = state.balanceForecast,
                        modifier = Modifier.padding(horizontal = 20.dp),
                    )
                }
            }

            // 2. 进行中的接水实时活动面板（最高视觉优先）
            state.pouring?.let { pouring ->
                item(key = "pouring") {
                    PouringPanel(
                        state = pouring,
                        onCancel = onCancelPour,
                        onConfirmStopped = onConfirmStopped,
                        modifier = Modifier.padding(horizontal = 20.dp),
                    )
                }
            }

            // 3. 刚完成的接水电子收据
            state.lastResult?.let { result ->
                item(key = "result") {
                    ResultPanel(
                        deviceName = result.deviceName,
                        paid = result.payPrice,
                        ticketCost = result.ticketCost,
                        originPrice = result.originPrice,
                        integralCost = result.integralCost,
                        durationSeconds = result.durationSeconds,
                        liters = result.estimateLiters(state.normalPrice, state.hotPrice),
                        showLiters = state.showWaterEstimate,
                        onDismiss = onDismissResult,
                        modifier = Modifier.padding(horizontal = 20.dp),
                    )
                }
            }

            // 4. 未结算会话提醒卡
            items(state.sessions, key = { "session_${it.localId}" }) { session ->
                SessionCard(
                    session = session,
                    settling = state.settlingSessionId == session.localId,
                    checking = state.checkingSession,
                    busy = state.sessionBusy,
                    onSettle = { onSettleSession(session) },
                    onCheck = { onCheckSession(session) },
                    onAbandon = { abandonTarget = session },
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
            }

            // 5. 今日饮水进度环卡（Apple Health 风格）
            val today = state.todayHydration
            if (state.loggedIn && today != null && state.pouring == null) {
                item(key = "today_ring") {
                    TodayHydrationCard(
                        today = today,
                        showWaterEstimate = state.showWaterEstimate,
                        onOpenGoal = onOpenGoalSheet,
                        onOpenManual = onOpenManualHydration,
                        modifier = Modifier.padding(horizontal = 20.dp),
                    )
                }
            }

            // 6. 设备列表主内容
            when {
                !state.loggedIn -> item(key = "login_prompt") {
                    AppleCard(modifier = Modifier.padding(horizontal = 20.dp)) {
                        AppleEmptyState(
                            title = "先登录才能接水",
                            description = "使用手机号验证码登录，仅读取你自己的设备与余额，无广告、不追踪。",
                            icon = Icons.Rounded.WaterDrop,
                            actionLabel = "前往登录",
                            onAction = onGoLogin,
                        )
                    }
                }

                state.loadingDevices && state.devices.isEmpty() -> item(key = "loading") {
                    AppleLoadingState("正在获取饮水设备…")
                }

                state.devices.isEmpty() && state.devicesError != null -> item(key = "error") {
                    AppleCard(modifier = Modifier.padding(horizontal = 20.dp)) {
                        AppleEmptyState(
                            title = "未能加载设备",
                            description = state.devicesError,
                            icon = Icons.Rounded.ErrorOutline,
                            iconTint = apple.orange,
                            actionLabel = "重新加载",
                            onAction = onRefresh,
                        )
                    }
                }

                state.devices.isEmpty() -> item(key = "empty") {
                    AppleCard(modifier = Modifier.padding(horizontal = 20.dp)) {
                        AppleEmptyState(
                            title = "还没有常用设备",
                            description = "扫描饮水机二维码即可立即接水并保存为常用设备。",
                            icon = Icons.Rounded.QrCodeScanner,
                            actionLabel = "扫码接水",
                            onAction = onScan,
                        )
                    }
                }

                else -> {
                    val primary = state.devices.first()
                    val others = state.devices.drop(1)

                    item(key = "primary_header") {
                        AppleSectionHeader(
                            title = if (primary.key == state.defaultDeviceKey) "常用主设备" else "快速接水",
                            actionLabel = "扫码添加",
                            onAction = onScan,
                            modifier = Modifier.padding(horizontal = 20.dp),
                        )
                    }

                    item(key = "primary_device_${primary.key}") {
                        FeaturedDeviceCard(
                            device = primary,
                            isDefault = primary.key == state.defaultDeviceKey,
                            usage = state.deviceUsage[primary.key],
                            enabled = !state.sessionBusy,
                            onPour = { onRequestPour(primary) },
                            onManage = { onManageDevice(primary) },
                            modifier = Modifier.padding(horizontal = 20.dp),
                        )
                    }

                    if (others.isNotEmpty()) {
                        item(key = "others_header") {
                            AppleSectionHeader(
                                title = "其他设备（${others.size}）",
                                modifier = Modifier.padding(horizontal = 20.dp),
                            )
                        }
                        item(key = "others_group") {
                            AppleInsetGroup(modifier = Modifier.padding(horizontal = 20.dp)) {
                                others.forEachIndexed { index, device ->
                                    CompactDeviceRow(
                                        device = device,
                                        usage = state.deviceUsage[device.key],
                                        enabled = !state.sessionBusy,
                                        onPour = { onRequestPour(device) },
                                        onManage = { onManageDevice(device) },
                                    )
                                    if (index < others.lastIndex) {
                                        AppleDivider(startIndent = 66.dp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (state.loggedIn) {
        PullToRefreshBox(
            isRefreshing = state.loadingDevices || state.loadingBalance,
            onRefresh = onRefresh,
            modifier = modifier.fillMaxSize(),
        ) {
            listContent()
        }
    } else {
        Box(modifier = modifier.fillMaxSize()) {
            listContent()
        }
    }
}

/** Apple Wallet 风格蓝宝石余额卡：零廉价气泡，极致对比与续航预测 */
@Composable
private fun UpdateBannerCard(
    update: ReleaseUpdate,
    onOpen: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val apple = LocalAppleColors.current
    AppleCard(modifier = modifier, cornerRadius = 20.dp, onClick = onOpen) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppleIconBadge(icon = Icons.Rounded.SystemUpdate, tint = apple.accent, size = 34.dp)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "发现新版本 ${update.tagName}",
                    style = MaterialTheme.typography.titleSmall,
                    color = apple.labelPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(1.dp))
                Text(
                    text = "点此查看更新日志并下载新版安装包",
                    style = MaterialTheme.typography.bodySmall,
                    color = apple.labelSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            AppleTonalButton(
                text = "查看",
                onClick = onOpen,
                height = 32.dp,
                cornerRadius = 16.dp,
            )
            Spacer(Modifier.width(4.dp))
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onDismiss),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "暂时隐藏",
                    tint = apple.labelTertiary,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun WalletBalanceCard(
    ticket: String,
    points: String,
    loading: Boolean,
    updatedAt: Long?,
    forecast: HydrationInsights.BalanceForecast?,
    modifier: Modifier = Modifier,
) {
    val apple = LocalAppleColors.current
    val shape = RoundedCornerShape(26.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = if (apple.isDark) 4.dp else 12.dp,
                shape = shape,
                ambientColor = apple.walletEnd.copy(alpha = 0.24f),
                spotColor = apple.walletEnd.copy(alpha = 0.22f),
            )
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(apple.walletStart, apple.walletMid, apple.walletEnd),
                ),
            )
            .border(
                width = 0.75.dp,
                color = Color.White.copy(alpha = 0.16f),
                shape = shape,
            ),
    ) {
        Column(modifier = Modifier.padding(22.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (loading) "小票余额 · 更新中" else "小票余额",
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White.copy(alpha = 0.80f),
                )
                when {
                    forecast?.lowBalance == true -> {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(Color(0xFFFF9F0A).copy(alpha = 0.22f))
                                .padding(horizontal = 9.dp, vertical = 3.dp),
                        ) {
                            Text(
                                text = "余额偏低",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFFFFD60A),
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                    updatedAt != null -> {
                        Text(
                            text = "更新于 ${DateFormats.formatClock(updatedAt)}",
                            style = MaterialTheme.typography.labelSmall.tabular(),
                            color = Color.White.copy(alpha = 0.62f),
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = "¥",
                    style = MaterialTheme.typography.headlineSmall,
                    color = Color.White.copy(alpha = 0.90f),
                    modifier = Modifier.padding(bottom = 6.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = if (loading && ticket == "-") "···" else ticket,
                    style = MaterialTheme.typography.displayLarge.tabular(),
                    color = Color.White,
                )
            }

            Spacer(Modifier.height(16.dp))

            // 底部柔和信息条：积分 + 余额续航预测
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.White.copy(alpha = 0.10f))
                    .padding(horizontal = 13.dp, vertical = 9.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "积分 $points",
                    style = MaterialTheme.typography.labelMedium.tabular(),
                    color = Color.White.copy(alpha = 0.92f),
                )
                val forecastText = buildForecastText(forecast)
                if (forecastText != null) {
                    Text(
                        text = forecastText,
                        style = MaterialTheme.typography.labelSmall.tabular(),
                        color = Color(0xFF9EE4FF),
                    )
                }
            }
        }
    }
}

private fun buildForecastText(forecast: HydrationInsights.BalanceForecast?): String? {
    if (forecast == null) return null
    val pours = forecast.estimatedRemainingPours ?: return null
    val days = forecast.estimatedRemainingDays
    return when {
        pours == 0 -> "余额不足，建议充值"
        days != null && days > 0 -> "预计可用约 $pours 次 · $days 天"
        else -> "预计可接约 $pours 次"
    }
}

/** 今日饮水进度环卡（Apple Health / Fitness 风格） */
@Composable
private fun TodayHydrationCard(
    today: HydrationInsights.TodayHydration,
    showWaterEstimate: Boolean,
    onOpenGoal: () -> Unit,
    onOpenManual: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val apple = LocalAppleColors.current
    val percent = (today.progress * 100f).roundToInt().coerceIn(0, 100)

    AppleCard(modifier = modifier, onClick = onOpenGoal) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HydrationRing(progress = today.progress, size = 64.dp, strokeWidth = 7.dp) {
                Text(
                    text = if (showWaterEstimate && today.todayEstimatedMl != null) {
                        "$percent%"
                    } else {
                        "${today.todayCount}次"
                    },
                    style = MaterialTheme.typography.labelMedium.tabular(),
                    color = apple.labelPrimary,
                    fontWeight = FontWeight.Bold,
                )
            }

            Spacer(Modifier.width(16.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "今日饮水",
                        style = MaterialTheme.typography.labelMedium,
                        color = apple.labelSecondary,
                    )
                    if (today.goalReached && showWaterEstimate) {
                        Spacer(Modifier.width(6.dp))
                        AppleStatusPill(text = "已达标", tint = apple.green)
                    }
                }
                Spacer(Modifier.height(3.dp))
                Text(
                    text = when {
                        showWaterEstimate && today.todayEstimatedMl != null ->
                            "${today.todayEstimatedMl} / ${today.dailyGoalMl} mL"
                        today.todayCount > 0 ->
                            "今日 ${today.todayCount} 次 · ¥%.2f".format(Locale.ROOT, today.todaySpentYuan)
                        else -> "今天还没接水 · 目标 ${today.dailyGoalMl} mL"
                    },
                    style = MaterialTheme.typography.titleMedium.tabular(),
                    color = apple.labelPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = when {
                        today.todayCount > 0 ->
                            "今日实付 ¥%.2f · 共 ${today.todayCount} 次".format(Locale.ROOT, today.todaySpentYuan)
                        today.manualMl > 0 -> "今日手动记录 ${today.manualMl} mL"
                        else -> "点击调整每日目标与低余额提醒"
                    },
                    style = MaterialTheme.typography.bodySmall.tabular(),
                    color = apple.labelTertiary,
                )
            }

            // 手动补水入口：点「+」记录饮水机之外的水，不影响圆环卡片原本的点击行为
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(apple.aqua.copy(alpha = if (apple.isDark) 0.24f else 0.14f))
                    .clickable(onClick = onOpenManual),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = "手动补水",
                    tint = apple.aqua,
                    modifier = Modifier.size(20.dp),
                )
            }

            Spacer(Modifier.width(6.dp))

            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = "调整饮水目标",
                tint = apple.labelTertiary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/** 置顶主设备大卡 */
@Composable
private fun FeaturedDeviceCard(
    device: DeviceItem,
    isDefault: Boolean,
    usage: HydrationInsights.DeviceUsage?,
    enabled: Boolean,
    onPour: () -> Unit,
    onManage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val apple = LocalAppleColors.current
    val isHot = SettingsStore.isHotWater(device.displayName) ||
        SettingsStore.isHotWater(device.goodsName.orEmpty())
    val badgeTint = if (isHot) apple.orange else apple.aqua

    AppleCard(modifier = modifier, cornerRadius = 24.dp) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(badgeTint.copy(alpha = if (apple.isDark) 0.22f else 0.12f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (isHot) Icons.Rounded.LocalFireDepartment else Icons.Rounded.WaterDrop,
                        contentDescription = null,
                        tint = badgeTint,
                        modifier = Modifier.size(24.dp),
                    )
                }

                Spacer(Modifier.width(13.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = device.displayName,
                            style = MaterialTheme.typography.titleMedium,
                            color = apple.labelPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (isDefault) {
                            AppleStatusPill(text = "常用", tint = apple.accent)
                        }
                        if (device.workStatus == 2) {
                            AppleStatusPill(text = "使用中", tint = apple.green, dot = true)
                        }
                    }
                    Spacer(Modifier.height(3.dp))
                    val sub = buildDeviceSubtitle(device, usage)
                    if (sub.isNotBlank()) {
                        Text(
                            text = sub,
                            style = MaterialTheme.typography.bodySmall.tabular(),
                            color = apple.labelSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(apple.fillSecondary)
                        .clickable(onClick = onManage),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreHoriz,
                        contentDescription = "管理设备",
                        tint = apple.labelSecondary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            Spacer(Modifier.height(16.dp))

            ApplePrimaryButton(
                text = "开始接水",
                onClick = onPour,
                enabled = enabled,
                icon = Icons.Rounded.WaterDrop,
                modifier = Modifier.fillMaxWidth(),
                height = 50.dp,
                cornerRadius = 15.dp,
            )
        }
    }
}

/** 紧凑分组列表中的次要设备行 */
@Composable
private fun CompactDeviceRow(
    device: DeviceItem,
    usage: HydrationInsights.DeviceUsage?,
    enabled: Boolean,
    onPour: () -> Unit,
    onManage: () -> Unit,
) {
    val apple = LocalAppleColors.current
    val isHot = SettingsStore.isHotWater(device.displayName) ||
        SettingsStore.isHotWater(device.goodsName.orEmpty())
    val badgeTint = if (isHot) apple.orange else apple.aqua

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onManage)
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(badgeTint.copy(alpha = if (apple.isDark) 0.22f else 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (isHot) Icons.Rounded.LocalFireDepartment else Icons.Rounded.WaterDrop,
                contentDescription = null,
                tint = badgeTint,
                modifier = Modifier.size(20.dp),
            )
        }

        Spacer(Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = device.displayName,
                    style = MaterialTheme.typography.bodyLarge,
                    color = apple.labelPrimary,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (device.workStatus == 2) {
                    AppleStatusPill(text = "使用中", tint = apple.green, dot = true)
                }
            }
            val sub = buildDeviceSubtitle(device, usage)
            if (sub.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = sub,
                    style = MaterialTheme.typography.bodySmall.tabular(),
                    color = apple.labelSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Spacer(Modifier.width(10.dp))

        AppleTonalButton(
            text = "接水",
            onClick = onPour,
            enabled = enabled,
            height = 36.dp,
            cornerRadius = 18.dp,
        )
    }
}

private fun buildDeviceSubtitle(device: DeviceItem, usage: HydrationInsights.DeviceUsage?): String {
    val parts = buildList {
        device.shopName?.takeIf { it.isNotBlank() }?.let { add(it) }
        if (usage != null && usage.count > 0) {
            add("已用 ${usage.count} 次")
            usage.lastUsedAt?.let { add("上次 ${DateFormats.formatMonthDayTime(it)}") }
        } else if (device.manual) {
            add("扫码添加")
        }
    }
    return parts.joinToString(" · ")
}

/** 未结算会话卡片 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SessionCard(
    session: PourSession,
    settling: Boolean,
    checking: Boolean,
    busy: Boolean,
    onSettle: () -> Unit,
    onCheck: () -> Unit,
    onAbandon: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val apple = LocalAppleColors.current
    val stillRunning = session.mayStillBeRunning()

    AppleCard(modifier = modifier, cornerRadius = 22.dp) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = session.deviceName,
                    style = MaterialTheme.typography.titleMedium,
                    color = apple.labelPrimary,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.width(8.dp))
                AppleStatusPill(
                    text = if (stillRunning) "可能仍在出水" else "待核对",
                    tint = if (stillRunning) apple.orange else apple.accent,
                    dot = stillRunning,
                )
            }

            Spacer(Modifier.height(6.dp))

            Text(
                text = buildString {
                    append(if (session.startedAt > 0) "开始于 ${DateFormats.formatClock(session.startedAt)}" else "开始时间未知")
                    session.orderNo?.let { append(" · 订单号 ").append(it) }
                    if (!session.settleable) append(" · 未取得订单号")
                },
                style = MaterialTheme.typography.bodySmall.tabular(),
                color = apple.labelSecondary,
            )

            Spacer(Modifier.height(8.dp))

            Text(
                text = when {
                    session.phase != PourSession.Phase.STOPPED_UNSETTLED ->
                        "尚未确认停水，请到机旁或官方客户端核对。"
                    session.settlementUncertain ->
                        "无法确认是否已提交结算。请先核对订单，不要重复结算。"
                    session.settlementOrderId != null ->
                        "已取得账单编号，继续读取账单不会再次请求结算。"
                    else -> "确认已停水后可补结算；不确定时先核对订单。"
                },
                style = MaterialTheme.typography.bodySmall,
                color = apple.labelPrimary,
            )

            Spacer(Modifier.height(14.dp))

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (session.canContinueSettlement) {
                    ApplePrimaryButton(
                        text = when {
                            settling -> "处理中…"
                            session.settlementOrderId != null -> "读取账单"
                            else -> "补结算"
                        },
                        onClick = onSettle,
                        enabled = !busy,
                        height = 38.dp,
                        cornerRadius = 11.dp,
                    )
                }
                if (session.settleable && !stillRunning) {
                    AppleTonalButton(
                        text = if (checking) "核对中…" else "核对订单",
                        onClick = onCheck,
                        enabled = !busy,
                        height = 38.dp,
                        cornerRadius = 11.dp,
                    )
                }
                AppleTonalButton(
                    text = "我已核对，解除",
                    onClick = onAbandon,
                    enabled = !busy,
                    tint = apple.labelSecondary,
                    height = 38.dp,
                    cornerRadius = 11.dp,
                )
            }
        }
    }
}
