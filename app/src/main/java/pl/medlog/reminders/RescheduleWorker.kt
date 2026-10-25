package pl.medlog.reminders

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import pl.medlog.MedlogApp
import java.util.concurrent.TimeUnit

/** Safety net: re-evaluates and reschedules reminders once a day, and right after boot. */
class RescheduleWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as MedlogApp).container
        container.repository.rebuild()
        container.reminderScheduler.rescheduleAll()
        return Result.success()
    }

    companion object {
        private const val UNIQUE = "medlog-reschedule-daily"

        fun enqueuePeriodic(context: Context) {
            val request = PeriodicWorkRequestBuilder<RescheduleWorker>(1, TimeUnit.DAYS)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE, ExistingPeriodicWorkPolicy.KEEP, request,
            )
        }

        fun enqueueOnce(context: Context) {
            WorkManager.getInstance(context).enqueue(
                androidx.work.OneTimeWorkRequestBuilder<RescheduleWorker>().build(),
            )
        }
    }
}
