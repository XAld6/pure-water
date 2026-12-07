package com.water.pure.widget

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.glance.appwidget.updateAll
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * 桌面小组件展示用的只读快照。
 *
 * 【为什么是快照而不是实时查询】小组件渲染发生在系统进程里，不应该为了显示余额去发起网络请求，
 * 更不能在这里触碰接水与结算流程。应用每次刷新余额/统计时把结果写进快照，
 * 小组件只负责把快照画出来 —— 因此它永远不会有「后台接水」或「结算结果不明」的风险。
 */
data class WidgetSnapshot(
    val loggedIn: Boolean = false,
    val ticketText: String = "-",
    val pointsText: String = "-",
    val todayMl: Int? = null,
    val todayCount: Int = 0,
    val goalMl: Int = 1500,
    val progress: Float = 0f,
    val lowBalance: Boolean = false,
    val updatedAt: Long = 0L,
)

/** 快照的本地存储（独立 SharedPreferences，不含任何凭证）。 */
class WidgetSnapshotStore(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)

    fun read(): WidgetSnapshot = WidgetSnapshot(
        loggedIn = prefs.getBoolean(KEY_LOGGED_IN, false),
        ticketText = prefs.getString(KEY_TICKET, "-") ?: "-",
        pointsText = prefs.getString(KEY_POINTS, "-") ?: "-",
        todayMl = prefs.getInt(KEY_TODAY_ML, -1).takeIf { it >= 0 },
        todayCount = prefs.getInt(KEY_TODAY_COUNT, 0),
        goalMl = prefs.getInt(KEY_GOAL_ML, 1500),
        progress = prefs.getFloat(KEY_PROGRESS, 0f).coerceIn(0f, 1f),
        lowBalance = prefs.getBoolean(KEY_LOW_BALANCE, false),
        updatedAt = prefs.getLong(KEY_UPDATED_AT, 0L),
    )

    fun write(snapshot: WidgetSnapshot) {
        runCatching {
            prefs.edit {
                putBoolean(KEY_LOGGED_IN, snapshot.loggedIn)
                putString(KEY_TICKET, snapshot.ticketText)
                putString(KEY_POINTS, snapshot.pointsText)
                putInt(KEY_TODAY_ML, snapshot.todayMl ?: -1)
                putInt(KEY_TODAY_COUNT, snapshot.todayCount)
                putInt(KEY_GOAL_ML, snapshot.goalMl)
                putFloat(KEY_PROGRESS, snapshot.progress.coerceIn(0f, 1f))
                putBoolean(KEY_LOW_BALANCE, snapshot.lowBalance)
                putLong(KEY_UPDATED_AT, snapshot.updatedAt)
            }
        }
    }

    private companion object {
        const val FILE_NAME = "widget_snapshot"
        const val KEY_LOGGED_IN = "logged_in"
        const val KEY_TICKET = "ticket"
        const val KEY_POINTS = "points"
        const val KEY_TODAY_ML = "today_ml"
        const val KEY_TODAY_COUNT = "today_count"
        const val KEY_GOAL_ML = "goal_ml"
        const val KEY_PROGRESS = "progress"
        const val KEY_LOW_BALANCE = "low_balance"
        const val KEY_UPDATED_AT = "updated_at"
    }
}

/** 业务侧发布快照的接口（不暴露 Android 类型，ViewModel 可直接持有）。 */
interface WidgetPublisher {
    fun publish(snapshot: WidgetSnapshot)
}

class AndroidWidgetPublisher(context: Context) : WidgetPublisher {

    private val appContext = context.applicationContext
    private val store = WidgetSnapshotStore(appContext)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun publish(snapshot: WidgetSnapshot) {
        store.write(snapshot)
        scope.launch {
            // 渲染失败不影响主流程：小组件只是附加能力
            runCatching { PureWaterWidget().updateAll(appContext) }
        }
    }
}
