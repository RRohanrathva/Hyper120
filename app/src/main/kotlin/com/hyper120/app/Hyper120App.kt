package com.hyper120.app

import android.app.Application
import com.hyper120.app.refresh.RefreshRateEngine
import com.hyper120.app.shizuku.ShizukuBridge

class Hyper120App : Application() {
    override fun onCreate() {
        super.onCreate()
        ShizukuBridge.init(this)
        RefreshRateEngine.init(this)
    }
}
