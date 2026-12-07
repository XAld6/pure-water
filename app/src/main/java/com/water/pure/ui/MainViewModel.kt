package com.water.pure.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.water.pure.BuildConfig
import com.water.pure.data.AppError
import com.water.pure.data.AppUpdateChecker
import com.water.pure.data.ApiConfig
import com.water.pure.data.BalanceData
import com.water.pure.data.DiagnosticsLog
import com.water.pure.data.DiagnosticsRedactor
import com.water.pure.data.DiagnosticsReport
import com.water.pure.data.DeviceItem
import com.water.pure.data.DownloadedApk
import com.water.pure.data.DownloadProgress
import com.water.pure.data.ManualHydrationEntry
import com.water.pure.data.ManualHydrationStore
import com.water.pure.data.OrderRecord
import com.water.pure.data.PourResult
import com.water.pure.data.PourSession
import com.water.pure.data.PourStep
import com.water.pure.data.ReleaseUpdate
import com.water.pure.data.SettingsStore
import com.water.pure.data.Stats
import com.water.pure.data.TokenStore
import com.water.pure.data.UpdateCheckResult
import com.water.pure.data.UpdateInstaller
import com.water.pure.data.WaterRepository
import com.water.pure.domain.HydrationInsights
import com.water.pure.domain.OrderExport
import com.water.pure.domain.OrderFilter
import com.water.pure.notify.HydrationNotifier
import com.water.pure.notify.NotificationPolicy
import com.water.pure.widget.WidgetPublisher
import com.water.pure.widget.WidgetSnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId

/** 底部导航页签 */
enum class Tab { Home, Stats, Settings }

/** 一次性事件：提示类信息走事件流，不污染持久状态 */
sealed interface UiEvent {
    data class Message(val text: String) : UiEvent
    data class Error(val text: String) : UiEvent

    /** 已下载完成但系统未允许「安装未知应用」，由 Activity 引导去授权 */
    data class RequiresInstallPermission(val versionName: String) : UiEvent
}

/** 接水运行态 */
data class PouringState(
    val deviceName: String,
    val step: PourStep = PourStep.FetchingSku,
    val elapsedSeconds: Long = 0L,
    /** 是否仅凭「设备已停水」弱证据进入确认（未取得匹配的订单标识） */
    val weakEvidence: Boolean = false,
    /** ConfirmStopped 阶段距离自动结算的剩余秒数 */
    val confirmSecondsLeft: Int? = null,
    val cancelling: Boolean = false,
)

/** 完整 UI 状态（单一数据源） */
data class UiState(
    val tab: Tab = Tab.Home,
    /** 启动时在 IO 线程核对凭证，期间避免闪烁未登录页 */
    val authChecking: Boolean = false,
    val loggedIn: Boolean = false,
    val phone: String = "",
    val code: String = "",
    val sendingCode: Boolean = false,
    val smsSeconds: Int = 0,
    val sentTo: String? = null,
    val loggingIn: Boolean = false,
    /** 登录页内联错误（不弹 Snackbar，避免遮挡表单） */
    val loginError: String? = null,
    val loadingDevices: Boolean = false,
    val loadingBalance: Boolean = false,
    val syncingOrders: Boolean = false,
    val devices: List<DeviceItem> = emptyList(),
    /** 设备列表加载失败的原因（用于区分「空」与「出错」） */
    val devicesError: String? = null,
    val defaultDeviceKey: String? = null,
    val balance: BalanceData? = null,
    val balanceUpdatedAt: Long? = null,
    val orders: List<OrderRecord> = emptyList(),
    val rangeOrders: List<OrderRecord> = emptyList(),
    val filteredRangeOrders: List<OrderRecord> = emptyList(),
    val orderSearchQuery: String = "",
    val selectedDeviceFilterKey: String? = null,
    val pouring: PouringState? = null,
    /** 未结算的接水会话（可能仍在出水，也可能中断待补结算） */
    val sessions: List<PourSession> = emptyList(),
    val settlingSessionId: String? = null,
    val checkingSession: Boolean = false,
    val confirmDevice: DeviceItem? = null,
    val manageDeviceTarget: DeviceItem? = null,
    val lastResult: PourResult? = null,
    val statsRange: Stats.Range = Stats.Range.MONTH,
    val statsSummary: Stats.Summary? = null,
    val deviceStats: List<Stats.DeviceStat> = emptyList(),
    val weekTrend: List<Stats.DayStat> = emptyList(),
    val todayHydration: HydrationInsights.TodayHydration? = null,
    /** 今日的手动补水记录（按时间倒序），用于手动补水抽屉 */
    val manualEntriesToday: List<ManualHydrationEntry> = emptyList(),
    val balanceForecast: HydrationInsights.BalanceForecast? = null,
    val deviceUsage: Map<String, HydrationInsights.DeviceUsage> = emptyMap(),
    val habitSummary: HydrationInsights.HabitSummary? = null,
    val normalPrice: Double = 0.2,
    val hotPrice: Double = 0.3,
    val showWaterEstimate: Boolean = true,
    val dailyGoalMl: Int = SettingsStore.DEFAULT_DAILY_GOAL_ML,
    val lowBalanceThresholdYuan: Double = SettingsStore.DEFAULT_LOW_BALANCE_THRESHOLD,
    val themeMode: Int = 0,
    val afterPayConsented: Boolean = false,
    val usePoints: Boolean = true,
    val autoCheckUpdate: Boolean = true,
    val notifyDailyReminder: Boolean = false,
    val notifyLowBalance: Boolean = false,
    val notifyPourAlerts: Boolean = false,
    val reminderMinuteOfDay: Int = SettingsStore.DEFAULT_REMINDER_MINUTE_OF_DAY,
    val checkingUpdate: Boolean = false,
    val availableUpdate: ReleaseUpdate? = null,
    val showUpdateBanner: Boolean = false,
    val showUpdateSheet: Boolean = false,
    /** 应用内更新：下载中 */
    val updateDownloading: Boolean = false,
    /** 0–100；-1 表示服务端未给 Content-Length，进度不确定 */
    val updateProgress: Int = 0,
    val updateDownloadedBytes: Long = 0L,
    val updateTotalBytes: Long = 0L,
    val updateError: String? = null,
    /** 已下载并校验通过，等待安装 */
    val updateApkReady: Boolean = false,
    val updateApkVersionName: String? = null,
    /** 系统是否已允许本应用「安装未知应用」 */
    val canInstallPackages: Boolean = true,
) {
    val sessionBusy: Boolean get() = pouring != null || settlingSessionId != null || checkingSession
}

class MainViewModel(
    private val repo: WaterRepository,
    private val settings: SettingsStore,
    private val updateChecker: AppUpdateChecker = AppUpdateChecker(),
    private val manualStore: ManualHydrationStore? = null,
    private val accountScope: () -> String = { TokenStore.LEGACY_SCOPE },
    private val notifier: HydrationNotifier? = null,
    private val widgetPublisher: WidgetPublisher? = null,
    private val diagnostics: DiagnosticsLog? = null,
    private val updateInstaller: UpdateInstaller? = null,
) : ViewModel() {

    private val _state = MutableStateFlow(
        UiState(
            authChecking = true,
            normalPrice = settings.normalPricePerLiter,
            hotPrice = settings.hotPricePerLiter,
            showWaterEstimate = settings.showWaterEstimate,
            dailyGoalMl = settings.dailyGoalMl,
            lowBalanceThresholdYuan = settings.lowBalanceThresholdYuan,
            themeMode = settings.themeMode,
            usePoints = settings.usePoints,
            autoCheckUpdate = settings.autoCheckUpdate,
            notifyDailyReminder = settings.notifyDailyReminder,
            notifyLowBalance = settings.notifyLowBalance,
            notifyPourAlerts = settings.notifyPourAlerts,
            reminderMinuteOfDay = settings.reminderMinuteOfDay,
        ),
    )
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<UiEvent> = _events.asSharedFlow()

    private var recentDevices: List<DeviceItem> = emptyList()
    private var manualEntries: List<ManualHydrationEntry> = emptyList()
    private var accountJob = SupervisorJob(viewModelScope.coroutineContext[Job])
    private var stopConfirmation: CompletableDeferred<Unit>? = null
    private var pourJob: Job? = null
    private var smsCountdownJob: Job? = null
    private var clearingOrders = false
    /** 应用内更新：已下载并校验通过的安装包 */
    private var pendingApk: DownloadedApk? = null
    private var updateDownloadJob: Job? = null

    init {
        launch {
            val loggedIn = io { repo.isLoggedIn() }
            val afterPay = if (loggedIn) io { settings.afterPayConsented } else false
            val defaultKey = if (loggedIn) io { settings.defaultDeviceKey } else null
            _state.update {
                it.copy(
                    authChecking = false,
                    loggedIn = loggedIn,
                    afterPayConsented = afterPay,
                    defaultDeviceKey = defaultKey,
                )
            }
            if (loggedIn) {
                loadLocal()
                refreshAll()
                recoverSessions()
            }
        }
        autoCheckForUpdates()
    }

    // ---------- 导航 ----------

    fun selectTab(tab: Tab) {
        _state.update { it.copy(tab = tab) }
        if (tab == Tab.Stats) recomputeAnalytics()
    }

    // ---------- 登录 ----------

    fun updatePhone(value: String) {
        val phone = value.filter { it in '0'..'9' }.take(11)
        _state.update { it.copy(phone = phone, code = if (phone == it.phone) it.code else "", loginError = null) }
    }

    fun updateCode(value: String) =
        _state.update { it.copy(code = value.filter { it in '0'..'9' }.take(6), loginError = null) }

    fun sendCode() = launch {
        if (state.value.sendingCode || state.value.smsSeconds > 0 || state.value.loggedIn) return@launch
        val phone = state.value.phone.trim()
        _state.update { it.copy(sendingCode = true, loginError = null) }
        try {
            repo.sendCode(phone)
            _state.update { it.copy(sentTo = phone, smsSeconds = 60) }
            smsCountdownJob?.cancel()
            smsCountdownJob = launch {
                val until = android.os.SystemClock.elapsedRealtime() + 60_000
                while (state.value.smsSeconds > 0) {
                    delay(1000)
                    val left = (until - android.os.SystemClock.elapsedRealtime()).coerceAtLeast(0)
                    _state.update { it.copy(smsSeconds = ((left + 999) / 1000).toInt()) }
                }
            }
            emit(UiEvent.Message("验证码已发送"))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.update { it.copy(loginError = errorText(e)) }
        } finally {
            _state.update { it.copy(sendingCode = false) }
        }
    }

    fun login() = launch {
        if (state.value.loggingIn || state.value.loggedIn) return@launch
        _state.update { it.copy(loggingIn = true, loginError = null) }
        try {
            repo.login(state.value.phone.trim(), state.value.code.trim())
            smsCountdownJob?.cancel()
            smsCountdownJob = null
            _state.update {
                it.copy(
                    tab = Tab.Home,
                    loggedIn = true,
                    code = "",
                    phone = "",
                    smsSeconds = 0,
                    sentTo = null,
                    afterPayConsented = settings.afterPayConsented,
                )
            }
            loadLocal()
            emit(UiEvent.Message("登录成功"))
            refreshAll()
            recoverSessions()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.update { it.copy(loginError = errorText(e)) }
        } finally {
            _state.update { it.copy(loggingIn = false) }
        }
    }

    fun logout() {
        if (state.value.pouring != null || state.value.settlingSessionId != null) {
            emit(UiEvent.Error("请先结束当前接水或结算，再退出账号"))
            return
        }
        endSession("已退出登录")
    }

    private fun endSession(message: String) {
        try {
            repo.logout()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emit(UiEvent.Error(errorText(e)))
            return
        }
        accountJob.cancel()
        accountJob = SupervisorJob(viewModelScope.coroutineContext[Job])
        smsCountdownJob = null
        recentDevices = emptyList()
        manualEntries = emptyList()
        _state.update {
            UiState(
                tab = Tab.Settings,
                normalPrice = it.normalPrice,
                hotPrice = it.hotPrice,
                showWaterEstimate = it.showWaterEstimate,
                dailyGoalMl = it.dailyGoalMl,
                lowBalanceThresholdYuan = it.lowBalanceThresholdYuan,
                themeMode = it.themeMode,
                usePoints = it.usePoints,
                autoCheckUpdate = it.autoCheckUpdate,
                notifyDailyReminder = it.notifyDailyReminder,
                notifyLowBalance = it.notifyLowBalance,
                notifyPourAlerts = it.notifyPourAlerts,
                reminderMinuteOfDay = it.reminderMinuteOfDay,
                availableUpdate = it.availableUpdate,
                showUpdateBanner = it.showUpdateBanner,
            )
        }
        emit(UiEvent.Message(message))
    }

    // ---------- 数据刷新 ----------

    fun refreshAll() {
        refreshDevices()
        refreshBalance()
    }

    fun refreshDevices() = launch {
        if (!state.value.loggedIn || state.value.loadingDevices) return@launch
        _state.update { it.copy(loadingDevices = true, devicesError = null) }
        try {
            recentDevices = repo.devices()
            val devices = io { repo.decorate(recentDevices) }
            _state.update { it.copy(devices = devices, loadingDevices = false, devicesError = null) }
            recomputeAnalytics()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.update { it.copy(loadingDevices = false, devicesError = errorText(e)) }
            handleSessionError(e)
        }
    }

    fun refreshBalance(afterSettlement: Boolean = false) = launch {
        if (!state.value.loggedIn || state.value.loadingBalance) return@launch
        _state.update { it.copy(loadingBalance = true) }
        try {
            val balance = repo.balance()
            _state.update {
                it.copy(
                    balance = balance,
                    loadingBalance = false,
                    balanceUpdatedAt = System.currentTimeMillis(),
                )
            }
            recomputeBalanceForecast()
            publishWidgetSnapshot()
            if (afterSettlement) maybeNotifyLowBalance()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.update { it.copy(loadingBalance = false) }
            handleSessionError(e)
        }
    }

    fun syncOrders() = launch {
        if (!state.value.loggedIn || state.value.syncingOrders || clearingOrders) return@launch
        _state.update { it.copy(syncingOrders = true) }
        try {
            val report = repo.syncOrders()
            val orders = io { repo.localOrders() }
            _state.update { it.copy(orders = orders, syncingOrders = false) }
            recomputeAnalytics()
            emit(UiEvent.Message(report.message()))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.update { it.copy(syncingOrders = false) }
            handleSessionError(e)
        }
    }

    // ---------- 接水 ----------

    fun requestPour(device: DeviceItem) {
        if (!canUseSessionActions()) return
        val blocking = state.value.sessions.firstOrNull { it.mayStillBeRunning() }
        if (blocking != null) {
            emit(UiEvent.Error("「${blocking.deviceName}」的接水可能还没结束，请先在机旁确认停水"))
            return
        }
        _state.update { it.copy(confirmDevice = device) }
    }

    fun cancelConfirm() = _state.update { it.copy(confirmDevice = null) }

    fun confirmPour(allowAfterPay: Boolean, usePoints: Boolean) {
        if (!canUseSessionActions()) return
        val device = state.value.confirmDevice ?: return
        val cents = state.value.balance?.ticketCents
        if (cents != null && cents <= 0L && !usePoints) {
            emit(UiEvent.Error("小票余额为 0 且已关闭积分抵扣，无法接水。请开启积分抵扣或到官方客户端充值"))
            return
        }
        val canPersistAfterPay = settings.canPersistAfterPayConsent
        if (canPersistAfterPay) {
            settings.afterPayConsented = allowAfterPay
        } else if (allowAfterPay) {
            emit(UiEvent.Message("当前登录缺少账号标识，免密授权仅对本次生效，建议退出后重新登录"))
        }
        settings.usePoints = usePoints
        _state.update {
            it.copy(
                confirmDevice = null,
                afterPayConsented = if (canPersistAfterPay) allowAfterPay else it.afterPayConsented,
                usePoints = usePoints,
            )
        }
        startPour(device.displayName) { onStep, onTick, confirm, onWeakEvidence ->
            repo.pour(device, allowAfterPay, usePoints, onStep, onTick, confirm, onWeakEvidence)
        }
    }

    private fun startPour(
        deviceName: String,
        block: suspend (
            onStep: suspend (PourStep) -> Unit,
            onTick: suspend (Long) -> Unit,
            confirmStopped: suspend () -> Unit,
            onWeakEvidence: suspend () -> Unit,
        ) -> PourResult,
    ) {
        if (!canUseSessionActions()) return
        _state.update { it.copy(pouring = PouringState(deviceName = deviceName)) }
        pourJob = launch {
            try {
                val result = block(
                    { step -> _state.update { s -> s.copy(pouring = s.pouring?.copy(step = step)) } },
                    { elapsed ->
                        _state.update { s -> s.copy(pouring = s.pouring?.copy(elapsedSeconds = elapsed)) }
                    },
                    {
                        val confirmation = CompletableDeferred<Unit>()
                        stopConfirmation = confirmation
                        val totalSeconds = (WaterRepository.CONFIRM_TIMEOUT_MS / 1000L).toInt()
                        _state.update { s -> s.copy(pouring = s.pouring?.copy(confirmSecondsLeft = totalSeconds)) }
                        val ticker = launch {
                            val until = android.os.SystemClock.elapsedRealtime() + WaterRepository.CONFIRM_TIMEOUT_MS
                            while (confirmation.isActive) {
                                delay(1000)
                                val left = ((until - android.os.SystemClock.elapsedRealtime())
                                    .coerceAtLeast(0L) + 999L) / 1000L
                                _state.update { s -> s.copy(pouring = s.pouring?.copy(confirmSecondsLeft = left.toInt())) }
                            }
                        }
                        try {
                            confirmation.await()
                        } finally {
                            ticker.cancel()
                            stopConfirmation = null
                            _state.update { s -> s.copy(pouring = s.pouring?.copy(confirmSecondsLeft = null)) }
                        }
                    },
                    {
                        _state.update { s -> s.copy(pouring = s.pouring?.copy(weakEvidence = true)) }
                    },
                )
                refreshOrdersAndSessions { it.copy(pouring = null, lastResult = result) }
                refreshBalance(afterSettlement = true)
                notifyPourCompleted(result)
                emit(
                    UiEvent.Message(
                        if (result.autoConfirmed) "未等到确认，已自动完成结算" else "接水完成，账单已保存",
                    ),
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(pouring = null) }
                refreshSessions()
                notifyPourAbnormal(deviceName, e)
                handleSessionError(e)
            }
        }
    }

    fun confirmStopped() {
        if (state.value.pouring?.step == PourStep.ConfirmStopped) stopConfirmation?.complete(Unit)
    }

    fun cancelPour() {
        val pouring = state.value.pouring ?: return
        if (pouring.cancelling) return
        if (pouring.step == PourStep.Settling ||
            pouring.step == PourStep.LoadingDetail ||
            pouring.step == PourStep.Done
        ) {
            emit(UiEvent.Message("正在结算账单，请等待本次结算结束"))
            return
        }
        val current = pourJob?.takeIf { it.isActive } ?: return
        val wasStopped = pouring.step == PourStep.ConfirmStopped
        _state.update { it.copy(pouring = it.pouring?.copy(cancelling = true)) }
        current.cancel()
        launch {
            current.join()
            refreshSessions()
            _state.update { it.copy(pouring = null) }
            emit(
                UiEvent.Message(
                    if (wasStopped) "已停止等待结算；确认停水后可在会话卡片点击「补结算」"
                    else "已停止等待，设备可能仍在出水；请在机旁核对",
                ),
            )
        }
    }

    // ---------- 未结算会话 ----------

    private suspend fun recoverSessions() {
        if (!canUseSessionActions()) return
        _state.update { it.copy(checkingSession = true) }
        try {
            val sessions = refreshSessions()
            val blocking = sessions.firstOrNull { it.mayStillBeRunning() }
            if (blocking?.phase == PourSession.Phase.RUNNING && blocking.settleable && blocking.skuId != null) {
                _state.update { it.copy(checkingSession = false) }
                startPour(blocking.deviceName) { onStep, onTick, confirm, onWeakEvidence ->
                    repo.resume(blocking, onStep, onTick, confirm, onWeakEvidence)
                }
            } else if (repo.reconcileSessions(sessions).isNotEmpty()) {
                refreshOrdersAndSessions()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleSessionError(e)
        } finally {
            _state.update { it.copy(checkingSession = false) }
        }
    }

    fun settleSession(session: PourSession) = launch {
        if (!canUseSessionActions() || !session.canContinueSettlement) return@launch
        _state.update { it.copy(settlingSessionId = session.localId) }
        try {
            val result = repo.settleSession(session)
            refreshOrdersAndSessions { it.copy(lastResult = result) }
            refreshBalance(afterSettlement = true)
            notifyPourCompleted(result)
            emit(UiEvent.Message("账单已保存"))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            refreshSessions()
            notifyPourAbnormal(session.deviceName, e)
            handleSessionError(e)
        } finally {
            _state.update { it.copy(settlingSessionId = null) }
        }
    }

    fun checkSession(session: PourSession) = launch {
        if (!canUseSessionActions() || !session.settleable || session.mayStillBeRunning()) return@launch
        _state.update { it.copy(checkingSession = true) }
        try {
            val found = session.localId in repo.reconcileSessions(listOf(session))
            refreshOrdersAndSessions()
            emit(
                UiEvent.Message(
                    if (found) "已同步服务端订单；支付状态请在官方客户端确认"
                    else "最近订单中没有查到这笔记录，不能确认是否已结算，请在官方客户端核对",
                ),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleSessionError(e)
        } finally {
            _state.update { it.copy(checkingSession = false) }
        }
    }

    fun abandonSession(session: PourSession) = launch {
        if (!canUseSessionActions()) return@launch
        _state.update { it.copy(checkingSession = true) }
        try {
            repo.abandonSession(session)
            refreshSessions()
            emit(UiEvent.Message("已解除本地提醒，未更改设备或支付状态"))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleSessionError(e)
        } finally {
            _state.update { it.copy(checkingSession = false) }
        }
    }

    fun dismissResult() = _state.update { it.copy(lastResult = null) }

    // ---------- 设备管理 ----------

    fun openDeviceSheet(device: DeviceItem) = _state.update { it.copy(manageDeviceTarget = device) }

    fun closeDeviceSheet() = _state.update { it.copy(manageDeviceTarget = null) }

    fun saveAlias(device: DeviceItem, alias: String) = launch {
        settings.setAlias(device.key, alias.ifBlank { null })
        val devices = io { repo.decorate(recentDevices) }
        val updatedTarget = devices.firstOrNull { it.key == device.key }
        _state.update { it.copy(manageDeviceTarget = updatedTarget, devices = devices) }
        recomputeAnalytics()
        emit(UiEvent.Message(if (alias.isBlank()) "已恢复默认名称" else "已保存名称"))
    }

    fun setDefaultDevice(device: DeviceItem) = launch {
        settings.defaultDeviceKey = device.key
        val devices = io { repo.decorate(recentDevices) }
        val updatedTarget = devices.firstOrNull { it.key == device.key }
        _state.update {
            it.copy(
                defaultDeviceKey = device.key,
                devices = devices,
                manageDeviceTarget = updatedTarget,
            )
        }
        emit(UiEvent.Message("已设为常用主设备"))
    }

    fun removeDevice(device: DeviceItem) = launch {
        settings.removeManualDevice(device.key)
        val devices = io { repo.decorate(recentDevices) }
        _state.update {
            it.copy(
                devices = devices,
                defaultDeviceKey = settings.defaultDeviceKey,
                manageDeviceTarget = null,
            )
        }
        recomputeAnalytics()
        emit(UiEvent.Message("已移除「${device.displayName}」"))
    }

    // ---------- 扫码（扫码成功后直达接水确认面板） ----------

    fun onScanResult(raw: String) = launch {
        if (!state.value.loggedIn) return@launch
        try {
            val device = repo.scanDevice(raw.trim())
            settings.addManualDevice(device)
            val devices = io { repo.decorate(recentDevices) }
            val resolved = devices.firstOrNull { it.key == device.key } ?: device
            val canOpenConfirm = canUseSessionActions() &&
                state.value.sessions.none { it.mayStillBeRunning() }
            _state.update {
                it.copy(
                    tab = Tab.Home,
                    devices = devices,
                    confirmDevice = if (canOpenConfirm) resolved else it.confirmDevice,
                )
            }
            recomputeAnalytics()
            emit(UiEvent.Message("已识别：${resolved.displayName}"))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleSessionError(e)
        }
    }

    // ---------- 统计、搜索与导出 ----------

    fun setStatsRange(range: Stats.Range) {
        _state.update { it.copy(statsRange = range) }
        recomputeAnalytics()
    }

    fun setOrderSearchQuery(query: String) {
        _state.update { s ->
            s.copy(
                orderSearchQuery = query,
                filteredRangeOrders = OrderFilter.filter(
                    records = s.rangeOrders,
                    query = query,
                    selectedDeviceKey = s.selectedDeviceFilterKey,
                    devices = s.devices,
                ),
            )
        }
    }

    fun setSelectedDeviceFilter(deviceKey: String?) {
        _state.update { s ->
            val next = if (s.selectedDeviceFilterKey == deviceKey) null else deviceKey
            s.copy(
                selectedDeviceFilterKey = next,
                filteredRangeOrders = OrderFilter.filter(
                    records = s.rangeOrders,
                    query = s.orderSearchQuery,
                    selectedDeviceKey = next,
                    devices = s.devices,
                ),
            )
        }
    }

    fun buildCsvExport(): String {
        val s = state.value
        return OrderExport.toCsv(
            records = s.filteredRangeOrders.ifEmpty { s.rangeOrders },
            normalRate = s.normalPrice,
            hotRate = s.hotPrice,
            devices = s.devices,
        )
    }

    fun buildPeriodSummary(): String {
        val s = state.value
        val summary = s.statsSummary ?: Stats.summarize(s.rangeOrders, s.normalPrice, s.hotPrice)
        return OrderExport.toPeriodSummaryText(
            rangeLabel = s.statsRange.label,
            summary = summary,
            topDevice = s.deviceStats.firstOrNull(),
        )
    }

    fun buildReceiptText(order: OrderRecord): String {
        val s = state.value
        val displayName = s.devices.firstOrNull { it.key == order.deviceKey }?.displayName ?: order.goodsName
        return OrderExport.toReceiptText(
            order = order,
            normalRate = s.normalPrice,
            hotRate = s.hotPrice,
            displayName = displayName,
        )
    }

    private fun recomputeAnalytics() {
        val s = state.value
        val records = s.orders
        val range = s.statsRange
        val rangeOrders = Stats.filter(records, range)
        val filtered = OrderFilter.filter(
            records = rangeOrders,
            query = s.orderSearchQuery,
            selectedDeviceKey = s.selectedDeviceFilterKey,
            devices = s.devices,
        )
        val todayHydration = HydrationInsights.computeToday(
            records = records,
            normalRate = s.normalPrice,
            hotRate = s.hotPrice,
            dailyGoalMl = s.dailyGoalMl,
            manualEntries = manualEntries,
        )
        val forecast = HydrationInsights.computeBalanceForecast(
            balance = s.balance,
            records = records,
            lowBalanceThresholdYuan = s.lowBalanceThresholdYuan,
        )
        val usageMap = HydrationInsights.deviceUsageMap(records, s.devices)
        val habit = HydrationInsights.computeHabit(records)

        _state.update {
            it.copy(
                rangeOrders = rangeOrders,
                filteredRangeOrders = filtered,
                statsSummary = Stats.summarize(rangeOrders, it.normalPrice, it.hotPrice),
                deviceStats = Stats.byDevice(rangeOrders, it.devices),
                weekTrend = Stats.last7Days(
                    records = records,
                    normalRate = it.normalPrice,
                    hotRate = it.hotPrice,
                ),
                todayHydration = todayHydration,
                manualEntriesToday = manualEntriesToday(),
                balanceForecast = forecast,
                deviceUsage = usageMap,
                habitSummary = habit,
            )
        }
        publishWidgetSnapshot()
    }

    /** 把当前余额与今日进度写成小组件快照（只写本机，不发网络请求）。 */
    private fun publishWidgetSnapshot() {
        val publisher = widgetPublisher ?: return
        val s = state.value
        val today = s.todayHydration
        runCatching {
            publisher.publish(
                WidgetSnapshot(
                    loggedIn = s.loggedIn,
                    ticketText = s.balance?.ticketText ?: "-",
                    pointsText = s.balance?.pointsText ?: "-",
                    todayMl = today?.todayEstimatedMl,
                    todayCount = today?.todayCount ?: 0,
                    goalMl = s.dailyGoalMl,
                    progress = today?.progress ?: 0f,
                    lowBalance = s.balanceForecast?.lowBalance == true,
                    updatedAt = s.balanceUpdatedAt ?: System.currentTimeMillis(),
                ),
            )
        }
    }

    private fun recomputeBalanceForecast() {
        val s = state.value
        val forecast = HydrationInsights.computeBalanceForecast(
            balance = s.balance,
            records = s.orders,
            lowBalanceThresholdYuan = s.lowBalanceThresholdYuan,
        )
        _state.update { it.copy(balanceForecast = forecast) }
    }

    // ---------- 设置 ----------

    fun setNormalPrice(value: Double) {
        settings.normalPricePerLiter = value
        _state.update { it.copy(normalPrice = value) }
        recomputeAnalytics()
    }

    fun setHotPrice(value: Double) {
        settings.hotPricePerLiter = value
        _state.update { it.copy(hotPrice = value) }
        recomputeAnalytics()
    }

    fun setShowWaterEstimate(value: Boolean) {
        settings.showWaterEstimate = value
        _state.update { it.copy(showWaterEstimate = value) }
    }

    fun setDailyGoalMl(ml: Int) {
        val clamped = ml.coerceIn(SettingsStore.MIN_DAILY_GOAL_ML, SettingsStore.MAX_DAILY_GOAL_ML)
        settings.dailyGoalMl = clamped
        _state.update { it.copy(dailyGoalMl = clamped) }
        recomputeAnalytics()
    }

    fun setLowBalanceThreshold(yuan: Double) {
        if (!yuan.isFinite() || yuan < 0.0) return
        val clamped = yuan.coerceIn(0.0, SettingsStore.MAX_LOW_BALANCE_THRESHOLD)
        settings.lowBalanceThresholdYuan = clamped
        _state.update { it.copy(lowBalanceThresholdYuan = clamped) }
        recomputeBalanceForecast()
    }

    fun setThemeMode(mode: Int) {
        settings.themeMode = mode
        _state.update { it.copy(themeMode = mode) }
    }

    fun setAfterPayConsent(value: Boolean) {
        if (!state.value.loggedIn) return
        if (!settings.canPersistAfterPayConsent) {
            emit(UiEvent.Error("当前登录缺少账号标识，请退出后重新登录再调整免密设置"))
            return
        }
        settings.afterPayConsented = value
        _state.update { it.copy(afterPayConsented = value) }
        emit(
            UiEvent.Message(
                if (value) "已同意使用先享后付通道" else "已关闭：接水时不再开通免密支付通道",
            ),
        )
    }

    fun setUsePoints(value: Boolean) {
        settings.usePoints = value
        _state.update { it.copy(usePoints = value) }
    }

    // ---------- 通知 ----------

    fun setNotifyDailyReminder(value: Boolean) {
        settings.notifyDailyReminder = value
        _state.update { it.copy(notifyDailyReminder = value) }
    }

    fun setReminderMinuteOfDay(minuteOfDay: Int) {
        val clamped = minuteOfDay.coerceIn(0, 24 * 60 - 1)
        settings.reminderMinuteOfDay = clamped
        _state.update { it.copy(reminderMinuteOfDay = clamped) }
    }

    fun setNotifyLowBalance(value: Boolean) {
        settings.notifyLowBalance = value
        _state.update { it.copy(notifyLowBalance = value) }
    }

    fun setNotifyPourAlerts(value: Boolean) {
        settings.notifyPourAlerts = value
        _state.update { it.copy(notifyPourAlerts = value) }
    }

    /**
     * 结算后余额跌破预警线时提醒。
     *
     * 只在结算后的余额刷新里调用：平时手动刷新也弹会变成骚扰。
     * 判重交给 [NotificationPolicy]，发不出去（无权限）时不记录时间戳，下次结算仍会尝试。
     */
    private fun maybeNotifyLowBalance() {
        val notifier = notifier ?: return
        if (!settings.notifyLowBalance) return
        val ticketYuan = state.value.balance?.ticketCents?.let { it / 100.0 } ?: return
        val threshold = state.value.lowBalanceThresholdYuan
        val now = System.currentTimeMillis()
        if (!NotificationPolicy.shouldSendLowBalance(
                ticketYuan = ticketYuan,
                thresholdYuan = threshold,
                lastAlertAt = settings.lastLowBalanceAlertAt,
                now = now,
            )
        ) {
            return
        }
        notifier.lowBalance(remainingYuan = ticketYuan, thresholdYuan = threshold)
        settings.lastLowBalanceAlertAt = now
    }

    private fun notifyPourCompleted(result: PourResult) {
        val notifier = notifier ?: return
        runCatching {
            notifier.pourCompleted(
                deviceName = result.deviceName,
                durationSeconds = result.durationSeconds,
                paidYuan = result.paidYuan,
            )
        }
    }

    /** 接水/补结算出错：仅在用户开启提醒时推送，且不因发通知失败而影响原有错误处理。 */
    private fun notifyPourAbnormal(deviceName: String, error: Throwable) {
        val notifier = notifier ?: return
        if (error is AppError.SessionExpired || error is AppError.AuthRequired) return
        runCatching { notifier.pourAbnormal(deviceName, errorText(error)) }
    }

    // ---------- 版本更新检测 ----------

    private fun autoCheckForUpdates() {
        viewModelScope.launch {
            if (!settings.autoCheckUpdate) return@launch
            val now = System.currentTimeMillis()
            val lastChecked = io { settings.lastUpdateCheckAt }
            if (lastChecked > 0L && now - lastChecked < AppUpdateChecker.AUTO_CHECK_INTERVAL_MS) {
                return@launch
            }
            try {
                val result = updateChecker.checkLatest()
                settings.lastUpdateCheckAt = System.currentTimeMillis()
                if (result is UpdateCheckResult.Available) {
                    val ignored = io { settings.ignoredUpdateTag }
                    val shouldNotify = result.update.tagName != ignored
                    if (state.value.availableUpdate?.tagName != result.update.tagName) {
                        discardPendingUpdate()
                    }
                    _state.update {
                        it.copy(
                            availableUpdate = result.update,
                            showUpdateBanner = shouldNotify,
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // 启动静默检测失败不打扰接水流程
            }
        }
    }

    fun checkForUpdates() {
        if (state.value.checkingUpdate) return
        viewModelScope.launch {
            _state.update { it.copy(checkingUpdate = true) }
            try {
                val result = updateChecker.checkLatest()
                settings.lastUpdateCheckAt = System.currentTimeMillis()
                when (result) {
                    is UpdateCheckResult.Available -> {
                        if (state.value.availableUpdate?.tagName != result.update.tagName) {
                            discardPendingUpdate()
                        }
                        _state.update {
                            it.copy(
                                availableUpdate = result.update,
                                showUpdateBanner = true,
                                showUpdateSheet = true,
                            )
                        }
                    }
                    is UpdateCheckResult.UpToDate -> {
                        _state.update {
                            it.copy(
                                availableUpdate = null,
                                showUpdateBanner = false,
                                showUpdateSheet = false,
                            )
                        }
                        emit(UiEvent.Message("当前已是最新版本 v${BuildConfig.VERSION_NAME}"))
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emit(UiEvent.Error(errorText(e)))
            } finally {
                _state.update { it.copy(checkingUpdate = false) }
            }
        }
    }

    fun openUpdateSheet() {
        if (state.value.availableUpdate != null) {
            _state.update { it.copy(showUpdateSheet = true) }
        } else {
            checkForUpdates()
        }
    }

    fun closeUpdateSheet() = _state.update { it.copy(showUpdateSheet = false) }

    fun dismissUpdateBanner() = _state.update { it.copy(showUpdateBanner = false) }

    fun ignoreCurrentUpdate() {
        val tag = state.value.availableUpdate?.tagName ?: return
        settings.ignoredUpdateTag = tag
        discardPendingUpdate()
        _state.update { it.copy(showUpdateBanner = false, showUpdateSheet = false) }
        emit(UiEvent.Message("已跳过 $tag 提示，后续可在设置中手动检查"))
    }

    // ---------- 应用内更新（下载 → 校验 → 交给系统安装器） ----------

    /**
     * 开始应用内下载。整个过程不离开应用：下载完成后校验包名/版本/签名，
     * 通过后由系统安装器弹窗完成覆盖安装（未 root 的应用无法跳过这一步）。
     */
    fun startUpdateDownload() {
        val update = state.value.availableUpdate ?: return
        if (state.value.updateDownloading) return
        val installer = updateInstaller
        if (installer == null) {
            emit(UiEvent.Error("当前环境不支持应用内更新，请改用浏览器下载"))
            return
        }
        if (update.apkDownloadUrl == null) {
            emit(UiEvent.Error("该版本未提供 APK 附件，请改用浏览器下载"))
            return
        }
        updateDownloadJob?.cancel()
        updateDownloadJob = launch {
            _state.update {
                it.copy(
                    updateDownloading = true,
                    updateProgress = 0,
                    updateDownloadedBytes = 0L,
                    updateTotalBytes = 0L,
                    updateError = null,
                    updateApkReady = false,
                    updateApkVersionName = null,
                )
            }
            try {
                val apk = installer.download(update) { progress: DownloadProgress ->
                    _state.update {
                        it.copy(
                            updateProgress = progress.percent,
                            updateDownloadedBytes = progress.downloadedBytes,
                            updateTotalBytes = progress.totalBytes,
                        )
                    }
                }
                pendingApk = apk
                _state.update {
                    it.copy(
                        updateDownloading = false,
                        updateProgress = 100,
                        updateApkReady = true,
                        updateApkVersionName = apk.versionName,
                        canInstallPackages = installer.canInstallPackages,
                    )
                }
                emit(UiEvent.Message("${update.tagName} 已下载并通过签名校验"))
            } catch (e: CancellationException) {
                _state.update {
                    it.copy(updateDownloading = false, updateProgress = 0, updateError = null)
                }
                emit(UiEvent.Message("已取消下载"))
                throw e
            } catch (e: Throwable) {
                _state.update {
                    it.copy(
                        updateDownloading = false,
                        updateProgress = 0,
                        updateError = errorText(e),
                    )
                }
                emit(UiEvent.Error(errorText(e)))
            } finally {
                updateDownloadJob = null
            }
        }
    }

    fun cancelUpdateDownload() {
        updateDownloadJob?.cancel()
        updateDownloadJob = null
    }

    /** 把已下载的安装包交给系统安装器；缺少授权时先引导用户去开」 */
    fun installPendingUpdate() {
        val installer = updateInstaller ?: return
        val apk = pendingApk
        if (apk == null) {
            startUpdateDownload()
            return
        }
        if (!installer.canInstallPackages) {
            _state.update { it.copy(canInstallPackages = false) }
            emit(UiEvent.RequiresInstallPermission(state.value.availableUpdate?.versionName ?: ""))
            return
        }
        if (installer.install(apk)) {
            emit(UiEvent.Message("已打开系统安装界面，按提示完成安装"))
        } else {
            emit(UiEvent.Error("无法启动系统安装程序，请改用浏览器下载"))
        }
    }

    /** 从系统设置返回时同步一次「安装未知应用」授权状态 */
    fun refreshInstallPermission() {
        val installer = updateInstaller ?: return
        val can = installer.canInstallPackages
        if (can != state.value.canInstallPackages) {
            _state.update { it.copy(canInstallPackages = can) }
        }
    }

    /** 丢弃已下载的安装包（跳过该版本、发现新版本、用户手动清理时） */
    fun discardPendingUpdate() {
        updateDownloadJob?.cancel()
        updateDownloadJob = null
        updateInstaller?.discard(pendingApk)
        pendingApk = null
        _state.update {
            it.copy(
                updateDownloading = false,
                updateProgress = 0,
                updateDownloadedBytes = 0L,
                updateTotalBytes = 0L,
                updateError = null,
                updateApkReady = false,
                updateApkVersionName = null,
            )
        }
    }

    fun setAutoCheckUpdate(enabled: Boolean) {
        settings.autoCheckUpdate = enabled
        _state.update { it.copy(autoCheckUpdate = enabled) }
    }

    fun clearOrders() = launch {
        if (!state.value.loggedIn || clearingOrders) return@launch
        if (state.value.syncingOrders || state.value.sessionBusy) {
            emit(UiEvent.Error("请等同步、接水或结算结束后再清空记录"))
            return@launch
        }
        clearingOrders = true
        try {
            repo.clearOrders()
            _state.update {
                it.copy(
                    orders = emptyList(),
                    orderSearchQuery = "",
                    selectedDeviceFilterKey = null,
                )
            }
            recomputeAnalytics()
            emit(UiEvent.Message("已清空本地记录"))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emit(UiEvent.Error(errorText(e)))
        } finally {
            clearingOrders = false
        }
    }

    // ---------- 内部工具 ----------

    private suspend fun loadLocal() {
        val orders = io { repo.localOrders() }
        val sessions = io { repo.sessions() }
        val devices = io { repo.decorate(recentDevices) }
        manualEntries = io { manualStore?.list(accountScope()).orEmpty() }
        _state.update {
            it.copy(
                orders = orders,
                sessions = sessions,
                devices = devices,
                defaultDeviceKey = settings.defaultDeviceKey,
            )
        }
        recomputeAnalytics()
    }

    // ---------- 手动补水（饮水机之外的饮水，只写本机） ----------

    fun addManualHydration(milliliters: Int) = launch {
        val store = manualStore ?: return@launch
        if (!state.value.loggedIn) return@launch
        val entry = io { store.add(accountScope(), milliliters) }
        if (entry == null) {
            emit(UiEvent.Error("未能保存补水记录，请检查存储空间后重试"))
            return@launch
        }
        manualEntries = io { store.list(accountScope()) }
        recomputeAnalytics()
        emit(UiEvent.Message("已记录 ${entry.milliliters} mL"))
    }

    fun removeManualHydration(id: Long) = launch {
        val store = manualStore ?: return@launch
        if (!state.value.loggedIn) return@launch
        val removed = io { store.remove(accountScope(), id) }
        if (!removed) {
            emit(UiEvent.Error("未能删除这条补水记录"))
            return@launch
        }
        manualEntries = io { store.list(accountScope()) }
        recomputeAnalytics()
        emit(UiEvent.Message("已删除一条补水记录"))
    }

    /** 今日（按本机时区）的手动补水记录，倒序展示 */
    private fun manualEntriesToday(): List<ManualHydrationEntry> {
        if (manualEntries.isEmpty()) return emptyList()
        val zone = ZoneId.systemDefault()
        val today = Instant.ofEpochMilli(System.currentTimeMillis()).atZone(zone).toLocalDate()
        return manualEntries
            .filter { it.id > 0L && Instant.ofEpochMilli(it.id).atZone(zone).toLocalDate() == today }
            .sortedByDescending { it.id }
    }

    private fun canUseSessionActions(): Boolean =
        state.value.loggedIn && !state.value.sessionBusy && !clearingOrders && pourJob?.isCompleted != false

    private suspend fun refreshSessions(): List<PourSession> {
        val sessions = io { repo.sessions() }
        _state.update { it.copy(sessions = sessions) }
        return sessions
    }

    private suspend fun refreshOrdersAndSessions(update: (UiState) -> UiState = { it }) {
        val (orders, sessions) = io { repo.localOrders() to repo.sessions() }
        _state.update { update(it).copy(orders = orders, sessions = sessions) }
        recomputeAnalytics()
    }

    private suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) { block() }

    private fun emit(event: UiEvent) {
        _events.tryEmit(event)
    }

    private fun errorText(e: Throwable): String = when (e) {
        is AppError -> e.message ?: "操作失败"
        else -> e.message ?: "未知错误"
    }

    private fun handleSessionError(e: Throwable) {
        recordDiagnostics(e)
        if (e is AppError.SessionExpired) {
            endSession("登录已过期，请重新登录")
        } else {
            emit(UiEvent.Error(errorText(e)))
        }
    }

    // ---------- 诊断 ----------

    /** 记录一条脱敏后的错误摘要；诊断不可用时静默跳过，绝不影响原有流程。 */
    private fun recordDiagnostics(e: Throwable) {
        val log = diagnostics ?: return
        runCatching {
            log.record(
                kind = e.javaClass.simpleName,
                code = (e as? AppError.Business)?.code,
                message = errorText(e),
            )
        }
    }

    /** 汇总诊断信息：协议版本、账号命名空间（脱敏）、结算闸门状态、最近错误码。 */
    fun buildDiagnosticsReport(notificationsAllowed: Boolean): DiagnosticsReport {
        val s = state.value
        val scope = runCatching { accountScope() }.getOrDefault(TokenStore.LEGACY_SCOPE)
        return DiagnosticsReport(
            appVersion = BuildConfig.VERSION_NAME,
            versionCode = BuildConfig.VERSION_CODE,
            buildType = BuildConfig.BUILD_TYPE,
            protocolVersion = ApiConfig.VERSION,
            apiHost = runCatching { java.net.URI(ApiConfig.BASE_URL).host }.getOrNull() ?: ApiConfig.BASE_URL,
            loggedIn = s.loggedIn,
            accountScopeMasked = DiagnosticsRedactor.maskScope(scope),
            afterPayConsented = s.afterPayConsented,
            usePoints = s.usePoints,
            orderCount = s.orders.size,
            manualEntryCount = manualEntries.size,
            sessions = s.sessions.map { session ->
                buildString {
                    append(session.deviceName)
                    append(" · ").append(session.phase.name)
                    append(" · 订单号").append(if (session.orderNo.isNullOrBlank()) "无" else "有")
                    append(" · 已提交结算").append(if (session.settlementStarted) "是" else "否")
                    append(" · 账单编号").append(if (session.settlementOrderId.isNullOrBlank()) "无" else "有")
                    if (session.settlementUncertain) append(" · 结算结果不明")
                    if (session.mayStillBeRunning()) append(" · 可能仍在出水")
                }
            },
            notificationsAllowed = notificationsAllowed,
            notifyDailyReminder = s.notifyDailyReminder,
            notifyLowBalance = s.notifyLowBalance,
            notifyPourAlerts = s.notifyPourAlerts,
            recentErrors = runCatching { diagnostics?.entries().orEmpty() }.getOrDefault(emptyList()),
        )
    }

    fun clearDiagnostics() {
        runCatching { diagnostics?.clear() }
        emit(UiEvent.Message("已清空诊断记录"))
    }

    private fun launch(block: suspend () -> Unit): Job = viewModelScope.launch(accountJob) { block() }

    class Factory(
        private val repo: WaterRepository,
        private val settings: SettingsStore,
        private val updateChecker: AppUpdateChecker = AppUpdateChecker(),
        private val manualStore: ManualHydrationStore? = null,
        private val accountScope: () -> String = { TokenStore.LEGACY_SCOPE },
        private val notifier: HydrationNotifier? = null,
        private val widgetPublisher: WidgetPublisher? = null,
        private val diagnostics: DiagnosticsLog? = null,
        private val updateInstaller: UpdateInstaller? = null,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            MainViewModel(
                repo,
                settings,
                updateChecker,
                manualStore,
                accountScope,
                notifier,
                widgetPublisher,
                diagnostics,
                updateInstaller,
            ) as T
    }
}
