package com.water.pure.notify

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.water.pure.MainActivity
import com.water.pure.R

/**
 * 长按图标快捷方式。
 *
 * 【为什么用动态快捷方式而不是 res/xml/shortcuts.xml】
 * 静态快捷方式必须写死 targetPackage，debug 构建带 `.debug` 后缀时会解析不到；
 * 动态注册由系统按当前 applicationId 记录，debug / release 都能用。
 *
 * 每次启动都重新注册一遍（幂等），覆盖安装或清除数据后不会丢。
 */
object AppShortcuts {

    fun refresh(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N_MR1) return
        val appContext = context.applicationContext
        runCatching {
            ShortcutManagerCompat.setDynamicShortcuts(
                appContext,
                listOf(
                    shortcut(
                        context = appContext,
                        id = "scan",
                        shortLabel = appContext.getString(R.string.shortcut_scan_short),
                        longLabel = appContext.getString(R.string.shortcut_scan_long),
                        action = MainActivity.ACTION_SCAN,
                        rank = 0,
                    ),
                    shortcut(
                        context = appContext,
                        id = "balance",
                        shortLabel = appContext.getString(R.string.shortcut_balance_short),
                        longLabel = appContext.getString(R.string.shortcut_balance_long),
                        action = MainActivity.ACTION_BALANCE,
                        rank = 1,
                    ),
                ),
            )
        }
    }

    private fun shortcut(
        context: Context,
        id: String,
        shortLabel: String,
        longLabel: String,
        action: String,
        rank: Int,
    ): ShortcutInfoCompat {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_ACTION, action)
        }
        return ShortcutInfoCompat.Builder(context, id)
            .setShortLabel(shortLabel)
            .setLongLabel(longLabel)
            .setIcon(IconCompat.createWithResource(context, R.mipmap.ic_launcher))
            .setRank(rank)
            .setIntent(intent)
            .build()
    }
}
