package id.nufat.nuphpserve

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            if (!ServerPrefs.isAutoStartEnabled(context)) return
            try {
                ServerLog.add("Auto-start server ($action)...")
                NuHttpServerService.start(context)
            } catch (t: Throwable) {
                ServerLog.add("Boot start skipped: ${t.message}")
            }
        }
    }
}
