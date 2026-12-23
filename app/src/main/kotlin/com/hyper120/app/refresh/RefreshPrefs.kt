package com.hyper120.app.refresh

import android.content.Context
import android.content.SharedPreferences

class RefreshPrefs(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("hyper120_prefs", Context.MODE_PRIVATE)

    var enabled: Boolean
        get() = prefs.getBoolean("rr_120_enabled", false)
        set(value) = prefs.edit().putBoolean("rr_120_enabled", value).apply()

    fun hasBackupKey(key: String): Boolean = prefs.contains("backup_$key")

    fun saveBackupKey(key: String, value: String?) {
        if (!hasBackupKey(key)) {
            prefs.edit().putString("backup_$key", value ?: "__NULL__").apply()
        }
    }

    fun popBackupKey(key: String): Pair<Boolean, String?> {
        if (!hasBackupKey(key)) return false to null
        val v = prefs.getString("backup_$key", "__NULL__")
        prefs.edit().remove("backup_$key").apply()
        return true to (if (v == "__NULL__") null else v)
    }
}
