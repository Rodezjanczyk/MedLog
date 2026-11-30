package pl.medlog.reminders

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import pl.medlog.data.db.MedlogDatabase
import pl.medlog.data.db.PlacementProjection
import pl.medlog.data.model.BodySite
import pl.medlog.data.model.Category
import pl.medlog.data.settings.MedlogSettings
import pl.medlog.data.settings.SettingsStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.withLock
import pl.medlog.reminders.ReminderPlan.Slot
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import kotlin.math.absoluteValue

class ReminderScheduler(
    private val context: Context,
    private val db: MedlogDatabase,
    private val settingsStore: SettingsStore,
    private val state: RemindersStateStore,
) {
    private val alarms = context.getSystemService(AlarmManager::class.java)

    /**
     * @param catchUpMissedDue re-show a DUE reminder whose alarm was lost (device off / app
     *   updated). Only for those cases — elsewhere it would repeat a DUE that already fired.
     */
    suspend fun rescheduleAll(catchUpMissedDue: Boolean = false) = lock.withLock {
        rescheduleLocked(catchUpMissedDue)
    }

    private suspend fun rescheduleLocked(catchUpMissedDue: Boolean) {
        Notifications.ensureChannels(context)
        val settings = currentSettings()
        val active = db.projectionDao().activeNow()

        state.scheduledCodes().forEach { cancel(it) }

        val now = System.currentTimeMillis()
        val newCodes = mutableSetOf<Int>()

        for (p in active) {
            if (!ReminderPlan.remindsFor(Category.parse(p.category), settings.sensorReminders)) continue
            for (planned in ReminderPlan.forPlacement(p.plannedChangeAt, p.warnBeforeHours, now)) {
                val triggerAt = avoidQuietHours(planned.at, settings)
                // schedule future triggers; after boot/update also nudge a just-missed DUE
                val effective = when {
                    triggerAt > now -> triggerAt
                    catchUpMissedDue && planned.slot == Slot.DUE &&
                        p.plannedChangeAt in (now - 36 * 3_600_000L)..now -> avoidQuietHours(now + 60_000L, settings)
                    else -> continue
                }
                val code = requestCode(p.id, planned.slot.ordinal)
                schedule(code, effective, titleFor(p, planned.slot), textFor(p, planned))
                newCodes += code
            }
        }
        state.setScheduledCodes(newCodes)
        clearStaleNotifications(active)
    }

    /** Drop shown reminders of placements that are no longer active (e.g. after a replacement). */
    private fun clearStaleNotifications(active: List<PlacementProjection>) {
        val mgr = context.getSystemService(android.app.NotificationManager::class.java)
        val live = active.flatMap { p -> Slot.entries.map { requestCode(p.id, it.ordinal) } }.toSet()
        mgr.activeNotifications
            .filter { it.id >= 10 && it.id !in live } // ids < 10 = test notification
            .forEach { mgr.cancel(it.id) }
    }

    companion object {
        /** One reschedule at a time: UI writes, fired reminders and boot can overlap. */
        private val lock = kotlinx.coroutines.sync.Mutex()
    }

    fun cancelAllKnown(codes: Set<Int>) = codes.forEach { cancel(it) }

    @SuppressLint("MissingPermission")
    private fun schedule(code: Int, triggerAtMillis: Long, title: String, text: String) {
        val pi = PendingIntent.getBroadcast(
            context, code,
            Intent(context, ReminderReceiver::class.java).apply {
                putExtra(ReminderReceiver.EXTRA_NOTIF_ID, code)
                putExtra(ReminderReceiver.EXTRA_TITLE, title)
                putExtra(ReminderReceiver.EXTRA_TEXT, text)
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        // Below Android 12 exact alarms need no permission.
        val canExact = android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()
        if (canExact) {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
        } else {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pi)
        }
    }

    private fun cancel(code: Int) {
        val pi = PendingIntent.getBroadcast(
            context, code,
            Intent(context, ReminderReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE,
        )
        if (pi != null) {
            alarms.cancel(pi)
            pi.cancel()
        }
    }

    private fun avoidQuietHours(millis: Long, s: MedlogSettings): Long {
        if (s.quietStartHour == s.quietEndHour) return millis
        val zone = ZoneId.systemDefault()
        val dt = Instant.ofEpochMilli(millis).atZone(zone)
        val t = dt.toLocalTime()
        val start = LocalTime.of(s.quietStartHour, 0)
        val end = LocalTime.of(s.quietEndHour, 0)
        val inQuiet = if (start < end) t >= start && t < end else t >= start || t < end
        if (!inQuiet) return millis
        var target = dt.with(end)
        if (!target.isAfter(dt)) target = target.plusDays(1)
        return target.toInstant().toEpochMilli()
    }

    private fun titleFor(p: PlacementProjection, slot: Slot): String {
        val what = Category.parse(p.category).plLabel
        return when (slot) {
            Slot.WARN -> "$what — zbliża się wymiana"
            Slot.DUE -> "$what — wymień teraz"
            Slot.OVERDUE_12, Slot.OVERDUE_DAILY -> "$what — wymiana zaległa"
        }
    }

    private fun textFor(p: PlacementProjection, planned: ReminderPlan.Planned): String {
        val model = p.model.ifBlank { Category.parse(p.category).plLabel }
        val site = BodySite.parse(p.site).plLabel
        return when (planned.slot) {
            Slot.WARN -> "$model, $site — planowa wymiana za ${p.warnBeforeHours} h."
            Slot.DUE -> "$model, $site — minął zaplanowany czas noszenia."
            Slot.OVERDUE_12 -> "$model, $site — 12 h po terminie wymiany."
            Slot.OVERDUE_DAILY -> "$model, $site — ${planned.daysOverdue} ${if (planned.daysOverdue == 1) "dzień" else "dni"} po terminie wymiany."
        }
    }

    private fun requestCode(placementId: String, slotOrdinal: Int): Int =
        ((placementId.hashCode().absoluteValue % 100_000) * 10 + slotOrdinal)

    private suspend fun currentSettings(): MedlogSettings = settingsStore.settings.first()
}
