package com.water.pure.data

import com.google.gson.GsonBuilder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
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

        // 使用 Gson：无需 kotlin-reflect，R8 混淆后依然稳定。
        // 注册容错适配器：服务端返回体结构不一致时（null/空对象/空数组/数字当字符串）
        // 不应导致解析失败 —— 这会表现为「点获取验证码没反应」。
        val gson = GsonBuilder()
            .setLenient()
            .registerTypeAdapterFactory(LenientTypeAdapterFactory())
            .create()

        Retrofit.Builder()
            .baseUrl(ApiConfig.BASE_URL)
            .client(client)
            .addConverterFactory(GsonConverterFactory.create(gson))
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
    ): PourResult = guard {
        val scope = tokenStore.scope
        val token = requireToken()
        val goodsId = device.key.takeIf { it.isNotBlank() } ?: error("该设备缺少标识，无法启动")

        onStep(PourStep.FetchingSku)
        val skuId = api.skus(goodsId = goodsId, token = token).requireData()
            .firstOrNull()?.skuId ?: error("未获取到设备规格")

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
        // 会话必须先落盘：解锁请求一旦发出，就可能已经在设备上生效
        sessionStore.begin(scope, device.key, device.displayName)
        val orderNo = try {
            val unlock = api.unlock(
                skuId = skuId,
                promotions = Promotions.build(usePoints),
                token = token,
            ).requireData()
            val number = unlock.orderNo ?: error("设备未返回订单号")
            sessionStore.attachOrder(scope, number, skuId)
            number
        } catch (e: Throwable) {
            // 解锁失败：会话不再阻塞后续接水，但保留提示供用户核对
            sessionStore.markStopped(scope)
            throw e
        }

        onStep(PourStep.Running)
        val monitor = PourMonitor(orderNo)
        val durationSeconds = awaitStop(monitor, skuId, token, onTick)
        sessionStore.markStopped(scope, durationSeconds)

        onStep(PourStep.ConfirmStopped)
        val confirmed = withTimeoutOrNull(CONFIRM_TIMEOUT_MS) { confirmStopped() } != null

        onStep(PourStep.Settling)
        val result = settle(
            scope = scope,
            orderNo = orderNo,
            deviceKey = device.key,
            deviceName = device.goodsName?.takeIf { it.isNotBlank() } ?: "饮水设备",
            durationSeconds = durationSeconds,
            token = token,
            autoConfirmed = !confirmed,
        )
        onStep(PourStep.Done)
        result
    }

    /**
     * 恢复一次仍在进行中的接水（App 被杀 / 切后台后重新打开）。
     *
     * 只有「会话仍然新鲜 + 已知订单号与规格」才能恢复；否则应走 [settleSession]。
     */
    suspend fun resume(
        session: PourSession,
        onStep: suspend (PourStep) -> Unit,
        onTick: suspend (Long) -> Unit,
        confirmStopped: suspend () -> Unit,
    ): PourResult = guard {
        val scope = tokenStore.scope
        val token = requireToken()
        val orderNo = session.orderNo ?: error("缺少订单号，无法恢复这次接水")
        val skuId = session.skuId ?: error("缺少设备规格，无法恢复这次接水")

        onStep(PourStep.Running)
        val monitor = PourMonitor(orderNo)
        val durationSeconds = awaitStop(monitor, skuId, token, onTick)
        sessionStore.markStopped(scope, durationSeconds)

        onStep(PourStep.ConfirmStopped)
        val confirmed = withTimeoutOrNull(CONFIRM_TIMEOUT_MS) { confirmStopped() } != null

        onStep(PourStep.Settling)
        val result = settle(
            scope = scope,
            orderNo = orderNo,
            deviceKey = session.deviceKey,
            deviceName = session.deviceName,
            durationSeconds = durationSeconds,
            token = token,
            autoConfirmed = !confirmed,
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
        val orderNo = session.orderNo
            ?: error("这笔接水没有记录到订单号，无法补结算，请到官方客户端核对")
        val scope = tokenStore.scope
        val token = requireToken()
        settle(
            scope = scope,
            orderNo = orderNo,
            deviceKey = session.deviceKey,
            deviceName = session.deviceName,
            durationSeconds = session.durationSeconds,
            token = token,
            autoConfirmed = true,
        )
    }

    /**
     * 向服务端确认这笔订单是否已经结算（只读，不扣款）。
     *
     * @return true 表示服务端已有这笔订单，会话已自动消掉
     */
    suspend fun checkSessionSettled(session: PourSession): Boolean = guard {
        val orderNo = session.orderNo ?: return@guard false
        val scope = tokenStore.scope
        val token = requireToken()
        val rows = parseOrderList(api.orderList(page = 1, token = token).requireData())
        val matched = rows.firstOrNull { it.orderNo == orderNo } ?: return@guard false
        orderStore.merge(scope, listOf(matched.toRecord()))
        sessionStore.resolve(scope, orderNo)
        true
    }

    /** 轮询直到设备停止工作，返回本次接水耗时（秒） */
    private suspend fun awaitStop(
        monitor: PourMonitor,
        skuId: String,
        token: String,
        onTick: suspend (Long) -> Unit,
    ): Long {
        val startedAt = android.os.SystemClock.elapsedRealtime()
        while (true) {
            delay(POLL_INTERVAL_MS)
            val elapsed = (android.os.SystemClock.elapsedRealtime() - startedAt) / 1000
            onTick(elapsed)

            if (elapsed > MAX_POUR_SECONDS) {
                error("接水已超过 ${MAX_POUR_SECONDS / 60} 分钟，已停止等待。请到设备旁确认出水状态")
            }

            val status = try {
                api.sync(skuId = skuId, token = token).requireData()
            } catch (e: IOException) {
                null
            }
            when (monitor.observe(status?.workStatus, status?.identify)) {
                PourMonitor.Decision.READY_TO_CONFIRM -> return elapsed
                PourMonitor.Decision.CHECK_AT_DEVICE ->
                    error("长时间无法确认设备状态，请到机旁核对是否已停水")
                PourMonitor.Decision.WAIT -> continue
            }
        }
    }

    /** 结算 + 落盘 + 结束会话 */
    private suspend fun settle(
        scope: String,
        orderNo: String,
        deviceKey: String,
        deviceName: String,
        durationSeconds: Long,
        token: String,
        autoConfirmed: Boolean,
    ): PourResult {
        val orderId = api.createAfterPay(orderNo = orderNo, token = token).requireData().orderId
            ?: error("未获取到订单编号")
        val detail = api.orderDetail(orderId = orderId, token = token).requireData()

        val result = PourResult(
            orderNo = orderNo,
            orderId = orderId,
            deviceKey = deviceKey,
            deviceName = deviceName,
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
            durationSeconds = durationSeconds,
            autoConfirmed = autoConfirmed,
        )

        val saved = orderStore.add(scope, result.toRecord())
        // 结算已在服务端完成，会话必须结束，否则会一直锁住后续接水
        sessionStore.resolve(scope, orderNo)
        if (!saved) {
            throw AppError.Business("账单已生成（订单号 $orderNo），但本地保存失败，请到统计页同步服务端记录")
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
            val rows = parseOrderList(raw)
            val before = summaries.size
            for (row in rows) {
                val number = row.orderNo
                if (number.isNullOrBlank()) skipped++ else summaries.putIfAbsent(number, row)
            }
            if (rows.size < 20 || summaries.size == before) break
        }
        var unknownTime = 0
        val records = summaries.values.mapNotNull { summary ->
            val orderNo = summary.orderNo?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val time = BillingValues.serverTime(summary.createTime)
            if (time == null) unknownTime++
            summary.toRecord(time)
        }
        return@guard SyncReport(
            added = orderStore.merge(scope, records),
            skipped = skipped,
            unknownTime = unknownTime,
        )
    }

    /**
     * 兼容解析订单列表。
     *
     * 服务端 `data` 字段结构不稳定，可能是：
     * - 数组：[{...}, {...}]
     * - 对象：{"items": [{...}]} 或 {"records": [...]}
     * 这里统一提取成 List<OrderSummary>。
     */
    private fun parseOrderList(element: com.google.gson.JsonElement?): List<OrderSummary> {
        if (element == null || element.isJsonNull) return emptyList()

        val gson = com.google.gson.Gson()
        val array = when {
            element.isJsonArray -> element.asJsonArray
            element.isJsonObject -> {
                val obj = element.asJsonObject
                // 尝试常见包裹字段
                listOf("items", "records", "list", "rows", "data")
                    .firstNotNullOfOrNull { key ->
                        obj.get(key)?.takeIf { it.isJsonArray }?.asJsonArray
                    }
                    ?: error("无法识别订单列表格式")
            }
            else -> error("无法识别订单列表格式")
        }

        return array.map { item ->
            gson.fromJson(item, OrderSummary::class.java) ?: error("订单记录格式异常")
        }
    }

    // ---------- 会话 ----------

    fun sessions(): List<PourSession> =
        if (isLoggedIn()) sessionStore.sessions(tokenStore.scope) else emptyList()

    /** 是否仍有新鲜会话（会阻塞新的接水） */
    fun blockingSession(): PourSession? =
        if (isLoggedIn()) sessionStore.active(tokenStore.scope) else null

    /** 用户确认「我已核对」，结束会话（不结算） */
    fun abandonSession(session: PourSession) =
        sessionStore.resolve(tokenStore.scope, session.orderNo)

    fun clearOrders() = orderStore.clear(tokenStore.scope)

    // ---------- 内部工具 ----------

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

    companion object {
        /** 轮询间隔 */
        const val POLL_INTERVAL_MS = 1000L

        /** 单次接水最长等待时间（秒） */
        const val MAX_POUR_SECONDS = 600L

        /** 等待用户「已停水」确认的最长时间，超时后自动继续结算，避免流程卡死 */
        const val CONFIRM_TIMEOUT_MS = 90_000L
    }
}

/** 服务端订单摘要 → 本地记录 */
private fun OrderSummary.toRecord(completedAt: Long? = null): OrderRecord {
    val number = orderNo.orEmpty()
    val time = completedAt ?: BillingValues.serverTime(createTime)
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
            if (skipped > 0) add("$skipped 条缺少订单号")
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
    class Business(message: String) : AppError(message)
}
