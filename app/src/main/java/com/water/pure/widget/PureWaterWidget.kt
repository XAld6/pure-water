package com.water.pure.widget

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.Button
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.water.pure.MainActivity
import com.water.pure.util.DateFormats

/**
 * 桌面小组件：余额 + 今日饮水进度 + 扫码入口。
 *
 * 【安全边界】只读 [WidgetSnapshotStore] 里的快照，不发起网络请求、不调用任何接水接口；
 * 所有点击都只是把用户送回应用前台，由应用内的确认抽屉完成接水与结算。
 *
 * 【配色】Glance 1.1 的资源版 ColorProvider 是受限 API，这里按渲染时的系统深浅色
 * 选一套调色板；小组件下次刷新时若系统外观变了会跟着变。
 */
class PureWaterWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val snapshot = WidgetSnapshotStore(context).read()
        val night = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        provideContent {
            GlanceTheme {
                WidgetContent(
                    context = context,
                    snapshot = snapshot,
                    palette = if (night) WidgetPalette.Dark else WidgetPalette.Light,
                )
            }
        }
    }
}

class PureWaterWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = PureWaterWidget()
}

private data class WidgetPalette(
    val background: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val accent: Color,
    val track: Color,
    val alert: Color,
) {
    companion object {
        val Light = WidgetPalette(
            background = Color(0xFFFFFFFF),
            textPrimary = Color(0xFF1C1C1E),
            textSecondary = Color(0xFF8E8E93),
            accent = Color(0xFF0A84FF),
            track = Color(0xFFE5E5EA),
            alert = Color(0xFFFF3B30),
        )
        val Dark = WidgetPalette(
            background = Color(0xFF1C1C1E),
            textPrimary = Color(0xFFF2F2F7),
            textSecondary = Color(0xFF8E8E93),
            accent = Color(0xFF0A84FF),
            track = Color(0xFF3A3A3C),
            alert = Color(0xFFFF453A),
        )
    }
}

@Composable
private fun WidgetContent(context: Context, snapshot: WidgetSnapshot, palette: WidgetPalette) {
    val openIntent = Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        putExtra(MainActivity.EXTRA_ACTION, MainActivity.ACTION_HOME)
    }
    val scanIntent = Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        putExtra(MainActivity.EXTRA_ACTION, MainActivity.ACTION_SCAN)
    }

    Column(
        modifier = GlanceModifier
            .fillMaxWidth()
            .background(ColorProvider(palette.background))
            .cornerRadius(20.dp)
            .padding(14.dp)
            .clickable(actionStartActivity(openIntent)),
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.Vertical.CenterVertically,
        ) {
            Text(
                text = "纯净饮水",
                style = TextStyle(
                    color = ColorProvider(palette.textSecondary),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                ),
                modifier = GlanceModifier.defaultWeight(),
            )
            Text(
                text = if (snapshot.updatedAt > 0L) DateFormats.formatClock(snapshot.updatedAt) else "",
                style = TextStyle(
                    color = ColorProvider(palette.textSecondary),
                    fontSize = 12.sp,
                ),
            )
        }

        Spacer(GlanceModifier.height(6.dp))

        if (!snapshot.loggedIn) {
            Text(
                text = "未登录",
                style = TextStyle(
                    color = ColorProvider(palette.textPrimary),
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                ),
            )
            Spacer(GlanceModifier.height(4.dp))
            Text(
                text = "点击打开应用并登录",
                style = TextStyle(
                    color = ColorProvider(palette.textSecondary),
                    fontSize = 13.sp,
                ),
            )
            return@Column
        }

        Text(
            text = "¥ ${snapshot.ticketText}",
            style = TextStyle(
                color = ColorProvider(if (snapshot.lowBalance) palette.alert else palette.textPrimary),
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
            ),
        )
        Text(
            text = "积分 ${snapshot.pointsText}",
            style = TextStyle(
                color = ColorProvider(palette.textSecondary),
                fontSize = 12.sp,
            ),
        )

        Spacer(GlanceModifier.height(10.dp))

        LinearProgressIndicator(
            progress = snapshot.progress,
            modifier = GlanceModifier.fillMaxWidth().height(8.dp),
            color = ColorProvider(palette.accent),
            backgroundColor = ColorProvider(palette.track),
        )

        Spacer(GlanceModifier.height(6.dp))

        Text(
            text = snapshot.todayMl?.let { "今日 $it / ${snapshot.goalMl} mL" }
                ?: "今日接水 ${snapshot.todayCount} 次",
            style = TextStyle(
                color = ColorProvider(palette.textPrimary),
                fontSize = 13.sp,
            ),
        )

        Spacer(GlanceModifier.height(10.dp))

        Row(modifier = GlanceModifier.fillMaxWidth()) {
            Button(
                text = "扫码接水",
                onClick = actionStartActivity(scanIntent),
                modifier = GlanceModifier.defaultWeight(),
            )
            Spacer(GlanceModifier.width(8.dp))
            Button(
                text = "打开",
                onClick = actionStartActivity(openIntent),
                modifier = GlanceModifier.defaultWeight(),
            )
        }
    }
}
