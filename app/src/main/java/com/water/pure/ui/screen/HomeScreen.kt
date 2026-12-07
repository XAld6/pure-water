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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.water.pure.data.DeviceItem
import com.water.pure.data.PourSession
import com.water.pure.ui.UiState
import com.water.pure.ui.component.EmptyState
import com.water.pure.ui.component.GlassCard
import com.water.pure.ui.component.LiquidGlass
import com.water.pure.ui.component.LiquidGlassButton
import com.water.pure.ui.component.LoadingState
import com.water.pure.ui.component.PouringPanel
import com.water.pure.ui.component.ResultPanel
import com.water.pure.ui.component.WaveGradientBackground
import com.water.pure.ui.theme.LocalGlassColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 首页：接水主场景。
 *
 * 设计语言：清爽水蓝玻璃感
 * - 顶部 hero 卡：水波渐变背景 + 余额焦点
 * - 设备卡片：半透明玻璃质感 + 柔和阴影 + 气泡高光
 * - 整体留白充足，信息层级清晰
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    state: UiState,
    onRequestPour: (DeviceItem) -> Unit,
    onRefresh: () -> Unit,
    onScan: () -> Unit,
    onEditAlias: (DeviceItem) -> Unit,
    onSetDefault: (DeviceItem) -> Unit,
    onRemoveDevice: (DeviceItem) -> Unit,
    onCancelPour: () -> Unit,
    onConfirmStopped: () -> Unit,
    onSettleSession: (PourSession) -> Unit,
    onCheckSession: (PourSession) -> Unit,
    onAbandonSession: (PourSession) -> Unit,
    onDismissResult: () -> Unit,
    onGoLogin: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val glass = LocalGlassColors.current

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.linearGradient(listOf(glass.waveStart, glass.waveEnd)),
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Outlined.WaterDrop,
                                contentDescription = null,
                                tint = glass.bubble,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text("纯净饮水", style = MaterialTheme.typography.titleLarge)
                            if (!state.loggedIn) Text(
                                text = "未登录",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
                actions = {
                    if (state.loggedIn) {
                        IconButton(onClick = onScan) {
                            Icon(Icons.Outlined.QrCodeScanner, contentDescription = "扫码添加设备")
                        }
                        IconButton(onClick = onRefresh) {
                            Icon(Icons.Outlined.Refresh, contentDescription = "刷新")
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background.copy(alpha = 0f),
                ),
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = state.loadingDevices || state.loadingBalance,
            onRefresh = onRefresh,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // 余额 Hero（水波渐变）
                if (state.loggedIn && state.balance != null) {
                    item(key = "hero") {
                        BalanceHero(
                            ticket = state.balance!!.ticketText,
                            points = state.balance!!.pointsText,
                            loading = state.loadingBalance,
                            updatedAt = state.balanceUpdatedAt,
                        )
                    }
                }

                // 未结算的接水会话：可能还在出水，也可能中断待补结算
                items(
                    state.sessions,
                    key = { "session_${it.startedAt}_${it.orderNo.orEmpty()}" },
                ) { session ->
                    SessionCard(
                        session = session,
                        settling = state.settlingOrderNo != null &&
                            state.settlingOrderNo == session.orderNo,
                        checking = state.checkingSession,
                        onSettle = { onSettleSession(session) },
                        onCheck = { onCheckSession(session) },
                        onAbandon = { onAbandonSession(session) },
                    )
                }

                state.pouring?.let { pouring ->
                    item(key = "pouring") {
                        PouringPanel(
                            state = pouring,
                            onCancel = onCancelPour,
                            onConfirmStopped = onConfirmStopped,
                        )
                    }
                }

                // 接水结果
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
                        )
                    }
                }

                when {
                    !state.loggedIn -> item(key = "login") {
                        LiquidGlass(modifier = Modifier.fillMaxWidth()) {
                            EmptyState(
                                title = "先登录才能接水",
                                description = "使用手机号登录，仅用于读取你自己的设备与余额，不收集任何额外信息。",
                                icon = Icons.Outlined.WaterDrop,
                                actionLabel = "去登录",
                                onAction = onGoLogin,
                            )
                        }
                    }

                    state.loadingDevices && state.devices.isEmpty() -> item(key = "loading") {
                        LoadingState("正在查询设备")
                    }

                    state.devices.isEmpty() && state.devicesError != null -> item(key = "error") {
                        LiquidGlass(modifier = Modifier.fillMaxWidth()) {
                            EmptyState(
                                title = "设备列表没加载出来",
                                description = state.devicesError,
                                icon = Icons.Outlined.ErrorOutline,
                                actionLabel = "重试",
                                onAction = onRefresh,
                            )
                        }
                    }

                    state.devices.isEmpty() -> item(key = "empty") {
                        LiquidGlass(modifier = Modifier.fillMaxWidth()) {
                            EmptyState(
                                title = "还没有设备",
                                description = "扫描饮水机上的二维码添加，或在官方 App 用过一次后这里会自动出现。",
                                icon = Icons.Outlined.QrCodeScanner,
                                actionLabel = "扫码添加",
                                onAction = onScan,
                            )
                        }
                    }

                    else -> {
                        item(key = "devices_header") {
                            Text(
                                text = "常用设备",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(top = 4.dp, bottom = 2.dp),
                            )
                        }
                        items(state.devices, key = { "device_${it.key}" }) { device ->
                            DeviceCard(
                                device = device,
                                enabled = state.pouring == null,
                                isDefault = device.key == state.defaultDeviceKey,
                                onPour = { onRequestPour(device) },
                                onEditAlias = { onEditAlias(device) },
                                onSetDefault = { onSetDefault(device) },
                                onRemove = { onRemoveDevice(device) },
                            )
                        }
                    }
                }

                item(key = "bottom_space") { Spacer(Modifier.height(16.dp)) }
            }
        }
    }
}

/** 未结算会话卡片：把「中断」变成可操作的三件事 —— 核对 / 补结算 / 解除 */
@Composable
private fun SessionCard(
    session: PourSession,
    settling: Boolean,
    checking: Boolean,
    onSettle: () -> Unit,
    onCheck: () -> Unit,
    onAbandon: () -> Unit,
) {
    val stillRunning = session.phase != PourSession.Phase.STOPPED_UNSETTLED && session.isFresh()

    GlassCard {
        Column(Modifier.padding(16.dp)) {
            Text(
                text = if (stillRunning) "「${session.deviceName}」可能还在出水"
                else "「${session.deviceName}」有一笔接水没结算",
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = buildString {
                    append("开始于 ").append(formatClock(session.startedAt))
                    session.orderNo?.let { append(" · 订单号 ").append(it) }
                    if (!session.settleable) append(" · 未取得订单号，无法补结算")
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = if (stillRunning) {
                    "请到机旁确认是否已停水。若已停水，点「补结算」生成账单。"
                } else {
                    "这笔接水在结算前被中断了。若设备已停水，点「补结算」生成账单；不确定时先「核对订单」。"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (session.settleable) {
                    TextButton(onClick = onSettle, enabled = !settling) {
                        Text(if (settling) "结算中…" else "补结算")
                    }
                    TextButton(onClick = onCheck, enabled = !checking && !settling) {
                        Text(if (checking) "核对中…" else "核对订单")
                    }
                }
                TextButton(onClick = onAbandon, enabled = !settling) { Text("我已核对，解除提醒") }
            }
        }
    }
}

/** 余额 Hero：水波渐变 + 气泡装饰 */
@Composable
private fun BalanceHero(
    ticket: String,
    points: String,
    loading: Boolean,
    updatedAt: Long?,
) {
    val glass = LocalGlassColors.current

    WaveGradientBackground {
        // 气泡装饰
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 12.dp, end = 20.dp)
                .size(56.dp)
                .clip(CircleShape)
                .background(glass.onHero.copy(alpha = 0.12f)),
        )
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(bottom = 20.dp, end = 60.dp)
                .size(28.dp)
                .clip(CircleShape)
                .background(glass.onHero.copy(alpha = 0.10f)),
        )

        Column(modifier = Modifier.padding(24.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Outlined.WaterDrop,
                    contentDescription = null,
                    tint = glass.onHero.copy(alpha = 0.9f),
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "小票余额",
                    style = MaterialTheme.typography.labelLarge,
                    color = glass.onHero.copy(alpha = 0.9f),
                )
            }

            Spacer(Modifier.height(12.dp))

            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = "¥",
                    style = MaterialTheme.typography.titleLarge,
                    color = glass.onHero,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = if (loading) "···" else ticket,
                    style = MaterialTheme.typography.displaySmall,
                    color = glass.onHero,
                    fontWeight = FontWeight.Bold,
                )
            }

            Spacer(Modifier.height(12.dp))

            Text(
                text = "积分 $points",
                style = MaterialTheme.typography.bodyMedium,
                color = glass.onHero.copy(alpha = 0.9f),
            )
            if (updatedAt != null) {
                Text(
                    text = "更新于 ${formatClock(updatedAt)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = glass.onHero.copy(alpha = 0.75f),
                )
            }
        }
    }
}

/** 设备卡片：玻璃质感 + 水波高光 */
@Composable
private fun DeviceCard(
    device: DeviceItem,
    enabled: Boolean,
    isDefault: Boolean,
    onPour: () -> Unit,
    onEditAlias: () -> Unit,
    onSetDefault: () -> Unit,
    onRemove: () -> Unit,
) {
    val glass = LocalGlassColors.current

    LiquidGlass(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // 水滴图标容器
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    glass.waveStart.copy(alpha = 0.18f),
                                    glass.waveEnd.copy(alpha = 0.28f),
                                ),
                            ),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Outlined.WaterDrop,
                        contentDescription = null,
                        tint = glass.waveEnd,
                        modifier = Modifier.size(24.dp),
                    )
                }

                Spacer(Modifier.width(14.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = device.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    val subtitle = device.shopName?.takeIf { it.isNotBlank() }
                    if (subtitle != null) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (device.workStatus == 2) {
                            AssistChip(
                                onClick = {},
                                enabled = false,
                                label = { Text("使用中", style = MaterialTheme.typography.labelSmall) },
                                colors = AssistChipDefaults.assistChipColors(
                                    disabledLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                ),
                            )
                        }
                        if (device.manual) {
                            AssistChip(
                                onClick = {},
                                enabled = false,
                                label = { Text("扫码添加", style = MaterialTheme.typography.labelSmall) },
                                colors = AssistChipDefaults.assistChipColors(
                                    disabledLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                ),
                            )
                        }
                    }
                }

                IconButton(onClick = onEditAlias) {
                    Icon(
                        Icons.Outlined.Edit,
                        contentDescription = "修改名称",
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (device.manual) {
                    IconButton(onClick = onRemove) {
                        Icon(
                            Icons.Outlined.DeleteOutline,
                            contentDescription = "移除这台设备",
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            Spacer(Modifier.height(18.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LiquidGlassButton(
                    onClick = onPour,
                    enabled = enabled,
                    accent = glass.waveEnd,
                    modifier = Modifier.weight(1f),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.WaterDrop, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("开始接水", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                IconButton(
                    onClick = onSetDefault,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer),
                ) {
                    Icon(
                        if (isDefault) Icons.Filled.Star else Icons.Outlined.Star,
                        contentDescription = if (isDefault) "默认设备，已置顶" else "设为默认设备",
                        tint = glass.waveEnd,
                    )
                }
            }
        }
    }
}

private fun formatClock(millis: Long): String =
    SimpleDateFormat("HH:mm", Locale.CHINA).format(Date(millis))
