package com.water.pure

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.water.pure.data.AppUpdateChecker
import com.water.pure.data.DiagnosticsReport
import com.water.pure.notify.HydrationReminderScheduler
import com.water.pure.notify.AndroidHydrationNotifier
import com.water.pure.notify.AppShortcuts
import com.water.pure.notify.NotificationCenter
import com.water.pure.notify.ReminderRunner
import com.water.pure.widget.AndroidWidgetPublisher
import com.water.pure.data.OrderRecord
import com.water.pure.ui.MainViewModel
import com.water.pure.ui.Tab
import com.water.pure.ui.UiEvent
import com.water.pure.ui.component.DeviceManageSheet
import com.water.pure.ui.component.HydrationGoalSheet
import com.water.pure.ui.component.ManualHydrationSheet
import com.water.pure.ui.component.OrderDetailSheet
import com.water.pure.ui.component.PourConfirmSheet
import com.water.pure.ui.component.UpdateAvailableSheet
import com.water.pure.ui.designsystem.AppleCard
import com.water.pure.ui.designsystem.AppleFloatingTabBar
import com.water.pure.ui.designsystem.ApplePrimaryButton
import com.water.pure.ui.designsystem.AppleTabItem
import com.water.pure.ui.designsystem.LivePouringBanner
import com.water.pure.ui.screen.DiagnosticsScreen
import com.water.pure.ui.screen.HomeScreen
import com.water.pure.ui.screen.ScanScreen
import com.water.pure.ui.screen.SettingsScreen
import com.water.pure.ui.screen.StatsScreen
import com.water.pure.ui.theme.LocalAppleColors
import com.water.pure.ui.theme.PureWaterTheme
import com.water.pure.ui.theme.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

class MainActivity : ComponentActivity() {

    /** 来自桌面小组件 / 快捷方式 / 磁贴 / 通知的待处理动作 */
    private var pendingAction by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingAction = intent?.getStringExtra(EXTRA_ACTION)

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

        runCatching { enableEdgeToEdge() }

        // 通知渠道、每日提醒闹钟与长按图标快捷方式：重启或覆盖安装后需要重新排，幂等
        runCatching {
            val app = PureWaterApp.from(this)
            NotificationCenter.ensureChannels(this)
            HydrationReminderScheduler.schedule(this, app.settings)
            AppShortcuts.refresh(this)
        }

        try {
            setContent {
                val app = PureWaterApp.from(this)
                val vm: MainViewModel = viewModel(
                    factory = MainViewModel.Factory(
                        app.repository,
                        app.settings,
                        app.updateChecker,
                        app.manualHydration,
                        app.accountScope,
                        AndroidHydrationNotifier(this, app.settings),
                        AndroidWidgetPublisher(this),
                        app.diagnostics,
                        app.updateInstaller,
                    ),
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
                    MainApp(
                        vm = vm,
                        pendingAction = pendingAction,
                        onActionConsumed = { pendingAction = null },
                    )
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

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingAction = intent.getStringExtra(EXTRA_ACTION)
    }

    companion object {
        const val EXTRA_ACTION = "com.water.pure.extra.ACTION"
        const val ACTION_HOME = "home"
        const val ACTION_SCAN = "scan"
        const val ACTION_BALANCE = "balance"
        const val ACTION_MANUAL = "manual"
    }
}

@Composable
private fun MainApp(
    vm: MainViewModel,
    pendingAction: String?,
    onActionConsumed: () -> Unit,
) {
    val apple = LocalAppleColors.current
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val uiScope = rememberCoroutineScope()
    val context = LocalContext.current

    var scanning by rememberSaveable { mutableStateOf(false) }
    var selectedOrder by remember { mutableStateOf<OrderRecord?>(null) }
    var showGoalSheet by remember { mutableStateOf(false) }
    var showManualSheet by remember { mutableStateOf(false) }
    var showDiagnostics by remember { mutableStateOf(false) }

    // Android 原生 SAF 导出 UTF-8 BOM CSV 文件（无需存储权限）
    val csvExportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val csv = vm.buildCsvExport()
        uiScope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { stream ->
                        stream.write(csv.toByteArray(Charsets.UTF_8))
                    } != null
                }.getOrDefault(false)
            }
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(if (saved) "账单 CSV 已导出" else "导出失败，请重试")
        }
    }

    fun showToast(message: String) {
        uiScope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message)
        }
    }

    fun shareText(title: String, body: String) {
        runCatching {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, title)
                putExtra(Intent.EXTRA_TEXT, body)
            }
            context.startActivity(Intent.createChooser(intent, title))
        }.onFailure {
            showToast("无法打开系统分享")
        }
    }

    fun openTrustedUrl(url: String) {
        if (!AppUpdateChecker.isTrustedGiteeUrl(url)) {
            showToast("已拦截不受信任的下载链接")
            return
        }
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, url.toUri())
            context.startActivity(intent)
        }.onFailure {
            showToast("未能打开浏览器，请手动前往 Gitee Releases 下载")
        }
    }

    var notificationsAllowed by remember { mutableStateOf(NotificationCenter.canPost(context)) }
    val lifecycleOwner = LocalLifecycleOwner.current

    // 从系统设置里改完通知权限回来时，同步一次开关状态
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                notificationsAllowed = NotificationCenter.canPost(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted -> notificationsAllowed = granted }

    fun openNotificationSettings() {
        runCatching {
            val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            } else {
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                    .setData("package:${context.packageName}".toUri())
            }
            context.startActivity(intent)
        }.onFailure { showToast("无法打开系统通知设置，请手动在系统设置中开启") }
    }

    /** 上报快捷方式使用次数：启动器据此决定长按菜单里显示哪些入口。 */    fun reportShortcutUsed(id: String) {
        runCatching { ShortcutManagerCompat.reportShortcutUsed(context, id) }
    }

    // 从「安装未知应用」授权页回来时，同步安装权限状态
    val installPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { vm.refreshInstallPermission() }

    fun openInstallPermission() {
        val installer = PureWaterApp.from(context).updateInstaller
        val intent = installer.installPermissionIntent()
        if (intent == null) {
            showToast("系统版本不支持应用内安装，请使用浏览器下载")
            return
        }
        runCatching { installPermissionLauncher.launch(intent) }
            .onFailure { showToast("无法打开安装权限设置，请手动在系统设置中允许安装应用") }
    }

    fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            openNotificationSettings()
        }
    }

    /** 开启提醒时顺带申请权限；未授权时开关仍会记住用户的选择，但设置页会提示去授权。 */
    fun onNotificationToggle(enabled: Boolean, apply: (Boolean) -> Unit) {
        apply(enabled)
        if (enabled && !NotificationCenter.canPost(context)) requestNotificationPermission()
        runCatching { ReminderRunner.reschedule(context) }
    }

    LaunchedEffect(pendingAction, state.authChecking, state.loggedIn) {
        val action = pendingAction ?: return@LaunchedEffect
        if (state.authChecking) return@LaunchedEffect
        when (action) {
            MainActivity.ACTION_SCAN -> {
                reportShortcutUsed(action)
                if (state.loggedIn) scanning = true else vm.selectTab(Tab.Settings)
            }
            MainActivity.ACTION_MANUAL -> if (state.loggedIn) showManualSheet = true else vm.selectTab(Tab.Settings)
            MainActivity.ACTION_BALANCE, MainActivity.ACTION_HOME -> {
                reportShortcutUsed(action)
                if (state.loggedIn) vm.selectTab(Tab.Home)
            }
            else -> Unit
        }
        onActionConsumed()
    }

    LaunchedEffect(vm) {
        vm.events.collect { event ->
            when (event) {
                is UiEvent.Message -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(event.text)
                }
                is UiEvent.Error -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(event.text)
                }
                is UiEvent.RequiresInstallPermission -> {
                    showToast("请在接下来的页面上允许安装应用")
                    openInstallPermission()
                }
            }
        }
    }

    // 电子收据底部抽屉
    selectedOrder?.let { order ->
        val displayName = state.devices.firstOrNull { it.key == order.deviceKey }?.displayName ?: order.goodsName
        OrderDetailSheet(
            order = order,
            displayName = displayName,
            normalPrice = state.normalPrice,
            hotPrice = state.hotPrice,
            showWaterEstimate = state.showWaterEstimate,
            onCopyOrderNo = { text ->
                val clipboard = context.getSystemService(ClipboardManager::class.java)
                clipboard?.setPrimaryClip(ClipData.newPlainText("订单号", text))
                showToast("已复制订单号")
            },
            onShareReceipt = {
                shareText("消费凭证", vm.buildReceiptText(order))
            },
            onDismiss = { selectedOrder = null },
        )
    }

    // 接水确认底部抽屉
    state.confirmDevice?.let { device ->
        PourConfirmSheet(
            device = device,
            balance = state.balance,
            lowBalance = state.balanceForecast?.lowBalance == true,
            afterPayConsented = state.afterPayConsented,
            usePoints = state.usePoints,
            onConfirm = vm::confirmPour,
            onDismiss = vm::cancelConfirm,
        )
    }

    // 设备管理底部抽屉（改名 / 设为常用 / 统计 / 移除）
    state.manageDeviceTarget?.let { device ->
        DeviceManageSheet(
            device = device,
            isDefault = device.key == state.defaultDeviceKey,
            usage = state.deviceUsage[device.key],
            onSaveAlias = { alias -> vm.saveAlias(device, alias) },
            onSetDefault = { vm.setDefaultDevice(device) },
            onRemove = { vm.removeDevice(device) },
            onDismiss = vm::closeDeviceSheet,
        )
    }

    // 饮水目标与低余额阈值设置抽屉
    if (showGoalSheet) {
        HydrationGoalSheet(
            dailyGoalMl = state.dailyGoalMl,
            lowBalanceThresholdYuan = state.lowBalanceThresholdYuan,
            onSelectGoalMl = vm::setDailyGoalMl,
            onSelectLowBalanceThreshold = vm::setLowBalanceThreshold,
            onDismiss = { showGoalSheet = false },
        )
    }

    // 手动补水底部抽屉
    if (showManualSheet) {
        val today = state.todayHydration
        ManualHydrationSheet(
            todayMl = today?.todayEstimatedMl,
            manualMl = today?.manualMl ?: 0,
            goalMl = state.dailyGoalMl,
            entriesToday = state.manualEntriesToday,
            onAdd = vm::addManualHydration,
            onRemove = vm::removeManualHydration,
            onDismiss = { showManualSheet = false },
        )
    }

    // 软件更新底部抽屉
    val updateForSheet = state.availableUpdate
    if (state.showUpdateSheet && updateForSheet != null) {
        UpdateAvailableSheet(
            update = updateForSheet,
            currentVersion = BuildConfig.VERSION_NAME,
            downloading = state.updateDownloading,
            progress = state.updateProgress,
            downloadedBytes = state.updateDownloadedBytes,
            totalBytes = state.updateTotalBytes,
            downloadError = state.updateError,
            apkReady = state.updateApkReady,
            canInstallPackages = state.canInstallPackages,
            onStartDownload = vm::startUpdateDownload,
            onCancelDownload = vm::cancelUpdateDownload,
            onInstall = vm::installPendingUpdate,
            onOpenInstallSettings = { openInstallPermission() },
            onDownloadApk = {
                // 兜底路径：仍保留浏览器下载，兼容未开放安装权限或非 Gitee 直链的场景
                vm.closeUpdateSheet()
                openTrustedUrl(updateForSheet.preferredDownloadUrl)
            },
            onOpenReleasePage = {
                vm.closeUpdateSheet()
                openTrustedUrl(updateForSheet.releasePageUrl)
            },
            onIgnoreVersion = vm::ignoreCurrentUpdate,
            onDismiss = vm::closeUpdateSheet,
        )
    }

    if (showDiagnostics) {
        val report = remember(state, notificationsAllowed) {
            vm.buildDiagnosticsReport(notificationsAllowed)
        }
        DiagnosticsScreen(
            report = report,
            onCopy = { text ->
                val clipboard = context.getSystemService(ClipboardManager::class.java)
                clipboard?.setPrimaryClip(ClipData.newPlainText("诊断信息", text))
                showToast("已复制诊断信息")
            },
            onClear = {
                vm.clearDiagnostics()
                showDiagnostics = false
            },
            onClose = { showDiagnostics = false },
        )
        return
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

    val hasUpdateBadge = state.availableUpdate != null && state.showUpdateBanner
    val tabItems = remember(hasUpdateBadge) {
        listOf(
            AppleTabItem(Tab.Home, "接水", Icons.Outlined.WaterDrop, Icons.Rounded.WaterDrop),
            AppleTabItem(Tab.Stats, "统计", Icons.Outlined.BarChart, Icons.Rounded.BarChart),
            AppleTabItem(Tab.Settings, "设置", Icons.Outlined.Settings, Icons.Rounded.Settings, hasBadge = hasUpdateBadge),
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(apple.canvas),
    ) {
        // 全屏内容层（边缘自然流淌至悬浮 Liquid Glass 底栏后方）
        Crossfade(
            targetState = state.tab,
            animationSpec = tween(durationMillis = 180),
            label = "tabCrossfade",
            modifier = Modifier.fillMaxSize(),
        ) { currentTab ->
            when (currentTab) {
                Tab.Home -> HomeScreen(
                    state = state,
                    onRequestPour = vm::requestPour,
                    onRefresh = vm::refreshAll,
                    onScan = { scanning = true },
                    onManageDevice = vm::openDeviceSheet,
                    onOpenGoalSheet = { showGoalSheet = true },
                    onOpenManualHydration = { showManualSheet = true },
                    onCancelPour = vm::cancelPour,
                    onConfirmStopped = vm::confirmStopped,
                    onSettleSession = vm::settleSession,
                    onCheckSession = vm::checkSession,
                    onAbandonSession = vm::abandonSession,
                    onDismissResult = vm::dismissResult,
                    onOpenUpdate = vm::openUpdateSheet,
                    onDismissUpdateBanner = vm::dismissUpdateBanner,
                    onGoLogin = { vm.selectTab(Tab.Settings) },
                )

                Tab.Stats -> StatsScreen(
                    state = state,
                    onRangeChange = vm::setStatsRange,
                    onSync = vm::syncOrders,
                    onShareSummary = { shareText("纯净饮水消费简报", vm.buildPeriodSummary()) },
                    onSearchChange = vm::setOrderSearchQuery,
                    onSelectDeviceFilter = vm::setSelectedDeviceFilter,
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
                    onOpenGoalSheet = { showGoalSheet = true },
                    onNormalPriceChange = vm::setNormalPrice,
                    onHotPriceChange = vm::setHotPrice,
                    onShowEstimateChange = vm::setShowWaterEstimate,
                    onThemeModeChange = vm::setThemeMode,
                    onAfterPayConsentChange = vm::setAfterPayConsent,
                    onUsePointsChange = vm::setUsePoints,
                    onAutoCheckUpdateChange = vm::setAutoCheckUpdate,
                    notificationsAllowed = notificationsAllowed,
                    onNotifyDailyReminderChange = { enabled ->
                        onNotificationToggle(enabled, vm::setNotifyDailyReminder)
                    },
                    onReminderTimeChange = { minute ->
                        vm.setReminderMinuteOfDay(minute)
                        runCatching { ReminderRunner.reschedule(context) }
                    },
                    onNotifyLowBalanceChange = { enabled ->
                        onNotificationToggle(enabled, vm::setNotifyLowBalance)
                    },
                    onNotifyPourAlertsChange = { enabled ->
                        onNotificationToggle(enabled, vm::setNotifyPourAlerts)
                    },
                    onOpenNotificationSettings = ::openNotificationSettings,
                    onOpenDiagnostics = { showDiagnostics = true },
                    onDiscardUpdate = vm::discardPendingUpdate,
                    onCheckUpdate = vm::checkForUpdates,
                    onExportCsv = {
                        val stamp = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyyMMdd", Locale.ROOT))
                        csvExportLauncher.launch("pure-water-orders-$stamp.csv")
                    },
                    onClearOrders = vm::clearOrders,
                )
            }
        }

        // 跨页实时接水灵动条（Dynamic Island / Live Activity 风格）
        val activePour = state.pouring
        AnimatedVisibility(
            visible = activePour != null && state.tab != Tab.Home,
            enter = slideInVertically { -it } + fadeIn(),
            exit = slideOutVertically { -it } + fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 4.dp),
        ) {
            activePour?.let { p ->
                LivePouringBanner(
                    deviceName = p.deviceName,
                    stepLabel = p.step.label,
                    elapsedSeconds = p.elapsedSeconds,
                    onClick = { vm.selectTab(Tab.Home) },
                )
            }
        }

        // 悬浮 Toast Snackbar（位于 Liquid Glass 底栏正上方）
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 86.dp),
        ) { data ->
            Snackbar(
                snackbarData = data,
                shape = RoundedCornerShape(18.dp),
                containerColor = if (apple.isDark) Color(0xFF2C2C2E) else Color(0xFF1C1C1E),
                contentColor = Color.White,
            )
        }

        // iOS 26 Liquid Glass 悬浮胶囊底栏
        AppleFloatingTabBar(
            items = tabItems,
            selected = state.tab,
            onSelect = vm::selectTab,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}

@Composable
private fun StartupErrorScreen(error: Throwable) {
    val apple = LocalAppleColors.current
    val message = remember(error) {
        buildString {
            append(error.javaClass.name)
            error.cause?.let { append("\n\n由 ").append(it.javaClass.name).append(" 引起") }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(apple.canvas)
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        AppleCard {
            Column(
                modifier = Modifier.padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "启动遇到问题",
                    style = MaterialTheme.typography.headlineSmall,
                    color = apple.red,
                )
                Text(
                    text = "应用初始化失败，请截图以下信息便于排查。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = apple.labelSecondary,
                )
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = apple.labelPrimary,
                    fontFamily = FontFamily.Monospace,
                )
            }
        }
    }
}

@Composable
private fun LastCrashScreen(crash: String, onDismiss: () -> Unit) {
    val apple = LocalAppleColors.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(apple.canvas)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(20.dp)
            .verticalScroll(rememberScrollState()),
    ) {
        Text(
            text = "上次启动异常退出",
            style = MaterialTheme.typography.headlineSmall,
            color = apple.red,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "可保留下方脱敏诊断堆栈，或直接重新打开应用。",
            style = MaterialTheme.typography.bodyMedium,
            color = apple.labelSecondary,
        )
        Spacer(Modifier.height(16.dp))
        AppleCard {
            Text(
                text = crash,
                style = MaterialTheme.typography.bodySmall,
                color = apple.labelPrimary,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.padding(16.dp),
            )
        }
        Spacer(Modifier.height(20.dp))
        ApplePrimaryButton(
            text = "重新打开应用",
            onClick = onDismiss,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
