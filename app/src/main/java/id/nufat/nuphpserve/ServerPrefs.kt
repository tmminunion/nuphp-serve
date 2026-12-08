package id.nufat.nuphpserve

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList

object ServerPrefs {
    private const val PREF = "nuphp_serve_prefs"
    private const val KEY_PORT = "http_port"
    private const val KEY_ACTIVE_PROJECT = "active_project"
    private const val KEY_AUTO_START = "auto_start_boot"
    private const val KEY_WAKE_LOCK = "wake_lock"

    fun getPort(context: Context): Int =
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE).getInt(KEY_PORT, 8080)

    fun setPort(context: Context, port: Int) {
        val safe = port.coerceIn(1024, 65535)
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putInt(KEY_PORT, safe).apply()
    }

    fun getActiveProject(context: Context): String =
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString(KEY_ACTIVE_PROJECT, "starter") ?: "starter"

    fun setActiveProject(context: Context, slug: String) {
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putString(KEY_ACTIVE_PROJECT, slug).apply()
    }

    fun isAutoStartEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE).getBoolean(KEY_AUTO_START, false)

    fun setAutoStartEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putBoolean(KEY_AUTO_START, enabled).apply()
    }

    fun isWakeLockEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE).getBoolean(KEY_WAKE_LOCK, true)

    fun setWakeLockEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putBoolean(KEY_WAKE_LOCK, enabled).apply()
    }
}

object ServerLog {
    private val entries = CopyOnWriteArrayList<String>()
    private val listeners = CopyOnWriteArrayList<() -> Unit>()
    private val fmt = SimpleDateFormat("HH:mm:ss", Locale.US)

    fun add(msg: String) {
        entries.add(0, "[${fmt.format(Date())}] $msg")
        while (entries.size > 80) {
            entries.removeAt(entries.size - 1)
        }
        for (l in listeners) {
            try { l() } catch (_: Throwable) {}
        }
    }

    fun snapshot(): String = entries.joinToString("\n")

    fun clear() {
        entries.clear()
        for (l in listeners) {
            try { l() } catch (_: Throwable) {}
        }
    }

    fun subscribe(listener: () -> Unit) { listeners.add(listener) }
    fun unsubscribe(listener: () -> Unit) { listeners.remove(listener) }
}
