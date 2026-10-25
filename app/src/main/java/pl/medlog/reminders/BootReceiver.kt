package pl.medlog.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Reschedules reminders after reboot or app update (exact alarms don't survive either), and
 * after a time-zone / clock change (quiet-hours shifts are computed in local time).
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            // Alarms were lost: also re-show a DUE that passed meanwhile.
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            -> RescheduleWorker.enqueueOnce(context, catchUpMissedDue = true)

            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_TIME_CHANGED,
            -> RescheduleWorker.enqueueOnce(context)
        }
    }
}
