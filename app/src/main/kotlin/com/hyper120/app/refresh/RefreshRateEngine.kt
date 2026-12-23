package com.hyper120.app.refresh

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Display
import com.hyper120.app.shizuku.ShizukuBridge
import java.util.concurrent.Executors

object RefreshRateEngine {
    const val TARGET_HZ = 120
    val SECURE_KEYS = arrayOf("miui_refresh_rate", "user_refresh_rate")
    val SYSTEM_KEYS = arrayOf("peak_refresh_rate", "min_refresh_rate")

    private val applyExecutor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var displayListenerRegistered = false

    @Volatile
    var liveDisplayHz: Float = 60f
        private set

    @Volatile
    private var stateListener: (() -> Unit)? = null

    fun setStateListener(listener: (() -> Unit)?) {
        stateListener = listener
    }

    private fun notifyStateChanged() {
        mainHandler.post { stateListener?.invoke() }
    }

    fun init(context: Context) {
        val appCtx = context.applicationContext
        appContext = appCtx
        registerDisplayListener(appCtx)
        if (RefreshPrefs(appCtx).enabled) {
            runCatching {
                appCtx.startForegroundService(Intent(appCtx, KeepRefreshService::class.java))
            }
            apply120HzAsync(appCtx)
        }
    }

    fun isEnabled(context: Context): Boolean = RefreshPrefs(context).enabled

    fun hasWriteSecure(context: Context): Boolean =
        context.checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS") == PackageManager.PERMISSION_GRANTED

    private fun registerDisplayListener(context: Context) {
        if (displayListenerRegistered) return
        val dm = context.getSystemService(DisplayManager::class.java) ?: return
        displayListenerRegistered = true
        liveDisplayHz = dm.getDisplay(Display.DEFAULT_DISPLAY)?.refreshRate ?: 60f
        dm.registerDisplayListener(object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) = Unit
            override fun onDisplayRemoved(displayId: Int) = Unit
            override fun onDisplayChanged(displayId: Int) {
                if (displayId == Display.DEFAULT_DISPLAY) {
                    val hz = dm.getDisplay(Display.DEFAULT_DISPLAY)?.refreshRate ?: return
                    liveDisplayHz = hz
                    notifyStateChanged()
                }
            }
        }, mainHandler)
    }

    fun refreshLiveDisplayHz(context: Context) {
        val dm = context.getSystemService(DisplayManager::class.java) ?: return
        liveDisplayHz = dm.getDisplay(Display.DEFAULT_DISPLAY)?.refreshRate ?: liveDisplayHz
    }

    fun enable120Hz(context: Context, onDone: (Boolean) -> Unit = {}) {
        val appCtx = context.applicationContext
        appContext = appCtx
        RefreshPrefs(appCtx).enabled = true
        runCatching {
            appCtx.startForegroundService(Intent(appCtx, KeepRefreshService::class.java))
        }
        applyExecutor.execute {
            ShizukuBridge.grantRefreshPermissions(appCtx)
            apply120HzBlocking(appCtx)
            val ok = hasWriteSecure(appCtx) || ShizukuBridge.isAuthorized()
            notifyStateChanged()
            mainHandler.post { onDone(ok) }
        }
    }

    fun disableAndRestore(context: Context, onDone: () -> Unit = {}) {
        val appCtx = context.applicationContext
        RefreshPrefs(appCtx).enabled = false
        runCatching { appCtx.stopService(Intent(appCtx, KeepRefreshService::class.java)) }
        applyExecutor.execute {
            restoreOriginalSettings(appCtx)
            notifyStateChanged()
            mainHandler.post { onDone() }
        }
    }

    fun enforceIfActive(context: Context) {
        val appCtx = context.applicationContext
        if (!RefreshPrefs(appCtx).enabled) return
        apply120HzAsync(appCtx)
    }

    private fun apply120HzAsync(context: Context) {
        applyExecutor.execute {
            apply120HzBlocking(context)
        }
    }

    private fun apply120HzBlocking(context: Context) {
        val prefs = RefreshPrefs(context)
        if (!prefs.enabled) return
        val resolver: ContentResolver = context.contentResolver
        val targetStr = TARGET_HZ.toString()

        if (hasWriteSecure(context)) {
            for (key in SECURE_KEYS) {
                runCatching {
                    val currentVal = Settings.Secure.getString(resolver, key)
                    prefs.saveBackupKey("sec_$key", currentVal)
                    if (currentVal != targetStr) {
                        Settings.Secure.putString(resolver, key, targetStr)
                    }
                }
            }
        } else {
            for (key in SECURE_KEYS) {
                val old = ShizukuBridge.runShell(context, "settings get secure $key")
                val normalized = if (old.isNullOrBlank() || old == "null") null else old
                prefs.saveBackupKey("sec_$key", normalized)
                if (normalized != targetStr) {
                    ShizukuBridge.runShell(context, "settings put secure $key $targetStr")
                }
            }
        }

        if (Settings.System.canWrite(context)) {
            for (key in SYSTEM_KEYS) {
                runCatching {
                    val currentVal = Settings.System.getString(resolver, key)
                    prefs.saveBackupKey("sys_$key", currentVal)
                    if (currentVal != targetStr) {
                        Settings.System.putString(resolver, key, targetStr)
                    }
                }
            }
        } else {
            var needsUpdate = false
            for (key in SYSTEM_KEYS) {
                val old = ShizukuBridge.runShell(context, "settings get system $key")
                val normalized = if (old.isNullOrBlank() || old == "null") null else old
                if (!prefs.hasBackupKey("sys_$key")) {
                    prefs.saveBackupKey("sys_$key", normalized)
                }
                if (normalized != targetStr) {
                    needsUpdate = true
                }
            }
            if (needsUpdate) {
                ShizukuBridge.setSystemRefreshRate(context, TARGET_HZ.toFloat(), TARGET_HZ.toFloat())
            }
        }
    }

    private fun restoreOriginalSettings(context: Context) {
        val prefs = RefreshPrefs(context)
        val resolver = context.contentResolver

        if (hasWriteSecure(context)) {
            for (key in SECURE_KEYS) {
                val (found, old) = prefs.popBackupKey("sec_$key")
                if (found) {
                    runCatching { Settings.Secure.putString(resolver, key, old) }
                }
            }
        } else {
            for (key in SECURE_KEYS) {
                val (found, old) = prefs.popBackupKey("sec_$key")
                if (found) {
                    if (old != null && old.matches(Regex("[0-9.]+"))) {
                        ShizukuBridge.runShell(context, "settings put secure $key $old")
                    } else {
                        ShizukuBridge.runShell(context, "settings delete secure $key")
                    }
                }
            }
        }

        if (Settings.System.canWrite(context)) {
            for (key in SYSTEM_KEYS) {
                val (found, old) = prefs.popBackupKey("sys_$key")
                if (found) {
                    runCatching { Settings.System.putString(resolver, key, old) }
                }
            }
        } else {
            for (key in SYSTEM_KEYS) {
                val (found, old) = prefs.popBackupKey("sys_$key")
                if (found) {
                    if (old != null && old.matches(Regex("[0-9.]+"))) {
                        ShizukuBridge.runShell(context, "settings put system $key $old")
                    } else {
                        ShizukuBridge.runShell(context, "settings delete system $key")
                    }
                }
            }
        }
    }
}
