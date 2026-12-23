package com.hyper120.app.refresh

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (RefreshPrefs(context).enabled) {
            runCatching {
                context.startForegroundService(Intent(context, KeepRefreshService::class.java))
            }
        }
    }
}
