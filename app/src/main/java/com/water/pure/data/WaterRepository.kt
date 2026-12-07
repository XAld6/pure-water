package com.water.pure.data

import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.JsonElement
import com.google.gson.Strictness
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import retrofit2.HttpException
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit

/**
 * 业务编排层。
 *
 * 相比原项目的改进：
 * 1. 移除 HttpLoggingInterceptor —— 彻底杜绝 Token 落入 logcat
 * 2. 接水轮询增加总时长保护与失败重试，避免无限循环耗尽电量/流量
 * 3. 错误信息人话化 —— 用户看到的是「网络不可用」而非 `java.net.SocketTimeoutException`
 * 4. 接水耗时本地计时，为消费统计提供数据
 * 5. **接水会话可恢复、可补结算** —— 早期只记设备名，中断后既不知道是哪笔订单，
 *    又会永久锁死后续接水；现在会话带订单号，重启后能恢复轮询或补结算
 * 6. **先享后付（免密支付）改为明示同意** —— 不再静默替用户开通资金通道
 */
class WaterRepository(
    private val tokenStore: TokenStore,
    private val orderStore: OrderStore,
    private val sessionStore: PourSessionStore,
    private val settings: SettingsStore,
) {

    private val settlementGate = SettlementGate(sessionStore)

    /**
     * 网络栈懒加载：OkHttp / Retrofit / Gson 的构造推迟到首次真正发请求时。
     *
     * 为什么要懒加载？
     * - 构造过程若抛异常（曾因 Moshi 依赖 kotlin-reflect 在 R8 下崩溃），
     *   会在 Application.onCreate 阶段导致「打开即黑屏闪退」；
     * - 懒加载后，构造失败只在用户实际点「登录」时才暴露，
     *   且此时 App 已经启动，能显示可读的错误提示。
     */
    private val api: WaterApi by lazy {
        val client = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .followRedirects(false)
            .followSslRedirects(false)
            .addInterceptor(HeaderInterceptor())
            .build()

        Retrofit.Builder()
            .baseUrl(ApiConfig.BASE_URL)
            .client(client)
            .addConverterFactory(GsonConverterFactory.create(lenientGson))
            .build()
            .create(WaterApi::class.java)
    }

    // ---------- 账号 ----------

    fun isLoggedIn(): Boolean = tokenStore.hasToken()

    fun logout() = tokenStore.clear()

    suspend fun sendCode(phone: String) = guard {
        require(phone.isNotBlank()) { "请输入手机号" }
        require(phone.length == 11) { "手机号格式不正确" }
        api.sendCode(phone = phone).ensureSuccess()
    }

    suspend fun login(phone: String, code: String): String = guard {
        require(phone.matches(Regex("[0-9]{11}")) && code.matches(Regex("[0-9]{4,6}"))) {
            "请填写 11 位手机号和 4–6 位验证码"
        }
        val token = api.login(phone = phone, verify = code).requireData().token
            ?: error("登录成功但未返回凭证，请重试")
        val scope = tokenStore.scopeFor(phone)
        tokenStore.saveToken(token, scope)
        // 旧版本的别名/扫码设备/默认设备没有账号隔离，登录后迁移到当前账号
        settings.migrateLegacy(scope)
        token
    }

    suspend fun balance(): BalanceData = guard {
        api.balance(requireToken()).requireData()
    }

    // ---------- 设备 ----------

    suspend fun devices(): List<DeviceItem> = guard {
        api.latestUsed(token = requireToken()).requireData()
    }

    /** 扫码解析设备 */
    suspend fun scanDevice(nqt: String): DeviceItem = guard {
        require(nqt.isNotBlank()) { "二维码内容为空" }
        val data = api.scan(nqt = nqt, token = requireToken()).requireData()
        require(!data.id.isNullOrBlank()) { "二维码未返回设备编号" }
        require(data.categoryCode == null || data.categoryCode == ApiConfig.CATEGORY_WATER) { "请扫描饮水设备" }
        DeviceItem(
            goodsId = data.id,
            goodsName = data.categoryName ?: "扫码设备",
            id = data.id,
        )
    }

    /** 合并别名与手动设备，返回可直接展示的列表 */
    fun decorate(devices: List<DeviceItem>): List<DeviceItem> {
        val manualKeys = settings.manualDevices()
        return (devices + manualKeys.map(settings::manualDevice))
            .filter { !it.goodsId.isNullOrBlank() || !it.id.isNullOrBlank() }
            .distinctBy { it.key }
            .map {
                it.copy(
                    alias = settings.alias(it.key),
                    manual = it.key in manualKeys,
                )
            }
            .sortedByDescending { it.key == settings.defaultDeviceKey }
    }

    // ---------- 接水核心流程 ----------

    /**
     * 启动设备并等待接水结束。
     *
     * @param allowAfterPay 用户是否同意使用「先享后付 / 小额免密支付」通道。
     *        只有同意时才调用 `addUserAfterPayChannel` —— 这是资金授权，不能静默代办。
     * @param usePoints 是否使用积分抵扣
     */
    suspend fun pour(
        device: DeviceItem,
        allowAfterPay: Boolean,
        usePoints: Boolean,
        onStep: suspend (PourStep) -> Unit,
        onTick: suspend (Long) -> Unit,
        confirmStopped: suspend () -> Unit,
        onWeakEvidence: suspend () -> Unit = {},
    ): PourResult = guard {
        val scope = tokenStore.scope
        val token = requireToken()
        val goodsId = device.key.takeIf { it.isNotBlank() } ?: error("该设备缺少标识，无法启动")
        disk { sessionStore.requireNoActive(scope) }

        onStep(PourStep.FetchingSku)
        val skuId = api.skus(goodsId = goodsId, token = token).requireData()
            .firstOrNull()?.skuId?.takeIf { it.isNotBlank() } ?: error("未获取到设备规格")

        onStep(PourStep.FetchingImei)
        val imei = api.details(goodsId = goodsId, token = token).requireData().imei
            ?: error("未获取到设备硬件标识")

        onStep(PourStep.CheckingRisk)
        api.checkIntegralRisk(token).ensureSuccess()
        if (allowAfterPay) {
            api.enableAfterPay(token = token).ensureSuccess()
        }
        api.checkLocation(imei = imei, token = token).ensureSuccess()

        onStep(PourStep.Unlocking)
        // 即使超时、取消或没拿到订单号，设备也可能已启动，保留 STARTING 待核对。
        val session = disk { sessionStore.begin(scope, device.key, device.displayName) }
        val orderNo = api.unlock(
            skuId = skuId,
            promotions = Promotions.build(usePoints),
            token = token,
        ).requireData().orderNo?.takeIf { it.isNotBlank() } ?: error("设备未返回订单号，请到机旁核对")
        withContext(NonCancellable + Dispatchers.IO) {
            sessionStore.attachOrder(scope, session.localId, orderNo, skuId)
        }

        onStep(PourStep.Running)
        val monitor = PourMonitor(orderNo)
        val observation = awaitStop(monitor, skuId, token, initialElapsedSeconds = 0L, onTick = onTick)
        withContext(NonCancellable + Dispatchers.IO) {
            sessionStore.markStopped(scope, session.localId, observation.durationSeconds)
        }
        if (observation.weakEvidence) onWeakEvidence()

        onStep(PourStep.ConfirmStopped)
        val confirmed = withTimeoutOrNull(CONFIRM_TIMEOUT_MS) { confirmStopped() } != null

        onStep(PourStep.Settling)
        val result = settle(
            scope = scope,
            localId = session.localId,
            token = token,
            autoConfirmed = !confirmed,
            deviceName = device.goodsName?.takeIf { it.isNotBlank() },
            onStep = onStep,
        )
        onStep(PourStep.Done)
        result
    }

    /**
     * 恢复一次仍在进行中的接水（App 被杀 / 切后台后重新打开）。
     *
     * 只有新鲜且有订单号与规格的运行中会话才能恢复。
     */
    suspend fun resume(
        session: PourSession,
        onStep: suspend (PourStep) -> Unit,
        onTick: suspend (Long) -> Unit,
        confirmStopped: suspend () -> Unit,
        onWeakEvidence: suspend () -> Unit = {},
    ): PourResult = guard {
        val scope = tokenStore.scope
        val token = requireToken()
        val current = disk { sessionStore.find(scope, session.localId) }
            ?.takeIf { it.phase == PourSession.Phase.RUNNING && it.mayStillBeRunning() }
            ?: error("这笔接水会话已变化，请刷新后再试")
        val orderNo = current.orderNo ?: error("缺少订单号，无法恢复这次接水")
        val skuId = current.skuId ?: error("缺少设备规格，无法恢复这次接水")
        val initialElapsed = if (current.startedAt > 0L) {
            ((System.currentTimeMillis() - current.startedAt) / 1000L).coerceIn(0L, MAX_POUR_SECONDS)
        } else {
            current.durationSeconds.coerceAtLeast(0L)
        }

        onStep(PourStep.Running)
        val monitor = PourMonitor(orderNo)
        val observation = awaitStop(monitor, skuId, token, initialElapsedSeconds = initialElapsed, onTick = onTick)
        withContext(NonCancellable + Dispatchers.IO) {
            sessionStore.markStopped(scope, current.localId, observation.durationSeconds)
        }
        if (observation.weakEvidence) onWeakEvidence()

        onStep(PourStep.ConfirmStopped)
        val confirmed = withTimeoutOrNull(CONFIRM_TIMEOUT_MS) { confirmStopped() } != null

        onStep(PourStep.Settling)
        val result = settle(
            scope = scope,
            localId = current.localId,
            token = token,
            autoConfirmed = !confirmed,
            onStep = onStep,
        )
        onStep(PourStep.Done)
        result
    }

    /**
     * 用户主动补结算一笔未结算的接水。
     *
     * 结算动作会真实扣款，因此必须由用户点击触发，不能自动执行。
     */
    suspend fun settleSession(session: PourSession): PourResult = guard {
        val scope = tokenStore.scope
        val token = requireToken()
        settle(scope, session.localId, token, autoConfirmed = false)
    }

    /** 只读核对最近订单；没查到不代表没有结算。 */
    suspend fun reconcileSessions(sessions: List<PourSession>): Set<String> = guard {
        val scope = tokenStore.scope
        val targets = sessions.mapTo(HashSet()) { it.localId }
        val candidates = disk {
            sessionStore.sessions(scope).filter {
                it.localId in targets && it.settleable && !it.mayStillBeRunning()
            }
        }
        if (candidates.isEmpty()) return@guard emptySet()
        val token = requireToken()
        val rows = parseOrderList(api.orderList(page = 1, token = token).requireData()).items
            .filter { !it.orderNo.isNullOrBlank() }
            .associateBy { it.orderNo }
        val matched = candidates.mapNotNull { candidate ->
            rows[candidate.orderNo]?.let { summary ->
                val base = summary.toRecord()
                val enriched = base.copy(
                    deviceKey = candidate.deviceKey.ifBlank { base.deviceKey },
                    goodsName = base.goodsName.takeUnless { it == "饮水设备" } ?: candidate.deviceName,
                    durationSeconds = candidate.durationSeconds.coerceAtLeast(base.durationSeconds),
                )
                candidate.localId to enriched
            }
        }
        // 列表只能证明有订单记录，不能证明已支付，也不应丢掉读取账单所需的会话。
        disk { orderStore.merge(scope, matched.map { it.second }) }
        matched.mapTo(mutableSetOf()) { it.first }
    }

    /** 轮询直到设备停止工作，返回本次接水耗时（秒）与是否依赖弱证据 */
    private suspend fun awaitStop(
        monitor: PourMonitor,
        skuId: String,
        token: String,
        initialElapsedSeconds: Long = 0L,
        onTick: suspend (Long) -> Unit,
    ): StopObservation {
        val baseSeconds = initialElapsedSeconds.coerceAtLeast(0L)
        if (baseSeconds > 0L) onTick(baseSeconds)
        val startedAt = android.os.SystemClock.elapsedRealtime()
        while (true) {
            delay(POLL_INTERVAL_MS)
            val elapsed = baseSeconds + (android.os.SystemClock.elapsedRealtime() - startedAt) / 1000L
            onTick(elapsed)

            val status = try {
                api.sync(skuId = skuId, token = token).requireData()
            } catch (e: IOException) {
                null
            }
            when (monitor.observe(status?.workStatus, status?.identify)) {
                PourMonitor.Decision.READY_TO_CONFIRM ->
                    return StopObservation(elapsed, monitor.isWeakEvidence)
                PourMonitor.Decision.CHECK_AT_DEVICE ->
                    error("长时间无法确认设备状态，请到机旁核对是否已停水")
                PourMonitor.Decision.WAIT -> {
                    // 仅当设备仍未观测到停水时触发 10 分钟超时；若已进入停水计数（例如第 11–14 分钟重开恢复），
                    // 允许完成最后 2–3 次确认，避免把已停水会话误卡在 RUNNING。
                    if (shouldTimeoutWait(elapsed, monitor.stoppedStreak())) {
                        error("接水已超过 ${MAX_POUR_SECONDS / 60} 分钟，已停止等待。请到设备旁确认出水状态")
                    }
                }
            }
        }
    }

    /** 结算 + 落盘 + 结束会话 */
    private suspend fun settle(
        scope: String,
        localId: String,
        token: String,
        autoConfirmed: Boolean,
        deviceName: String? = null,
        onStep: suspend (PourStep) -> Unit = {},
    ): PourResult {
        val (session, orderId) = settlementGate.bill(scope, localId) { orderNo ->
            api.createAfterPay(orderNo = orderNo, token = token).requireData().orderId
        }
        val orderNo = checkNotNull(session.orderNo)
        onStep(PourStep.LoadingDetail)
        val detail = api.orderDetail(orderId = orderId, token = token).requireData()

        val result = PourResult(
            orderNo = orderNo,
            orderId = orderId,
            deviceKey = session.deviceKey,
            deviceName = deviceName ?: session.deviceName,
            payPrice = detail.payPrice,
            originPrice = detail.tradeOrderItem.orEmpty().firstOrNull()?.originPrice ?: "-",
            ticketCost = detail.promotionList.orEmpty()
                .firstOrNull { it.promotionType == Promotions.PROMO_TICKET }?.discountAmount ?: "-",
            integralCost = detail.promotionList.orEmpty()
                .firstOrNull { it.promotionType == Promotions.PROMO_INTEGRAL }?.discountAmount ?: "-",
            otherPromotions = detail.promotionList.orEmpty()
                .filter {
                    it.promotionType != Promotions.PROMO_TICKET &&
                        it.promotionType != Promotions.PROMO_INTEGRAL
                }
                .map { PromotionSummary(it.promotionType, it.discountAmount) },
            completedAt = System.currentTimeMillis(),
            durationSeconds = session.durationSeconds,
            autoConfirmed = autoConfirmed,
        )

        withContext(NonCancellable + Dispatchers.IO) {
            if (!orderStore.add(scope, result.toRecord())) {
                throw AppError.Business("账单已生成，但本地保存失败，可重试读取账单或在统计页同步")
            }
            sessionStore.resolve(scope, localId)
        }
        return result
    }

    // ---------- 订单 ----------

    fun localOrders(): List<OrderRecord> =
        if (isLoggedIn()) orderStore.list(tokenStore.scope) else emptyList()

    /** 从服务端拉取历史订单并与本地合并，解决换机后记录丢失 */
    suspend fun syncOrders(): SyncReport = guard {
        val scope = tokenStore.scope
        val token = requireToken()
        val summaries = linkedMapOf<String, OrderSummary>()
        var skipped = 0
        for (page in 1..25) {
            val raw = api.orderList(page = page, token = token).requireData()
            val parsed = parseOrderList(raw)
            skipped += parsed.skippedRows
            val rows = parsed.items
            val before = summaries.size
            for (row in rows) {
                val number = row.orderNo
                if (number.isNullOrBlank()) skipped++ else summaries.putIfAbsent(number, row)
            }
            if (rows.size + parsed.skippedRows < 20 || summaries.size == before) break
        }
        val records = summaries.values.map { it.toRecord() }
        SyncReport(
            added = disk { orderStore.merge(scope, records) },
            skipped = skipped,
            unknownTime = records.count { it.timeUnknown },
        )
    }

    // ---------- 会话 ----------

    fun sessions(): List<PourSession> =
        if (isLoggedIn()) sessionStore.sessions(tokenStore.scope) else emptyList()

    /** 用户确认「我已核对」，结束会话（不结算） */
    suspend fun abandonSession(session: PourSession) {
        val scope = tokenStore.scope
        disk { sessionStore.resolve(scope, session.localId) }
    }

    suspend fun clearOrders() {
        val scope = tokenStore.scope
        disk { orderStore.clear(scope) }
    }

    // ---------- 内部工具 ----------

    private suspend fun <T> disk(block: () -> T): T = withContext(Dispatchers.IO) { block() }

    private fun requireToken(): String = tokenStore.readToken()
        ?: throw AppError.AuthRequired

    /** 统一异常处理：把技术异常翻译成用户可读的中文 */
    private inline fun <T> guard(block: () -> T): T = try {
        block()
    } catch (e: CancellationException) {
        // 【关键】必须原样抛出。
        // CancellationException 继承自 IllegalStateException，若不单独处理，
        // 会被下面的分支捕获并转成业务异常，导致「停止接水」失效、轮询继续跑。
        throw e
    } catch (e: AppError) {
        throw e
    } catch (e: SocketTimeoutException) {
        throw AppError.Network("连接超时，请检查网络")
    } catch (e: IOException) {
        throw AppError.Network("网络不可用，请检查网络连接")
    } catch (e: com.google.gson.JsonParseException) {
        throw AppError.Business("服务返回数据格式异常，请稍后再试")
    } catch (e: HttpException) {
        if (e.code() == 401) throw AppError.SessionExpired
        throw AppError.Network("服务异常（${e.code()}），请稍后重试")
    } catch (e: IllegalArgumentException) {
        throw AppError.Business(e.message ?: "参数错误")
    } catch (e: IllegalStateException) {
        throw AppError.Business(e.message ?: "操作失败")
    }

    private data class StopObservation(
        val durationSeconds: Long,
        val weakEvidence: Boolean,
    )

    companion object {
        /** 轮询间隔 */
        const val POLL_INTERVAL_MS = 1000L

        /** 单次接水最长等待时间（秒） */
        const val MAX_POUR_SECONDS = 600L

        /** 等待用户「已停水」确认的最长时间，超时后自动继续结算，避免流程卡死 */
        const val CONFIRM_TIMEOUT_MS = 90_000L

        // 使用 Gson + LenientTypeAdapterFactory：无需 kotlin-reflect，R8 混淆后稳定，
        // 同时容忍服务端返回数字/布尔/空对象等不一致字段。
        internal val lenientGson: Gson by lazy {
            GsonBuilder()
                .setStrictness(Strictness.LENIENT)
                .registerTypeAdapterFactory(LenientTypeAdapterFactory())
                .create()
        }

        internal fun shouldTimeoutWait(elapsedSeconds: Long, stoppedStreak: Int): Boolean =
            elapsedSeconds > MAX_POUR_SECONDS && stoppedStreak == 0

        /**
         * 兼容解析订单列表（逐行容错，单行脏数据不打断整次同步）。
         *
         * 服务端 `data` 字段结构不稳定，可能是数组或包着 items/records/list/rows/data 的对象。
         */
        internal fun parseOrderList(element: JsonElement?): ParsedOrderList {
            if (element == null || element.isJsonNull) return ParsedOrderList(emptyList(), 0)
            val array = when {
                element.isJsonArray -> element.asJsonArray
                element.isJsonObject -> {
                    val obj = element.asJsonObject
                    listOf("items", "records", "list", "rows", "data")
                        .firstNotNullOfOrNull { key ->
                            obj.get(key)?.takeIf { it.isJsonArray }?.asJsonArray
                        }
                        ?: error("无法识别订单列表格式")
                }
                else -> error("无法识别订单列表格式")
            }

            val items = mutableListOf<OrderSummary>()
            var skippedRows = 0
            for (item in array) {
                val parsed = if (item != null && item.isJsonObject) {
                    runCatching { lenientGson.fromJson(item, OrderSummary::class.java) }.getOrNull()
                } else {
                    null
                }
                if (parsed != null) items += parsed else skippedRows++
            }
            return ParsedOrderList(items, skippedRows)
        }
    }
}

internal data class ParsedOrderList(
    val items: List<OrderSummary>,
    val skippedRows: Int,
)

/** 服务端订单摘要 → 本地记录 */
private fun OrderSummary.toRecord(): OrderRecord {
    val number = orderNo.orEmpty()
    val time = BillingValues.serverTime(createTime)
    return OrderRecord(
        orderNo = number,
        orderId = id?.takeIf { it.isNotBlank() } ?: number,
        deviceKey = machineName.orEmpty(),
        goodsName = machineName?.takeIf { it.isNotBlank() } ?: "饮水设备",
        payPrice = payPrice,
        originPrice = "-",
        ticketCost = "-",
        integralCost = "-",
        completedAt = time ?: 0L,
        timeUnknown = time == null,
    )
}

/** 接水结果 → 本地记录 */
private fun PourResult.toRecord(): OrderRecord = OrderRecord(
    orderNo = orderNo,
    orderId = orderId,
    deviceKey = deviceKey,
    goodsName = deviceName,
    payPrice = payPrice,
    originPrice = originPrice,
    ticketCost = ticketCost,
    integralCost = integralCost,
    otherPromotions = otherPromotions,
    completedAt = completedAt,
    durationSeconds = durationSeconds,
)

data class SyncReport(val added: Int, val skipped: Int, val unknownTime: Int = 0) {
    fun message(): String {
        val result = if (added == 0) "订单已核对，没有新增记录" else "已新增 $added 条记录"
        val notes = buildList {
            if (skipped > 0) add("$skipped 条异常或缺少订单号")
            if (unknownTime > 0) add("$unknownTime 条时间未知（已保留）")
        }
        return if (notes.isEmpty()) result else "$result，${notes.joinToString("，")}"
    }
}

/** 接水流程阶段 */
enum class PourStep(val label: String) {
    FetchingSku("正在获取设备规格"),
    FetchingImei("正在校验设备"),
    CheckingRisk("正在校验账户状态"),
    Unlocking("正在启动设备"),
    Running("正在接水"),
    ConfirmStopped("请在机旁确认已停水"),
    Settling("正在结算"),
    LoadingDetail("正在生成账单"),
    Done("完成"),
}

/** 面向用户的错误类型 */
sealed class AppError(message: String) : Exception(message) {
    object AuthRequired : AppError("请先登录")
    object SessionExpired : AppError("登录已过期，请重新登录")
    class Network(message: String) : AppError(message)

    /**
     * 服务端业务失败。
     *
     * [code] 是服务端返回的业务码（如 2 = 未登录），诊断页据此展示「最近错误码」，
     * 方便用户反馈时一次性给出可定位的信息；本地构造的失败没有码。
     */
    class Business(message: String, val code: Int? = null) : AppError(message)
}
