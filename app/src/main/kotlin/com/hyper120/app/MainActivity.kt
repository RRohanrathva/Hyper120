package com.hyper120.app

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import com.hyper120.app.refresh.RefreshRateEngine
import com.hyper120.app.shizuku.PrivilegeStatus
import com.hyper120.app.shizuku.ShizukuBridge
import java.util.concurrent.Executors
import kotlin.math.roundToInt

class MainActivity : Activity() {
    companion object {
        private const val REQ_POST_NOTIFICATIONS = 1001
    }

    private val bgExecutor = Executors.newSingleThreadExecutor()

    private lateinit var liveHzBadge: TextView
    private lateinit var mainStatusText: TextView
    private lateinit var mainSubText: TextView
    @SuppressLint("UseSwitchCompatOrMaterialCode")
    private lateinit var toggle120Switch: Switch

    private lateinit var shizukuSubText: TextView
    private lateinit var shizukuPill: TextView
    private lateinit var batterySubText: TextView
    private lateinit var batteryPill: TextView

    private var suppressToggleCallback = false
    private var isDarkTheme = false

    private val accentColor get() = if (isDarkTheme) 0xFF38BDF8.toInt() else 0xFF0284C7.toInt()
    private val bgColor get() = if (isDarkTheme) 0xFF0B0F17.toInt() else 0xFFF5F7FB.toInt()
    private val cardColor get() = if (isDarkTheme) 0xFF151B26.toInt() else 0xFFFFFFFF.toInt()
    private val dividerColor get() = if (isDarkTheme) 0xFF232B3B.toInt() else 0xFFE6EBF2.toInt()
    private val textPrimary get() = if (isDarkTheme) 0xFFF1F5F9.toInt() else 0xFF0F172A.toInt()
    private val textSecondary get() = if (isDarkTheme) 0xFF94A3B8.toInt() else 0xFF64748B.toInt()
    private val okColor get() = if (isDarkTheme) 0xFF4ADE80.toInt() else 0xFF16A34A.toInt()
    private val warnColor get() = if (isDarkTheme) 0xFFFBBF24.toInt() else 0xFFD97706.toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            isDarkTheme = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES

            val err = Hyper120App.startupError
            if (err != null) {
                showErrorFallback(err)
                return
            }

            setContentView(buildContentView())
            configureSystemBars()

            ShizukuBridge.setStatusListener { renderState() }
            RefreshRateEngine.setStateListener { renderState() }
            renderState()
        } catch (t: Throwable) {
            showErrorFallback(t.stackTraceToString())
        }
    }

    private fun showErrorFallback(message: String) {
        val tv = TextView(this).apply {
            text = message
            setPadding(dp(20), dp(48), dp(20), dp(20))
            setTextIsSelectable(true)
        }
        setContentView(ScrollView(this).apply { addView(tv) })
    }

    override fun onResume() {
        super.onResume()
        ShizukuBridge.refreshStatus(this)
        RefreshRateEngine.refreshLiveDisplayHz(this)
        renderState()
    }

    override fun onDestroy() {
        ShizukuBridge.setStatusListener(null)
        RefreshRateEngine.setStateListener(null)
        bgExecutor.shutdownNow()
        super.onDestroy()
    }

    @Suppress("DEPRECATION")
    private fun configureSystemBars() {
        runCatching {
            window.statusBarColor = bgColor
            window.navigationBarColor = bgColor
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                window.setDecorFitsSystemWindows(false)
                window.decorView.post {
                    runCatching {
                        window.insetsController?.let { controller ->
                            val flag = if (!isDarkTheme) {
                                android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                                    android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
                            } else {
                                0
                            }
                            controller.setSystemBarsAppearance(
                                flag,
                                android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                                    android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
                            )
                        }
                    }
                }
            } else if (!isDarkTheme) {
                window.decorView.systemUiVisibility =
                    View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
            }
        }
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics).roundToInt()

    private fun roundedBg(color: Int, radiusDp: Int, strokeColor: Int? = null): GradientDrawable {
        return GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radiusDp).toFloat()
            if (strokeColor != null) {
                setStroke(dp(1), strokeColor)
            }
        }
    }

    private fun rippleCard(color: Int, radiusDp: Int, strokeColor: Int? = null): RippleDrawable {
        val ripple = if (isDarkTheme) 0x26FFFFFF else 0x1A000000
        return RippleDrawable(
            ColorStateList.valueOf(ripple),
            roundedBg(color, radiusDp, strokeColor),
            null
        )
    }

    private fun buildContentView(): View {
        val scroll = ScrollView(this).apply {
            setBackgroundColor(bgColor)
            isFillViewport = true
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = dp(20)
            setPadding(pad, pad, pad, pad)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            scroll.setOnApplyWindowInsetsListener { v, insets ->
                val bars = insets.getInsets(WindowInsets.Type.systemBars())
                v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                insets
            }
        }

        // --- Header ---
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(2), dp(8), dp(2), dp(20))
        }

        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        titleCol.addView(TextView(this).apply {
            text = "Hyper120"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(textPrimary)
        })
        titleCol.addView(TextView(this).apply {
            text = "120 Hz Refresh Rate Controller"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(textSecondary)
        })

        liveHzBadge = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setPadding(dp(12), dp(6), dp(12), dp(6))
        }

        header.addView(titleCol)
        header.addView(liveHzBadge)
        root.addView(header)

        // --- Main 120 Hz All Apps Toggle Card ---
        val toggleCard = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundedBg(cardColor, 24, dividerColor)
            setPadding(dp(20), dp(22), dp(20), dp(22))
        }

        val toggleTextCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(12)
            }
        }
        mainStatusText = TextView(this).apply {
            text = "120 Hz All Apps"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(textPrimary)
        }
        mainSubText = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(textSecondary)
            setPadding(0, dp(4), 0, 0)
        }
        toggleTextCol.addView(mainStatusText)
        toggleTextCol.addView(mainSubText)

        toggle120Switch = Switch(this).apply {
            scaleX = 1.15f
            scaleY = 1.15f
            setOnCheckedChangeListener { _, isChecked ->
                if (!suppressToggleCallback) {
                    onToggle120Hz(isChecked)
                }
            }
        }

        toggleCard.addView(toggleTextCol)
        toggleCard.addView(toggle120Switch)
        root.addView(toggleCard)

        // --- Section Label ---
        root.addView(TextView(this).apply {
            text = "SETUP & PERMISSIONS"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            letterSpacing = 0.08f
            setTextColor(accentColor)
            setPadding(dp(6), dp(22), dp(6), dp(10))
        })

        // --- Setup Card (Shizuku Permission, Battery Restriction, Auto Start) ---
        val setupCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBg(cardColor, 22, dividerColor)
        }

        val shizukuTuple = buildActionRow(
            title = "Shizuku Permission",
            initialSub = "Checking...",
            initialPill = "...",
            onClick = ::onShizukuClicked
        )
        shizukuSubText = shizukuTuple.second
        shizukuPill = shizukuTuple.third
        setupCard.addView(shizukuTuple.first)
        setupCard.addView(makeDivider())

        val batteryTuple = buildActionRow(
            title = "Battery Restriction Remove",
            initialSub = "Checking...",
            initialPill = "...",
            onClick = ::onBatteryClicked
        )
        batterySubText = batteryTuple.second
        batteryPill = batteryTuple.third
        setupCard.addView(batteryTuple.first)
        setupCard.addView(makeDivider())

        val autoStartTuple = buildActionRow(
            title = "Auto Start",
            initialSub = "Enable background autostart on boot",
            initialPill = "Open",
            onClick = ::onAutoStartClicked
        )
        stylePill(autoStartTuple.third, accentColor)
        setupCard.addView(autoStartTuple.first)

        root.addView(setupCard)
        scroll.addView(root)
        return scroll
    }

    private fun makeDivider(): View {
        return View(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(1)
            ).apply {
                setMargins(dp(18), 0, dp(18), 0)
            }
            setBackgroundColor(dividerColor)
        }
    }

    private fun buildActionRow(
        title: String,
        initialSub: String,
        initialPill: String,
        onClick: () -> Unit,
    ): Triple<LinearLayout, TextView, TextView> {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rippleCard(Color.TRANSPARENT, 18)
            setPadding(dp(18), dp(16), dp(18), dp(16))
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }

        val textCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(12)
            }
        }
        val titleTv = TextView(this).apply {
            text = title
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(textPrimary)
        }
        val subTv = TextView(this).apply {
            text = initialSub
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTextColor(textSecondary)
            setPadding(0, dp(3), 0, 0)
        }
        textCol.addView(titleTv)
        textCol.addView(subTv)

        val pillTv = TextView(this).apply {
            text = initialPill
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setPadding(dp(10), dp(5), dp(10), dp(5))
        }

        row.addView(textCol)
        row.addView(pillTv)
        return Triple(row, subTv, pillTv)
    }

    private fun stylePill(pill: TextView, color: Int) {
        val bgAlpha = if (isDarkTheme) 0x29 else 0x1A
        val bg = (bgAlpha shl 24) or (color and 0x00FFFFFF)
        pill.setTextColor(color)
        pill.background = roundedBg(bg, 99)
    }

    private fun renderState() {
        val enabled = RefreshRateEngine.isEnabled(this)
        val liveHz = RefreshRateEngine.liveDisplayHz.roundToInt()

        liveHzBadge.text = "Live: $liveHz Hz"
        stylePill(liveHzBadge, if (liveHz >= 120) okColor else accentColor)

        suppressToggleCallback = true
        toggle120Switch.isChecked = enabled
        suppressToggleCallback = false

        val thumbColor = if (enabled) accentColor else textSecondary
        val trackColor = if (enabled) ((0x55 shl 24) or (accentColor and 0x00FFFFFF)) else dividerColor
        toggle120Switch.thumbTintList = ColorStateList.valueOf(thumbColor)
        toggle120Switch.trackTintList = ColorStateList.valueOf(trackColor)

        if (enabled) {
            mainStatusText.text = "120 Hz All Apps"
            mainStatusText.setTextColor(accentColor)
            mainSubText.text = "Active • Locking all apps to 120 Hz"
        } else {
            mainStatusText.text = "120 Hz All Apps"
            mainStatusText.setTextColor(textPrimary)
            mainSubText.text = "Standby • Turn on to lock 120 Hz"
        }

        when (ShizukuBridge.currentStatus) {
            PrivilegeStatus.ACTIVE -> {
                shizukuSubText.text = "Authorized & ready"
                shizukuPill.text = "Ready"
                stylePill(shizukuPill, okColor)
            }
            PrivilegeStatus.NOT_AUTHORIZED -> {
                shizukuSubText.text = "Running — tap to grant permission"
                shizukuPill.text = "Grant"
                stylePill(shizukuPill, warnColor)
            }
            PrivilegeStatus.NOT_RUNNING -> {
                shizukuSubText.text = "Installed — tap to open Shizuku"
                shizukuPill.text = "Start"
                stylePill(shizukuPill, warnColor)
            }
            PrivilegeStatus.NOT_AVAILABLE -> {
                shizukuSubText.text = "Shizuku app not installed"
                shizukuPill.text = "Missing"
                stylePill(shizukuPill, warnColor)
            }
        }

        val pm = getSystemService(PowerManager::class.java)
        val ignoring = pm?.isIgnoringBatteryOptimizations(packageName) == true
        if (ignoring) {
            batterySubText.text = "Unrestricted • Keeps 120 Hz active"
            batteryPill.text = "Done"
            stylePill(batteryPill, okColor)
        } else {
            batterySubText.text = "Restricted • Tap to remove limit"
            batteryPill.text = "Fix"
            stylePill(batteryPill, warnColor)
        }
    }

    private fun onToggle120Hz(enable: Boolean) {
        if (!enable) {
            RefreshRateEngine.disableAndRestore(this) {
                renderState()
                toast("120 Hz lock disabled")
            }
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_POST_NOTIFICATIONS)
        }

        if (ShizukuBridge.isAuthorized()) {
            enableEngine()
            return
        }

        val status = ShizukuBridge.refreshStatus(this)
        if (status == PrivilegeStatus.NOT_AUTHORIZED) {
            ShizukuBridge.requestPermission(this) { granted ->
                if (granted) {
                    enableEngine()
                } else {
                    revertSwitch()
                    toast("Shizuku permission denied")
                }
            }
        } else {
            revertSwitch()
            toast(
                when (status) {
                    PrivilegeStatus.NOT_RUNNING -> "Start Shizuku app first"
                    PrivilegeStatus.NOT_AVAILABLE -> "Install Shizuku app first"
                    else -> "Authorize Shizuku first"
                }
            )
        }
    }

    private fun enableEngine() {
        RefreshRateEngine.enable120Hz(this) { ok ->
            renderState()
            toast(if (ok) "120 Hz locked for all apps" else "Grant Shizuku permission first")
        }
    }

    private fun revertSwitch() {
        suppressToggleCallback = true
        toggle120Switch.isChecked = false
        suppressToggleCallback = false
        renderState()
    }

    private fun onShizukuClicked() {
        when (ShizukuBridge.refreshStatus(this)) {
            PrivilegeStatus.ACTIVE -> {
                bgExecutor.execute { ShizukuBridge.grantRefreshPermissions(this) }
                toast("Shizuku permission already granted")
                renderState()
            }
            PrivilegeStatus.NOT_AUTHORIZED -> {
                ShizukuBridge.requestPermission(this) { granted ->
                    if (granted) {
                        bgExecutor.execute { ShizukuBridge.grantRefreshPermissions(this) }
                        toast("Shizuku permission granted")
                    } else {
                        toast("Shizuku permission denied")
                    }
                    renderState()
                }
            }
            PrivilegeStatus.NOT_RUNNING -> {
                val launch = packageManager.getLaunchIntentForPackage(ShizukuBridge.SHIZUKU_PACKAGE)
                if (launch != null) {
                    startActivity(launch)
                } else {
                    toast("Start Shizuku app first")
                }
            }
            PrivilegeStatus.NOT_AVAILABLE -> {
                toast("Shizuku app is not installed")
            }
        }
    }

    @SuppressLint("BatteryLife")
    private fun onBatteryClicked() {
        val pm = getSystemService(PowerManager::class.java)
        if (pm != null && pm.isIgnoringBatteryOptimizations(packageName)) {
            toast("Battery restriction already removed")
            return
        }
        val direct = Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            Uri.parse("package:$packageName")
        )
        runCatching { startActivity(direct) }.onFailure {
            runCatching {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            }.onFailure {
                onAutoStartClicked()
            }
        }
    }

    private fun onAutoStartClicked() {
        val candidates = listOf(
            Intent().setComponent(
                ComponentName(
                    "com.miui.securitycenter",
                    "com.miui.permcenter.autostart.AutoStartManagementActivity"
                )
            ),
            Intent("miui.intent.action.OP_AUTO_START").addCategory(Intent.CATEGORY_DEFAULT),
            Intent().setComponent(
                ComponentName(
                    "com.coloros.safecenter",
                    "com.coloros.safecenter.permission.startup.StartupAppListActivity"
                )
            ),
            Intent().setComponent(
                ComponentName(
                    "com.oplus.safecenter",
                    "com.oplus.safecenter.permission.startup.StartupAppListActivity"
                )
            ),
            Intent().setComponent(
                ComponentName(
                    "com.iqoo.secure",
                    "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity"
                )
            ),
            Intent().setComponent(
                ComponentName(
                    "com.vivo.permissionmanager",
                    "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"
                )
            ),
            Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", packageName, null)
            )
        )
        for (intent in candidates) {
            if (runCatching { startActivity(intent) }.isSuccess) return
        }
        toast("Open App Info to enable Autostart")
    }

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }
}
