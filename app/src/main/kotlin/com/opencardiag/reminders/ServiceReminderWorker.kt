package com.opencardiag.reminders

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.opencardiag.OcdApplication
import com.opencardiag.garage.Reminders
import kotlinx.coroutines.flow.first
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.concurrent.TimeUnit

/** The daily, fully offline check: compares the garage with today's date and announces newly due services. */
class ServiceReminderWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as OcdApplication
        if (!app.settings.remindersEnabled.first()) return Result.success()
        app.garage.load()
        val data = app.garage.data.value
        val pending = Reminders.pending(data, LocalDate.now().toEpochDay())
        // Only what was actually shown counts as announced; blocked notifications are retried on later days.
        if (ReminderNotifier.show(applicationContext, pending)) {
            app.garage.markNotified(pending.associate { it.due.plan.id to it.due.status })
        }
        return Result.success()
    }

    companion object {
        private const val DAILY = "service-reminders-daily"
        private const val NOW = "service-reminders-now"
        private val CHECK_TIME: LocalTime = LocalTime.of(9, 0)

        /** Schedules (or cancels) the daily check. Safe to call on every start: an existing schedule is kept. */
        fun sync(
            context: Context,
            enabled: Boolean,
        ) {
            val work = WorkManager.getInstance(context)
            if (!enabled) {
                work.cancelUniqueWork(DAILY)
                work.cancelUniqueWork(NOW)
                return
            }
            val daily =
                PeriodicWorkRequestBuilder<ServiceReminderWorker>(1, TimeUnit.DAYS)
                    .setInitialDelay(untilNextCheck(LocalDateTime.now()).toMinutes(), TimeUnit.MINUTES)
                    .build()
            work.enqueueUniquePeriodicWork(DAILY, ExistingPeriodicWorkPolicy.KEEP, daily)
            // Check once right away too, so a service that is already due isn't left until tomorrow morning.
            work.enqueueUniqueWork(
                NOW,
                ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<ServiceReminderWorker>().build(),
            )
        }

        /**
         * Checks once now, for example after a new odometer reading reached a service's next km. Does nothing when
         * reminders are off: the worker reads the setting itself.
         */
        fun checkNow(context: Context) {
            WorkManager
                .getInstance(context)
                .enqueueUniqueWork(
                    NOW,
                    ExistingWorkPolicy.REPLACE,
                    OneTimeWorkRequestBuilder<ServiceReminderWorker>().build(),
                )
        }

        /** Reminders arrive in the morning rather than at whatever hour the app was installed. */
        internal fun untilNextCheck(now: LocalDateTime): Duration {
            val today = now.toLocalDate().atTime(CHECK_TIME)
            val next = if (now.isBefore(today)) today else today.plusDays(1)
            return Duration.between(now, next)
        }
    }
}
