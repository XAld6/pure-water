package com.water.pure

import android.app.Application
import android.content.Context
import com.water.pure.data.AndroidUpdateInstaller
import com.water.pure.data.AppUpdateChecker
import com.water.pure.data.DiagnosticsLog
import com.water.pure.data.ManualHydrationStore
import com.water.pure.data.OrderStore
import com.water.pure.data.PourSessionStore
import com.water.pure.data.SettingsStore
import com.water.pure.data.TokenStore
import com.water.pure.data.WaterRepository

class PureWaterApp : Application() {
    private val credentials by lazy { TokenStore(this) }
    val settings by lazy { SettingsStore(this) { credentials.scope } }
    val orderStore by lazy { OrderStore(this) }
    val sessionStore by lazy { PourSessionStore(this) }
    val repository by lazy {
        WaterRepository(credentials, orderStore, sessionStore, settings)
    }
    val updateChecker by lazy { AppUpdateChecker() }
    val updateInstaller by lazy { AndroidUpdateInstaller(this) }
    val manualHydration by lazy { ManualHydrationStore(this) }
    val diagnostics by lazy { DiagnosticsLog(this) }
    /** 当前账号命名空间：手动补水等本机数据按它隔离 */
    val accountScope: () -> String = { credentials.scope }

    override fun onCreate() {
        super.onCreate()
        CrashGuard.install(this)
        // 上次应用内更新下载的残留（取消 / 安装失败）在启动时清掉
        AndroidUpdateInstaller.pruneStale(this)
    }

    companion object {
        fun from(context: Context) = context.applicationContext as PureWaterApp
    }
}
