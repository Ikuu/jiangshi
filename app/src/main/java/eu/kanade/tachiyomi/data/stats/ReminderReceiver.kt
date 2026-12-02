package eu.kanade.tachiyomi.data.stats

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.content.getSystemService
import co.touchlab.kermit.Logger
import eu.kanade.tachiyomi.util.system.launchIO
import eu.kanade.tachiyomi.util.system.workManager
import java.time.ZonedDateTime

/**
 * Posts the streak reminder and weekly recap when their alarms go off. Alarms don't survive a restart or an app
 * update, and a new time zone moves the evening, so those set both alarms again.
 */
class ReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val appContext = context.applicationContext
        val result = goAsync()
        launchIO {
            try {
                when (intent.action) {
                    StreakReminder.ACTION -> StreakReminder.run(appContext)
                    WeeklyRecapReminder.ACTION -> WeeklyRecapReminder.run(appContext)
                    else -> setupAll(appContext)
                }
            } catch (e: Exception) {
                Logger.e(e) { "Could not handle ${intent.action}" }
            } finally {
                result.finish()
            }
        }
    }

    companion object {
        /** Sets every reminder again, in case the clock or time zone changed while the app was closed. */
        fun setupAll(context: Context) {
            // Up to 1.11 these were WorkManager jobs; any still queued would fail to start now the workers are gone
            context.workManager.cancelUniqueWork("StreakReminder")
            context.workManager.cancelUniqueWork("WeeklyRecap")
            StreakReminder.setupTask(context)
            WeeklyRecapReminder.setupTask(context)
        }

        /**
         * Sets the alarm for [action] to go off at [time], replacing any set before. Exact and allowed while
         * idle, so a tablet left on the side still gets it on time.
         */
        fun set(context: Context, action: String, time: ZonedDateTime) {
            val alarmManager = context.getSystemService<AlarmManager>() ?: return
            val millis = time.toInstant().toEpochMilli()
            val intent = pendingIntent(context, action)
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, intent)
            } else {
                // Shouldn't happen, as USE_EXACT_ALARM is granted on install, but a window still beats nothing
                alarmManager.setWindow(AlarmManager.RTC_WAKEUP, millis, WINDOW, intent)
            }
        }

        fun cancel(context: Context, action: String) {
            context.getSystemService<AlarmManager>()?.cancel(pendingIntent(context, action))
        }

        private fun pendingIntent(context: Context, action: String): PendingIntent = PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, ReminderReceiver::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        private const val WINDOW = 15 * 60 * 1000L
    }
}
