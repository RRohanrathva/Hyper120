package com.hyper120.app

import android.app.Application
import com.hyper120.app.refresh.RefreshRateEngine
import com.hyper120.app.shizuku.ShizukuBridge

class Hyper120App : Application() {
    companion object {
        @Volatile
        var startupError: String? = null
    }

    override fun onCreate() {
        super.onCreate()
        runCatching { ShizukuBridge.init(this) }
            .onFailure { startupError = "Shizuku init: ${it.stackTraceToString()}" }
        runCatching { RefreshRateEngine.init(this) }
            .onFailure { startupError = (startupError ?: "") + "\nEngine init: ${it.stackTraceToString()}" }
    }
}
