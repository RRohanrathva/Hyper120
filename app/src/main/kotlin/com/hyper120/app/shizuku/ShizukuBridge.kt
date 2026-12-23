package com.hyper120.app.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import com.hyper120.app.BuildConfig
import com.hyper120.app.IShell
import rikka.shizuku.Shizuku
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

enum class PrivilegeStatus {
    ACTIVE,
    NOT_AUTHORIZED,
    NOT_RUNNING,
    NOT_AVAILABLE,
}

object ShizukuBridge {
    const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
    private const val REQUEST_CODE = 0x120A

    private val mainHandler = Handler(Looper.getMainLooper())
    private val bindLock = Any()

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var shellBinder: IShell? = null

    @Volatile
    private var statusListener: ((PrivilegeStatus) -> Unit)? = null

    @Volatile
    var currentStatus: PrivilegeStatus = PrivilegeStatus.NOT_AVAILABLE
        private set

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        appContext?.let { refreshStatus(it) }
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        shellBinder = null
        appContext?.let { refreshStatus(it) }
    }

    fun init(context: Context) {
        appContext = context.applicationContext
        Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
        Shizuku.addBinderDeadListener(binderDeadListener)
        refreshStatus(context.applicationContext)
    }

    fun setStatusListener(listener: ((PrivilegeStatus) -> Unit)?) {
        statusListener = listener
    }

    fun refreshStatus(context: Context): PrivilegeStatus {
        val status = computeStatus(context.packageManager)
        currentStatus = status
        mainHandler.post { statusListener?.invoke(status) }
        return status
    }

    private fun computeStatus(pm: PackageManager): PrivilegeStatus {
        val installed = runCatching {
            pm.getPackageInfo(SHIZUKU_PACKAGE, 0)
            true
        }.getOrDefault(false)
        if (!installed) return PrivilegeStatus.NOT_AVAILABLE

        val alive = runCatching { Shizuku.pingBinder() && !Shizuku.isPreV11() }.getOrDefault(false)
        if (!alive) return PrivilegeStatus.NOT_RUNNING

        val granted = runCatching {
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
        return if (granted) PrivilegeStatus.ACTIVE else PrivilegeStatus.NOT_AUTHORIZED
    }

    fun isAuthorized(): Boolean {
        return runCatching {
            Shizuku.pingBinder() &&
                !Shizuku.isPreV11() &&
                Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
    }

    fun requestPermission(context: Context, onResult: (Boolean) -> Unit) {
        val appCtx = context.applicationContext
        val alive = runCatching { Shizuku.pingBinder() && !Shizuku.isPreV11() }.getOrDefault(false)
        if (!alive) {
            refreshStatus(appCtx)
            onResult(false)
            return
        }
        if (runCatching { Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED }.getOrDefault(false)) {
            refreshStatus(appCtx)
            onResult(true)
            return
        }

        val completed = AtomicBoolean(false)
        val listener = object : Shizuku.OnRequestPermissionResultListener {
            override fun onRequestPermissionResult(requestCode: Int, grantResult: Int) {
                if (requestCode != REQUEST_CODE) return
                Shizuku.removeRequestPermissionResultListener(this)
                if (completed.compareAndSet(false, true)) {
                    val granted = grantResult == PackageManager.PERMISSION_GRANTED
                    refreshStatus(appCtx)
                    mainHandler.post { onResult(granted) }
                }
            }
        }
        Shizuku.addRequestPermissionResultListener(listener)
        Shizuku.requestPermission(REQUEST_CODE)
        mainHandler.postDelayed({
            if (completed.compareAndSet(false, true)) {
                Shizuku.removeRequestPermissionResultListener(listener)
                refreshStatus(appCtx)
                onResult(false)
            }
        }, 30_000L)
    }

    /**
     * Must only be called from a background thread (never main thread).
     */
    private fun getOrBindShell(context: Context): IShell? = synchronized(bindLock) {
        val current = shellBinder
        if (current != null && runCatching { current.asBinder().pingBinder() }.getOrDefault(false)) {
            return current
        }
        if (!isAuthorized()) return null

        val latch = CountDownLatch(1)
        val args = Shizuku.UserServiceArgs(
            ComponentName(context.packageName, ShellService::class.java.name)
        )
            .daemon(false)
            .processNameSuffix("shell")
            .debuggable(BuildConfig.DEBUG)
            .version(BuildConfig.VERSION_CODE)

        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                shellBinder = service?.let { IShell.Stub.asInterface(it) }
                latch.countDown()
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                shellBinder = null
            }
        }

        mainHandler.post {
            try {
                Shizuku.bindUserService(args, connection)
            } catch (_: Exception) {
                latch.countDown()
            }
        }

        runCatching { latch.await(5, TimeUnit.SECONDS) }
        return shellBinder
    }

    fun runShell(context: Context, command: String): String? {
        val shell = getOrBindShell(context) ?: return null
        return runCatching { shell.run(command) }.getOrNull()
    }

    fun setSystemRefreshRate(context: Context, minHz: Float, peakHz: Float): Boolean {
        val shell = getOrBindShell(context) ?: return false
        return runCatching {
            shell.setSystemRefreshRate(minHz, peakHz)
            true
        }.getOrDefault(false)
    }

    fun grantRefreshPermissions(context: Context): Boolean {
        val shell = getOrBindShell(context) ?: return false
        val pkg = context.packageName
        return runCatching {
            shell.run("pm grant $pkg android.permission.WRITE_SECURE_SETTINGS")
            shell.run("appops set $pkg WRITE_SETTINGS allow")
            true
        }.getOrDefault(false)
    }
}
