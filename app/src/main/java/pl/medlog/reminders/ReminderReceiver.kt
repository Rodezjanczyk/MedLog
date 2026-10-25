package pl.medlog.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Fired by AlarmManager when a placement change is due (or overdue). Each firing triggers a
 * reschedule so the next daily overdue nudge gets planned (see [ReminderPlan]).
 */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getIntExtra(EXTRA_NOTIF_ID, 0)
        val title = intent.getStringExtra(EXTRA_TITLE) ?: return
        val text = intent.getStringExtra(EXTRA_TEXT) ?: return
        Notifications.show(context, id, title, text)
        RescheduleWorker.enqueueOnce(context)
    }

    companion object {
        const val EXTRA_NOTIF_ID = "notifId"
        const val EXTRA_TITLE = "title"
        const val EXTRA_TEXT = "text"
    }
}
