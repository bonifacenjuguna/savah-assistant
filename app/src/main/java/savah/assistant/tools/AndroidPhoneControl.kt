package savah.assistant.tools

import android.app.ActivityManager
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.provider.AlarmClock
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.BatteryManager
import android.os.Environment
import android.os.StatFs
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import android.view.KeyEvent

class AndroidPhoneControl(private val context: Context) : PhoneControl {
    override fun battery(): String {
        val b = context.getSystemService(BatteryManager::class.java)
        val level = b.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        // isCharging stays false on slow chargers and just after plugging in, so also ask what is plugged in.
        val now = context.registerReceiver(null, android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED))
        val plugged = (now?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
        val full = now?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) == BatteryManager.BATTERY_STATUS_FULL
        return "Battery $level%" + when {
            full && plugged -> ", full and plugged in."
            b.isCharging -> ", charging."
            plugged -> ", plugged in (charging slowly or paused)."
            else -> ", not charging."
        }
    }

    override fun storage(): String {
        val s = StatFs(Environment.getDataDirectory().path)
        val gb = 1_000_000_000L
        return String.format(java.util.Locale.ROOT, "%.1f GB free of %.1f GB.", s.availableBytes.toDouble() / gb, s.totalBytes.toDouble() / gb)
    }

    override fun network(): String {
        val c = context.getSystemService(ConnectivityManager::class.java)
        val n = c.getNetworkCapabilities(c.activeNetwork)
        return when {
            n == null -> "Offline."
            n.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "On Wi-Fi."
            n.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "On mobile data."
            else -> "Connected."
        }
    }

    override fun torch(on: Boolean): String {
        val c = context.getSystemService(CameraManager::class.java)
        val id = c.cameraIdList.firstOrNull { c.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
            ?: throw IllegalStateException("This phone has no torch.")
        c.setTorchMode(id, on)
        return if (on) "Torch on." else "Torch off."
    }

    override fun volume(percent: Int): String {
        val a = context.getSystemService(AudioManager::class.java)
        val max = a.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        a.setStreamVolume(AudioManager.STREAM_MUSIC, (max * percent + 50) / 100, 0)
        return "Media volume set to $percent%."
    }

    override fun media(action: String): String {
        val code = when (action) {
            "next" -> KeyEvent.KEYCODE_MEDIA_NEXT
            "previous" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            else -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
        }
        val a = context.getSystemService(AudioManager::class.java)
        a.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        a.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
        return "Sent $action to the player."
    }

    @Suppress("DEPRECATION")
    override fun vibrate(ms: Long): String {
        context.getSystemService(Vibrator::class.java).vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
        return "Vibrated for $ms ms."
    }

    override fun copy(text: String): String {
        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Savah", text))
        return "Copied ${text.length} characters."
    }

    override fun settingsPage(page: String): String {
        val action = when (page) {
            "wifi" -> Settings.ACTION_WIFI_SETTINGS
            "bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS
            "battery" -> Settings.ACTION_BATTERY_SAVER_SETTINGS
            "display" -> Settings.ACTION_DISPLAY_SETTINGS
            "sound" -> Settings.ACTION_SOUND_SETTINGS
            "location" -> Settings.ACTION_LOCATION_SOURCE_SETTINGS
            else -> Settings.ACTION_APPLICATION_SETTINGS
        }
        context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return "Asked Android to open the $page settings."
    }

    override fun link(url: String): String {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return "Asked Android to open the link."
    }

    private fun start(intent: Intent, said: String): String {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return said
    }

    override fun notify(title: String, text: String): String {
        val m = context.getSystemService(NotificationManager::class.java)
        check(m.areNotificationsEnabled()) { "Notifications are off for Savah." }
        m.createNotificationChannel(NotificationChannel("tools", "Tool messages", NotificationManager.IMPORTANCE_DEFAULT))
        m.notify((System.currentTimeMillis() % 100000).toInt(), Notification.Builder(context, "tools")
            .setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle(title).setContentText(text).setAutoCancel(true).build())
        return "Notification shown."
    }

    override fun share(text: String) = start(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Share"), "Share sheet opened.")
    override fun dial(number: String) = start(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null)), "Dialler opened.")
    override fun sms(number: String, text: String) = start(Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", number, null)).putExtra("sms_body", text), "Message ready to send.")
    override fun email(to: String, subject: String, body: String) =
        start(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")).putExtra(Intent.EXTRA_EMAIL, arrayOf(to)).putExtra(Intent.EXTRA_SUBJECT, subject).putExtra(Intent.EXTRA_TEXT, body), "Email ready to send.")
    override fun map(place: String) = start(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(place))), "Map opened.")
    override fun webSearch(query: String) = start(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(query))), "Search opened.")
    override fun alarm(hour: Int, minute: Int, label: String) = start(
        Intent(AlarmClock.ACTION_SET_ALARM).putExtra(AlarmClock.EXTRA_HOUR, hour).putExtra(AlarmClock.EXTRA_MINUTES, minute)
            .putExtra(AlarmClock.EXTRA_MESSAGE, label).putExtra(AlarmClock.EXTRA_SKIP_UI, true), "Asked the clock app for an alarm.")
    override fun timer(seconds: Int) = start(Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH, seconds).putExtra(AlarmClock.EXTRA_SKIP_UI, true), "Asked the clock app for a timer.")

    override fun apps(contains: String): String {
        val pm = context.packageManager
        val names = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .map { it.loadLabel(pm).toString() }.filter { it.contains(contains, true) }.distinct().sorted()
        return "${names.size} app(s): " + names.take(60).joinToString(", ")
    }

    override fun memory(): String {
        val info = ActivityManager.MemoryInfo()
        context.getSystemService(ActivityManager::class.java).getMemoryInfo(info)
        return "${info.availMem / 1_000_000} MB free of ${info.totalMem / 1_000_000} MB."
    }

    override fun screenState(): String {
        val on = context.getSystemService(PowerManager::class.java).isInteractive
        val locked = context.getSystemService(KeyguardManager::class.java).isKeyguardLocked
        return "Screen " + (if (on) "on" else "off") + ", " + (if (locked) "locked." else "unlocked.")
    }

    override fun deviceInfo() = "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}, up ${SystemClock.elapsedRealtime() / 3_600_000} hour(s)."

    override fun ringer(): String {
        val a = context.getSystemService(AudioManager::class.java)
        val mode = when (a.ringerMode) { AudioManager.RINGER_MODE_SILENT -> "silent"; AudioManager.RINGER_MODE_VIBRATE -> "vibrate"; else -> "normal" }
        return "Ringer $mode, media ${a.getStreamVolume(AudioManager.STREAM_MUSIC)} of ${a.getStreamMaxVolume(AudioManager.STREAM_MUSIC)}."
    }
}
