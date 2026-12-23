package savah.assistant.reminders

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import savah.assistant.R
import savah.assistant.data.ReminderDao
import savah.assistant.data.SavahDatabase
import savah.assistant.ui.MainActivity

/** Roadmap Step 2.3: alarms and notifications for the reminders table. Call off the main thread. */
object Reminders {
    private const val CHANNEL = "reminders"

    fun dao(context: Context): ReminderDao = savah.assistant.data.Databases.get(context).reminders()

    private fun alarmIntent(c: Context, id: Long): PendingIntent = PendingIntent.getBroadcast(
        c, 0,
        Intent(c, ReminderReceiver::class.java).setData(Uri.parse("savah://reminder/$id")),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    fun schedule(c: Context, id: Long, atMs: Long): Boolean {
        val alarms = c.getSystemService(AlarmManager::class.java)
        val exact = Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()
        if (exact) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMs, alarmIntent(c, id))
        else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMs, alarmIntent(c, id))
        return exact
    }

    fun delete(c: Context, id: Long) {
        c.getSystemService(AlarmManager::class.java).cancel(alarmIntent(c, id))
        dao(c).delete(id)
    }

    /** After a restart, update or app start: set future alarms again and show missed ones. */
    fun restore(c: Context) {
        val now = System.currentTimeMillis()
        dao(c).all().filter { !it.done }.forEach {
            if (it.remindAt > now) schedule(c, it.id, it.remindAt) else show(c, it.id)
        }
    }

    /** The title when the notification was shown now, otherwise null. */
    fun show(c: Context, id: Long): String? {
        val reminder = dao(c).get(id) ?: return null
        val manager = c.getSystemService(NotificationManager::class.java)
        if (!manager.areNotificationsEnabled() || dao(c).claim(id) != 1) return null
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Reminders", NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        manager.notify(
            "reminder", id.toInt(),
            NotificationCompat.Builder(c, CHANNEL).setSmallIcon(R.drawable.ic_logo).setContentTitle("Reminder")
                .setContentText(reminder.title).setContentIntent(open).setAutoCancel(true).build()
        )
        return reminder.title
    }

    /**
     * Says a reminder aloud when you switched that on. Never on a silent or vibrating phone, and the speaker itself
     * stays quiet in quiet hours, without headphones when asked, and while the microphone is open.
     */
    fun speak(c: Context, title: String) {
        val speaker = savah.assistant.speech.AndroidSpeaker.get(c)
        if (!speaker.store.settings().speakReminders) return
        if (c.getSystemService(android.media.AudioManager::class.java).ringerMode != android.media.AudioManager.RINGER_MODE_NORMAL) return
        // A receiver only gets a few seconds.
        kotlinx.coroutines.runBlocking { kotlinx.coroutines.withTimeoutOrNull(8_000) { speaker.say("Reminder. $title") } }
    }
}

/** Receives the alarm, and the system events after which alarms must be set again. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        val app = context.applicationContext
        Thread {
            try {
                val id = intent.data?.lastPathSegment?.toLongOrNull()
                // Only a ringing alarm is spoken, never the missed ones shown after a restart.
                if (id != null) Reminders.show(app, id)?.let { Reminders.speak(app, it) } else Reminders.restore(app)
            } catch (e: Exception) {
                android.util.Log.e("Reminders", "Reminder failed", e)
            } finally {
                pending.finish()
            }
        }.start()
    }
}
