package com.water.pure

import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.water.pure.data.OrderRecord
import com.water.pure.ui.MainViewModel
import com.water.pure.ui.Tab
import com.water.pure.ui.UiEvent
import com.water.pure.ui.component.PourConfirmDialog
import com.water.pure.ui.screen.HomeScreen
import com.water.pure.ui.screen.ScanScreen
import com.water.pure.ui.screen.SettingsScreen
import com.water.pure.ui.screen.StatsScreen
import com.water.pure.ui.theme.PureWaterTheme
import com.water.pure.ui.theme.ThemeMode
import com.water.pure.util.DateFormats
import com.water.pure.util.DurationFormat
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // 【优先】若上次启动崩溃过，直接展示崩溃记录。
        // 这是拿到真机错误信息的核心机制：崩溃发生在 Application 阶段时，
        // 当场弹窗可能失效，但记录已同步落盘，下次启动必然能读到。
        val lastCrash = CrashGuard.readCrash(this)
        if (lastCrash != null) {
            setContent {
                PureWaterTheme {
                    LastCrashScreen(crash = lastCrash, onDismiss = {
                        CrashGuard.clearCrash(this)
                        recreate()
                    })
                }
            }
            return
        }

        // edge-to-edge 在部分国产 ROM（MIUI/澎湃 OS）的定制框架上可能抛异常，
        // 不能让一个视觉优化导致整个 App 打不开。
        runCatching { enableEdgeToEdge() }

        // 主流程整体保护：任何初始化异常都显示可读的错误界面，而不是闪退。
        try {
            setContent {
                val app = PureWaterApp.from(this)
                val vm: MainViewModel = viewModel(
                    factory = MainViewModel.Factory(app.repository, app.settings),
                )
                val state by vm.state.collectAsStateWithLifecycle()

                val themeMode = when (state.themeMode) {
                    1 -> ThemeMode.LIGHT
                    2 -> ThemeMode.DARK
                    else -> ThemeMode.SYSTEM
                }
                val systemDark = isSystemInDarkTheme()
                val darkTheme = when (themeMode) {
                    ThemeMode.SYSTEM -> systemDark
                    ThemeMode.LIGHT -> false
                    ThemeMode.DARK -> true
                }
                DisposableEffect(darkTheme) {
                    runCatching {
                        val barStyle = if (darkTheme) {
                            SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                        } else {
                            SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                        }
                        enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)
                    }
                    onDispose {}
                }

                PureWaterTheme(themeMode = themeMode) {
                    MainApp(vm = vm)
                }
            }
        } catch (e: Throwable) {
            setContent {
                PureWaterTheme {
                    StartupErrorScreen(error = e)
                }
            }
        }
    }
}

/** 启动失败兜底界面：把异常信息展示给用户，便于反馈定位 */
@Composable
private fun StartupErrorScreen(error: Throwable) {
    val message = remember(error) {
        buildString {
            append(error.javaClass.name)
            error.cause?.let { append("\n\n由 ").append(it.javaClass.name).append(" 引起") }
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = "启动失败",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.error,
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = "应用初始化时遇到问题。请截图此页面反馈。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(20.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun MainApp(vm: MainViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val uiScope = rememberCoroutineScope()
    val context = LocalContext.current
    var scanning by rememberSaveable { mutableStateOf(false) }
    var selectedOrder by remember { mutableStateOf<OrderRecord?>(null) }

    // 一次性事件 → Snackbar（不再占用持久状态，避免旋转/重组后重复弹）
    LaunchedEffect(vm) {
        vm.events.collect { event ->
            val text = when (event) {
                is UiEvent.Message -> event.text
                is UiEvent.Error -> event.text
            }
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(text)
        }
    }

    selectedOrder?.let { order ->
        OrderDetailDialog(
            order = order,
            onCopy = { text ->
                val clipboard = context.getSystemService(android.content.ClipboardManager::class.java)
                clipboard?.setPrimaryClip(android.content.ClipData.newPlainText("订单号", text))
                uiScope.launch {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar("已复制订单号")
                }
            },
            onDismiss = { selectedOrder = null },
        )
    }

    // 接水前确认面板：设备 / 余额 / 积分开关 / 免密支付同意
    state.confirmDevice?.let { device ->
        PourConfirmDialog(
            device = device,
            balance = state.balance,
            afterPayConsented = state.afterPayConsented,
            usePoints = state.usePoints,
            onConfirm = vm::confirmPour,
            onDismiss = vm::cancelConfirm,
        )
    }

    // 别名编辑对话框
    state.aliasTarget?.let { device ->
        var alias by remember(device.key) { mutableStateOf(device.alias.orEmpty()) }
        AlertDialog(
            onDismissRequest = vm::closeAliasDialog,
            title = { Text("修改设备名称") },
            text = {
                androidx.compose.material3.OutlinedTextField(
                    value = alias,
                    onValueChange = { alias = it },
                    singleLine = true,
                    label = { Text("名称") },
                )
            },
            confirmButton = {
                TextButton(onClick = { vm.saveAlias(device, alias) }) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = vm::closeAliasDialog) { Text("取消") }
            },
        )
    }

    if (scanning) {
        ScanScreen(
            onResult = { raw ->
                scanning = false
                vm.onScanResult(raw)
            },
            onClose = { scanning = false },
        )
        return
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                NavigationBarItem(
                    selected = state.tab == Tab.Home,
                    onClick = { vm.selectTab(Tab.Home) },
                    icon = {
                        Icon(
                            if (state.tab == Tab.Home) Icons.Filled.WaterDrop else Icons.Outlined.WaterDrop,
                            contentDescription = null,
                        )
                    },
                    label = { Text("接水") },
                )
                NavigationBarItem(
                    selected = state.tab == Tab.Stats,
                    onClick = { vm.selectTab(Tab.Stats) },
                    icon = {
                        Icon(
                            if (state.tab == Tab.Stats) Icons.Filled.BarChart else Icons.Outlined.BarChart,
                            contentDescription = null,
                        )
                    },
                    label = { Text("统计") },
                )
                NavigationBarItem(
                    selected = state.tab == Tab.Settings,
                    onClick = { vm.selectTab(Tab.Settings) },
                    icon = {
                        Icon(
                            if (state.tab == Tab.Settings) Icons.Filled.Settings else Icons.Outlined.Settings,
                            contentDescription = null,
                        )
                    },
                    label = { Text("设置") },
                )
            }
        },
    ) { padding ->
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            color = MaterialTheme.colorScheme.background,
        ) {
            when (state.tab) {
                Tab.Home -> HomeScreen(
                    state = state,
                    onRequestPour = vm::requestPour,
                    onRefresh = vm::refreshAll,
                    onScan = { scanning = true },
                    onEditAlias = vm::openAliasDialog,
                    onSetDefault = vm::setDefaultDevice,
                    onRemoveDevice = vm::removeDevice,
                    onCancelPour = vm::cancelPour,
                    onConfirmStopped = vm::confirmStopped,
                    onSettleSession = vm::settleSession,
                    onCheckSession = vm::checkSession,
                    onAbandonSession = vm::abandonSession,
                    onDismissResult = vm::dismissResult,
                    onGoLogin = { vm.selectTab(Tab.Settings) },
                )

                Tab.Stats -> StatsScreen(
                    state = state,
                    onRangeChange = vm::setStatsRange,
                    onSync = vm::syncOrders,
                    onOpenOrder = { selectedOrder = it },
                    onGoLogin = { vm.selectTab(Tab.Settings) },
                )

                Tab.Settings -> SettingsScreen(
                    state = state,
                    onPhoneChange = vm::updatePhone,
                    onCodeChange = vm::updateCode,
                    onSendCode = vm::sendCode,
                    onLogin = vm::login,
                    onLogout = vm::logout,
                    onNormalPriceChange = vm::setNormalPrice,
                    onHotPriceChange = vm::setHotPrice,
                    onShowEstimateChange = vm::setShowWaterEstimate,
                    onThemeModeChange = vm::setThemeMode,
                    onAfterPayConsentChange = vm::setAfterPayConsent,
                    onUsePointsChange = vm::setUsePoints,
                    onClearOrders = vm::clearOrders,
                )
            }
        }
    }
}

/** 订单明细：可复制订单号，展示原价/抵扣/时长与时间未知标记 */
@Composable
private fun OrderDetailDialog(
    order: OrderRecord,
    onCopy: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("订单明细") },
        text = {
            Column {
                Text(order.goodsName, style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(8.dp))
                Text("订单号  ${order.orderNo}")
                Text("实付  ${order.payPrice?.let { "¥$it" } ?: "待确认"}")
                if (order.originPrice != "-") Text("原价  ¥${order.originPrice}")
                if (order.ticketCost != "-") Text("小票抵扣  ¥${order.ticketCost}")
                if (order.integralCost != "-") Text("积分抵扣  ¥${order.integralCost}")
                order.otherPromotions.forEach { promo ->
                    Text("其他优惠（类型 ${promo.promotionType}）  ¥${promo.discountAmount ?: "-"}")
                }
                if (order.durationSeconds > 0) {
                    val durationText = if (order.durationSeconds >= 60) {
                        "${order.durationSeconds} 秒（${DurationFormat.formatDuration(order.durationSeconds)}）"
                    } else {
                        "${order.durationSeconds} 秒"
                    }
                    Text("接水时长  $durationText")
                }
                Text(
                    text = if (order.timeUnknown) "完成时间  未知（服务端未返回可解析的时间）"
                    else "完成时间  ${DateFormats.formatDateTime(order.completedAt)}",
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                    TextButton(onClick = { onCopy(order.orderNo) }) { Text("复制订单号") }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
    )
}

/** 上次崩溃记录展示页：跨启动回显，确保用户总能拿到错误信息 */
@Composable
private fun LastCrashScreen(crash: String, onDismiss: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(20.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            Text(
                text = "上次启动失败了",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.error,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "可保留下方诊断信息，或直接重新打开应用。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(16.dp))
            Text(
                text = crash,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
            )
            Spacer(Modifier.height(24.dp))
            androidx.compose.material3.Button(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("重新打开应用")
            }
        }
    }
}
