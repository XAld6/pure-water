package com.water.pure.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.water.pure.data.AppError
import com.water.pure.data.BalanceData
import com.water.pure.data.DeviceItem
import com.water.pure.data.OrderRecord
import com.water.pure.data.PourResult
import com.water.pure.data.PourSession
import com.water.pure.data.PourStep
import com.water.pure.data.SettingsStore
import com.water.pure.data.Stats
import com.water.pure.data.WaterRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 底部导航页签 */
enum class Tab { Home, Stats, Settings }

/** 一次性事件：提示类信息走事件流，不污染持久状态 */
sealed interface UiEvent {
    data class Message(val text: String) : UiEvent
    data class Error(val text: String) : UiEvent
}

/** 接水运行态 */
data class PouringState(
    val deviceName: String,
    val step: PourStep = PourStep.FetchingSku,
    val elapsedSeconds: Long = 0L,
    val active: Boolean = true,
)

/** 完整 UI 状态（单一数据源） */
data class UiState(
    val tab: Tab = Tab.Home,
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
    val pouring: PouringState? = null,
    /** 未结算的接水会话（可能仍在出水，也可能中断待补结算） */
    val sessions: List<PourSession> = emptyList(),
    val settlingOrderNo: String? = null,
    val checkingSession: Boolean = false,
    val confirmDevice: DeviceItem? = null,
    val lastResult: PourResult? = null,
    val statsRange: Stats.Range = Stats.Range.MONTH,
    val statsSummary: Stats.Summary? = null,
    val deviceStats: List<Stats.DeviceStat> = emptyList(),
    val weekTrend: List<Stats.DayStat> = emptyList(),
    val normalPrice: Double = 0.2,
    val hotPrice: Double = 0.3,
    val showWaterEstimate: Boolean = true,
    val themeMode: Int = 0,
    val afterPayConsented: Boolean = false,
    val usePoints: Boolean = true,
    val aliasTarget: DeviceItem? = null,
)

class MainViewModel(
    private val repo: WaterRepository,
    private val settings: SettingsStore,
) : ViewModel() {

    private val _state = MutableStateFlow(
        UiState(
            // 只在构造时同步读一次登录态（避免「已登录却闪一下登录页」）；
            // 其余本地数据都在 IO 线程加载。
            loggedIn = repo.isLoggedIn(),
            normalPrice = settings.normalPricePerLiter,
            hotPrice = settings.hotPricePerLiter,
            showWaterEstimate = settings.showWaterEstimate,
            themeMode = settings.themeMode,
            afterPayConsented = settings.afterPayConsented,
            usePoints = settings.usePoints,
            defaultDeviceKey = settings.defaultDeviceKey,
        ),
    )
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<UiEvent> = _events.asSharedFlow()

    private var recentDevices: List<DeviceItem> = emptyList()
    private var accountJob = SupervisorJob(viewModelScope.coroutineContext[Job])
    private var stopConfirmation: CompletableDeferred<Unit>? = null
    private var pourJob: Job? = null

    init {
        viewModelScope.launch {
            loadLocal()
            if (state.value.loggedIn) {
                refreshAll()
                recoverSessions()
            }
        }
    }

    // ---------- 导航 ----------

    fun selectTab(tab: Tab) {
        _state.update { it.copy(tab = tab) }
        if (tab == Tab.Stats) recomputeStats()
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
            launch {
                val until = android.os.SystemClock.elapsedRealtime() + 60_000
                while (state.value.smsSeconds > 0) {
                    kotlinx.coroutines.delay(1000)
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
            _state.update { it.copy(loggedIn = true, code = "", phone = "") }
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
        if (state.value.pouring != null) {
            emit(UiEvent.Error("请先完成接水或停止等待，再退出账号"))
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
        recentDevices = emptyList()
        _state.update {
            UiState(
                tab = Tab.Settings,
                normalPrice = it.normalPrice,
                hotPrice = it.hotPrice,
                showWaterEstimate = it.showWaterEstimate,
                themeMode = it.themeMode,
                afterPayConsented = it.afterPayConsented,
                usePoints = it.usePoints,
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
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.update { it.copy(loadingDevices = false, devicesError = errorText(e)) }
            handleSessionError(e)
        }
    }

    fun refreshBalance() = launch {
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
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.update { it.copy(loadingBalance = false) }
            handleSessionError(e)
        }
    }

    fun syncOrders() = launch {
        if (!state.value.loggedIn || state.value.syncingOrders) return@launch
        _state.update { it.copy(syncingOrders = true) }
        try {
            val report = repo.syncOrders()
            val orders = io { repo.localOrders() }
            _state.update { it.copy(orders = orders, syncingOrders = false) }
            recomputeStats()
            emit(UiEvent.Message(report.message()))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.update { it.copy(syncingOrders = false) }
            handleSessionError(e)
        }
    }

    // ---------- 接水 ----------

    /** 用户点了「开始接水」：先做预检，再弹出确认面板 */
    fun requestPour(device: DeviceItem) {
        if (!state.value.loggedIn || state.value.pouring != null) return
        val blocking = state.value.sessions.firstOrNull {
            it.phase != PourSession.Phase.STOPPED_UNSETTLED && it.isFresh()
        }
        if (blocking != null) {
            emit(UiEvent.Error("「${blocking.deviceName}」的接水可能还没结束，请先在机旁确认停水"))
            return
        }
        val cents = state.value.balance?.ticketCents
        if (cents != null && cents <= 0L && !state.value.usePoints) {
            emit(UiEvent.Error("小票余额为 0 且已关闭积分抵扣，无法接水。请先到官方客户端充值"))
            return
        }
        _state.update { it.copy(confirmDevice = device) }
    }

    fun cancelConfirm() = _state.update { it.copy(confirmDevice = null) }

    /** 用户在确认面板点了「开始接水」 */
    fun confirmPour(allowAfterPay: Boolean, usePoints: Boolean) {
        val device = state.value.confirmDevice ?: return
        settings.afterPayConsented = allowAfterPay
        settings.usePoints = usePoints
        _state.update {
            it.copy(confirmDevice = null, afterPayConsented = allowAfterPay, usePoints = usePoints)
        }
        startPour(device.displayName) { onStep, onTick, confirm ->
            repo.pour(device, allowAfterPay, usePoints, onStep, onTick, confirm)
        }
    }

    private fun startPour(
        deviceName: String,
        block: suspend (
            onStep: suspend (PourStep) -> Unit,
            onTick: suspend (Long) -> Unit,
            confirmStopped: suspend () -> Unit,
        ) -> PourResult,
    ) {
        if (pourJob?.isCompleted == false) return
        pourJob = launch {
            _state.update { it.copy(pouring = PouringState(deviceName = deviceName)) }
            try {
                val result = block(
                    { step -> _state.update { s -> s.copy(pouring = s.pouring?.copy(step = step)) } },
                    { elapsed ->
                        _state.update { s -> s.copy(pouring = s.pouring?.copy(elapsedSeconds = elapsed)) }
                    },
                    {
                        val confirmation = CompletableDeferred<Unit>()
                        stopConfirmation = confirmation
                        try {
                            confirmation.await()
                        } finally {
                            stopConfirmation = null
                        }
                    },
                )
                val orders = io { repo.localOrders() }
                val sessions = io { repo.sessions() }
                _state.update {
                    it.copy(pouring = null, lastResult = result, orders = orders, sessions = sessions)
                }
                recomputeStats()
                refreshBalance()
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
                handleSessionError(e)
            }
        }
    }

    fun confirmStopped() {
        if (state.value.pouring?.step == PourStep.ConfirmStopped) stopConfirmation?.complete(Unit)
    }

    fun cancelPour() {
        pourJob?.cancel()
        pourJob = null
        _state.update { it.copy(pouring = null) }
        refreshSessions()
        emit(UiEvent.Message("已停止等待，设备可能仍在出水"))
    }

    // ---------- 未结算会话 ----------

    /**
     * 启动后恢复现场：
     *  - 仍有新鲜会话 → 直接恢复轮询（App 被杀时用户正等着接水）；
     *  - 其余会话 → 只读地向服务端确认是否已结算，绝不自动扣款。
     */
    private fun recoverSessions() = launch {
        val blocking = io { repo.blockingSession() }
        if (blocking != null && blocking.settleable && blocking.skuId != null) {
            startPour(blocking.deviceName) { onStep, onTick, confirm ->
                repo.resume(blocking, onStep, onTick, confirm)
            }
            return@launch
        }
        refreshSessions()
        state.value.sessions.filter { it.settleable }.forEach { session ->
            runCatching { repo.checkSessionSettled(session) }
        }
        refreshSessions()
        recomputeStats()
    }

    /** 用户主动补结算（真实扣款，必须用户点击） */
    fun settleSession(session: PourSession) = launch {
        _state.update { it.copy(settlingOrderNo = session.orderNo) }
        try {
            val result = repo.settleSession(session)
            val orders = io { repo.localOrders() }
            val sessions = io { repo.sessions() }
            _state.update {
                it.copy(settlingOrderNo = null, lastResult = result, orders = orders, sessions = sessions)
            }
            recomputeStats()
            refreshBalance()
            emit(UiEvent.Message("补结算完成，账单已保存"))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.update { it.copy(settlingOrderNo = null) }
            refreshSessions()
            handleSessionError(e)
        }
    }

    /** 只读核对：服务端是否已经有这笔订单 */
    fun checkSession(session: PourSession) = launch {
        _state.update { it.copy(checkingSession = true) }
        try {
            val settled = repo.checkSessionSettled(session)
            val orders = io { repo.localOrders() }
            val sessions = io { repo.sessions() }
            _state.update { it.copy(checkingSession = false, orders = orders, sessions = sessions) }
            recomputeStats()
            emit(
                UiEvent.Message(
                    if (settled) "服务端已有这笔订单，已自动核对" else "服务端还没有这笔订单；若已停水可点「补结算」",
                ),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.update { it.copy(checkingSession = false) }
            handleSessionError(e)
        }
    }

    /** 用户确认「我已在机旁核对」，仅结束本地提示，不结算 */
    fun abandonSession(session: PourSession) = launch {
        runCatching { repo.abandonSession(session) }
        refreshSessions()
        emit(UiEvent.Message("已解除提醒。若设备仍在出水，请在官方客户端处理"))
    }

    fun dismissResult() = _state.update { it.copy(lastResult = null) }

    // ---------- 设备管理 ----------

    fun openAliasDialog(device: DeviceItem) = _state.update { it.copy(aliasTarget = device) }

    fun closeAliasDialog() = _state.update { it.copy(aliasTarget = null) }

    fun saveAlias(device: DeviceItem, alias: String) = launch {
        settings.setAlias(device.key, alias.ifBlank { null })
        val devices = io { repo.decorate(recentDevices) }
        _state.update { it.copy(aliasTarget = null, devices = devices) }
        emit(UiEvent.Message(if (alias.isBlank()) "已恢复默认名称" else "已保存别名"))
    }

    fun setDefaultDevice(device: DeviceItem) = launch {
        settings.defaultDeviceKey = device.key
        val devices = io { repo.decorate(recentDevices) }
        _state.update { it.copy(defaultDeviceKey = device.key, devices = devices) }
        emit(UiEvent.Message("默认设备已置顶"))
    }

    fun removeDevice(device: DeviceItem) = launch {
        settings.removeManualDevice(device.key)
        val devices = io { repo.decorate(recentDevices) }
        _state.update { it.copy(devices = devices, defaultDeviceKey = settings.defaultDeviceKey) }
        emit(UiEvent.Message("已移除「${device.displayName}」"))
    }

    // ---------- 扫码 ----------

    fun onScanResult(raw: String) = launch {
        if (!state.value.loggedIn) return@launch
        try {
            val device = repo.scanDevice(raw.trim())
            settings.addManualDevice(device)
            val devices = io { repo.decorate(recentDevices) }
            _state.update { it.copy(devices = devices) }
            emit(UiEvent.Message("已添加：${device.displayName}"))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleSessionError(e)
        }
    }

    // ---------- 统计 ----------

    fun setStatsRange(range: Stats.Range) {
        _state.update { it.copy(statsRange = range) }
        recomputeStats()
    }

    private fun recomputeStats() {
        val records = state.value.orders
        val range = state.value.statsRange
        val filtered = Stats.filter(records, range)
        _state.update {
            it.copy(
                rangeOrders = filtered,
                statsSummary = Stats.summarize(filtered, it.normalPrice, it.hotPrice),
                deviceStats = Stats.byDevice(filtered),
                weekTrend = Stats.last7Days(records),
            )
        }
    }

    // ---------- 设置 ----------

    fun setNormalPrice(value: Double) {
        settings.normalPricePerLiter = value
        _state.update { it.copy(normalPrice = value) }
        recomputeStats()
    }

    fun setHotPrice(value: Double) {
        settings.hotPricePerLiter = value
        _state.update { it.copy(hotPrice = value) }
        recomputeStats()
    }

    fun setShowWaterEstimate(value: Boolean) {
        settings.showWaterEstimate = value
        _state.update { it.copy(showWaterEstimate = value) }
    }

    fun setThemeMode(mode: Int) {
        settings.themeMode = mode
        _state.update { it.copy(themeMode = mode) }
    }

    fun setAfterPayConsent(value: Boolean) {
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

    fun clearOrders() = launch {
        if (state.value.syncingOrders) {
            emit(UiEvent.Error("订单正在同步，请在同步后清空"))
            return@launch
        }
        runCatching { repo.clearOrders() }
            .onFailure {
                emit(UiEvent.Error(errorText(it)))
                return@launch
            }
        _state.update { it.copy(orders = emptyList()) }
        recomputeStats()
        emit(UiEvent.Message("已清空本地记录"))
    }

    // ---------- 内部工具 ----------

    private suspend fun loadLocal() {
        val orders = io { repo.localOrders() }
        val sessions = io { repo.sessions() }
        val devices = io { repo.decorate(recentDevices) }
        _state.update {
            it.copy(
                orders = orders,
                sessions = sessions,
                devices = devices,
                defaultDeviceKey = settings.defaultDeviceKey,
            )
        }
        recomputeStats()
    }

    private fun refreshSessions() = launch {
        val sessions = io { repo.sessions() }
        _state.update { it.copy(sessions = sessions) }
    }

    private suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) { block() }

    private fun emit(event: UiEvent) {
        _events.tryEmit(event)
    }

    private fun errorText(e: Throwable): String = when (e) {
        is AppError -> e.message ?: "操作失败"
        else -> e.message ?: "未知错误"
    }

    /** 会话失效时自动登出并提示 */
    private fun handleSessionError(e: Throwable) {
        if (e is AppError.SessionExpired) {
            endSession("登录已过期，请重新登录")
        } else {
            emit(UiEvent.Error(errorText(e)))
        }
    }

    private fun launch(block: suspend () -> Unit): Job = viewModelScope.launch(accountJob) { block() }

    class Factory(
        private val repo: WaterRepository,
        private val settings: SettingsStore,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            MainViewModel(repo, settings) as T
    }
}
