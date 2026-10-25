package pl.medlog.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Reschedules reminders after reboot or app update (exact alarms don't survive either). */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            -> RescheduleWorker.enqueueOnce(context)
        }
    }
}
