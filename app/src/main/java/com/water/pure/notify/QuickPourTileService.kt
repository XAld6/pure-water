package com.water.pure.notify

import android.annotation.SuppressLint
import android.content.Intent
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.water.pure.MainActivity

/**
 * 下拉快捷设置磁贴：一键直达扫码接水。
 *
 * 【为什么不直接在这里接水】接水涉及解锁、轮询与结算幂等闸门，全部依赖前台会话与用户确认；
 * 在磁贴里后台发起会制造「结算结果不明」。这里只负责把用户送进应用。
 */
class QuickPourTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        runCatching {
            qsTile?.apply {
                state = Tile.STATE_INACTIVE
                label = getString(com.water.pure.R.string.tile_quick_pour)
                updateTile()
            }
        }
    }

    override fun onClick() {
        super.onClick()
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_ACTION, MainActivity.ACTION_SCAN)
        }
        val launched = runCatching {
            val pendingIntent = android.app.PendingIntent.getActivity(
                this,
                REQUEST_CODE,
                intent,
                android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE,
            )
            // Android 14+ 要求通过 PendingIntent 启动，避免后台启动限制
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startActivityAndCollapse(pendingIntent)
            } else {
                // Android 14 之前只有 Intent 重载；14+ 必须走 PendingIntent（上面的分支）
                @SuppressLint("StartActivityAndCollapseDeprecated")
                startActivityAndCollapse(intent)
            }
            true
        }.getOrDefault(false)
        if (!launched) {
            runCatching { startActivity(intent) }
        }
    }

    private companion object {
        const val REQUEST_CODE = 4102
    }
}
