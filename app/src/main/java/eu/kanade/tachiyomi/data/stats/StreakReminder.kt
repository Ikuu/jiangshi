package eu.kanade.tachiyomi.data.stats

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import co.touchlab.kermit.Logger
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.notification.Notifications
import eu.kanade.tachiyomi.data.preference.PreferencesHelper
import eu.kanade.tachiyomi.ui.main.MainActivity
import eu.kanade.tachiyomi.util.system.localeContext
import eu.kanade.tachiyomi.util.system.notification
import eu.kanade.tachiyomi.util.system.notificationManager
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import yokai.domain.stats.Streak
import yokai.domain.stats.StreakTier
import yokai.domain.stats.interactor.GetReadingSessions
import yokai.i18n.MR
import yokai.util.lang.getString

/**
 * Posts a reminder each evening at the time set if there's a reading streak going and nothing has been read
 * yet today. An alarm rather than a WorkManager job, which an idle tablet put off by hours, so the reminder
 * often came after the reading it was meant to prompt, or not at all. Each one sets the next, so the time
 * follows the device's clock and zone.
 */
object StreakReminder {
    const val ACTION = "eu.kanade.tachiyomi.STREAK_REMINDER"

    /** Sets the next reminder, or cancels it when reminders are off. */
    fun setupTask(context: Context, after: ZonedDateTime = ZonedDateTime.now()) {
        val preferences = Injekt.get<PreferencesHelper>()
        if (!preferences.streakReminder().get()) {
            ReminderReceiver.cancel(context, ACTION)
            return
        }
        ReminderReceiver.set(context, ACTION, nextRun(after, preferences.streakReminderHour().get()))
    }

    /** Called when the alarm goes off. */
    suspend fun run(context: Context) {
        val preferences = Injekt.get<PreferencesHelper>()
        if (!preferences.streakReminder().get()) return
        try {
            val sessions = Injekt.get<GetReadingSessions>().awaitAll()
            Streak.atRisk(sessions, Instant.now(), ZoneId.systemDefault())?.let { notify(context, it) }
        } catch (e: Exception) {
            Logger.e(e) { "Could not check the reading streak" }
        }
        // An alarm that goes off a moment early mustn't be set again for the same evening
        setupTask(context, after = ZonedDateTime.now().plusMinutes(5))
    }

    /** The first time the clock reads [hour]:00 after [after]. */
    internal fun nextRun(after: ZonedDateTime, hour: Int): ZonedDateTime {
        val today = after.toLocalDate().atTime(LocalTime.of(hour, 0)).atZone(after.zone)
        return if (today.isAfter(after)) today else today.plusDays(1)
    }

    /** Takes the reminder away, such as once something has been read. */
    fun dismiss(context: Context) {
        context.notificationManager.cancel(Notifications.ID_STREAK_REMINDER)
    }

    private fun notify(context: Context, streak: Int) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val tier = StreakTier.of(streak) ?: return
        val localized = context.localeContext
        val openStats = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java)
                .setAction(MainActivity.SHORTCUT_STATS)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = localized.notification(Notifications.CHANNEL_REMINDERS) {
            setSmallIcon(R.drawable.ic_jiangshi)
            setContentTitle(localized.getString(MR.plurals.streak_reminder_title, streak, tier.emoji, streak))
            setContentText(localized.getString(MR.strings.streak_reminder_body))
            setContentIntent(openStats)
            setAutoCancel(true)
        }
        context.notificationManager.notify(Notifications.ID_STREAK_REMINDER, notification)
    }
}
