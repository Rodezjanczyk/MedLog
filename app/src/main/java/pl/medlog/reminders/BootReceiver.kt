package pl.medlog.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Reschedules reminders after a reboot (alarms don't survive it), an app update, a time-zone /
 * clock change (quiet-hours shifts are computed in local time) and when the user grants exact
 * alarms on Android 12 (pending alarms were set inexact).
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            // Alarms were lost while the phone was off: also re-show a DUE that passed meanwhile.
            Intent.ACTION_BOOT_COMPLETED,
            -> RescheduleWorker.enqueueOnce(context, catchUpMissedDue = true)

            // No catch-up here: it would repeat a DUE the user already saw before the update.
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_TIME_CHANGED,
            ACTION_EXACT_ALARM_PERMISSION_CHANGED,
            -> RescheduleWorker.enqueueOnce(context)
        }
    }

    companion object {
        /** AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED (API 31), as a literal for minSdk 26. */
        const val ACTION_EXACT_ALARM_PERMISSION_CHANGED =
            "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED"
    }
}
