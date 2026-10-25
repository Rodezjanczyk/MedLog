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

    private enum class Slot { WARN, DUE, OVERDUE_12, OVERDUE_24 }

    suspend fun rescheduleAll() {
        Notifications.ensureChannels(context)
        val settings = currentSettings()
        val active = db.projectionDao().activeNow()

        state.scheduledCodes().forEach { cancel(it) }

        val now = System.currentTimeMillis()
        val newCodes = mutableSetOf<Int>()

        for (p in active) {
            for (slot in Slot.entries) {
                val baseTime = when (slot) {
                    Slot.WARN -> p.plannedChangeAt - p.warnBeforeHours * 3_600_000L
                    Slot.DUE -> p.plannedChangeAt
                    Slot.OVERDUE_12 -> p.plannedChangeAt + 12 * 3_600_000L
                    Slot.OVERDUE_24 -> p.plannedChangeAt + 24 * 3_600_000L
                }
                val triggerAt = avoidQuietHours(baseTime, settings)
                // schedule future triggers; also nudge a just-missed DUE shortly after boot
                val effective = when {
                    triggerAt > now -> triggerAt
                    slot == Slot.DUE && p.plannedChangeAt in (now - 36 * 3_600_000L)..now -> now + 60_000L
                    else -> continue
                }
                val code = requestCode(p.id, slot.ordinal)
                schedule(code, effective, titleFor(p, slot), textFor(p, slot))
                newCodes += code
            }
        }
        state.setScheduledCodes(newCodes)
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
        val canExact = alarms.canScheduleExactAlarms()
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
            Slot.OVERDUE_12, Slot.OVERDUE_24 -> "$what — wymiana zaległa"
        }
    }

    private fun textFor(p: PlacementProjection, slot: Slot): String {
        val model = p.model.ifBlank { Category.parse(p.category).plLabel }
        val site = BodySite.parse(p.site).plLabel
        return when (slot) {
            Slot.WARN -> "$model, $site — planowa wymiana za ${p.warnBeforeHours} h."
            Slot.DUE -> "$model, $site — minął zaplanowany czas noszenia."
            Slot.OVERDUE_12 -> "$model, $site — 12 h po terminie wymiany."
            Slot.OVERDUE_24 -> "$model, $site — 24 h po terminie wymiany."
        }
    }

    private fun requestCode(placementId: String, slotOrdinal: Int): Int =
        ((placementId.hashCode().absoluteValue % 100_000) * 10 + slotOrdinal)

    private suspend fun currentSettings(): MedlogSettings = settingsStore.settings.first()
}
