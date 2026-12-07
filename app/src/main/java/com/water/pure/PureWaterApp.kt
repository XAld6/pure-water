package com.water.pure

import android.app.Application
import android.content.Context
import com.water.pure.data.AppUpdateChecker
import com.water.pure.data.OrderStore
import com.water.pure.data.PourSessionStore
import com.water.pure.data.SettingsStore
import com.water.pure.data.TokenStore
import com.water.pure.data.WaterRepository

class PureWaterApp : Application() {
    private val credentials by lazy { TokenStore(this) }
    val settings by lazy { SettingsStore(this) { credentials.scope } }
    private val orderStore by lazy { OrderStore(this) }
    private val sessionStore by lazy { PourSessionStore(this) }
    val repository by lazy {
        WaterRepository(credentials, orderStore, sessionStore, settings)
    }
    val updateChecker by lazy { AppUpdateChecker() }

    override fun onCreate() {
        super.onCreate()
        CrashGuard.install(this)
    }

    companion object {
        fun from(context: Context) = context.applicationContext as PureWaterApp
    }
}
