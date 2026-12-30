package io.github.rotationboard.alarm

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import io.github.rotationboard.R
import io.github.rotationboard.core.AlarmMode
import io.github.rotationboard.core.AlarmSettings

object AlarmNotifier {
    private const val ID = 1

    fun hasPermission(context: Context): Boolean =
        (Build.VERSION.SDK_INT < 33 ||
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
            context.getSystemService(NotificationManager::class.java).areNotificationsEnabled()

    fun canFullScreen(context: Context): Boolean =
        Build.VERSION.SDK_INT < 34 ||
            context.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()

    fun cancel(context: Context) = context.getSystemService(NotificationManager::class.java).cancel(ID)

    /** 채널은 만든 뒤 소리·진동을 바꿀 수 없어서 방식마다 하나씩 둔다. */
    private fun channel(context: Context, mode: AlarmMode): String {
        val (id, name) = when (mode) {
            AlarmMode.SOUND_VIBRATE -> "shift_sound" to "교대 알람 (소리+진동)"
            AlarmMode.VIBRATE -> "shift_vibrate" to "교대 알람 (진동)"
            AlarmMode.SILENT -> "shift_silent" to "교대 알람 (무음)"
        }
        val channel = NotificationChannel(id, name, NotificationManager.IMPORTANCE_HIGH)
        val audio = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        if (mode == AlarmMode.SOUND_VIBRATE) {
            channel.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM), audio)
        } else {
            channel.setSound(null, null)
        }
        channel.enableVibration(mode != AlarmMode.SILENT)
        if (mode != AlarmMode.SILENT) channel.vibrationPattern = longArrayOf(0, 600, 400, 600, 400)
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        return id
    }

    fun show(context: Context, settings: AlarmSettings, text: String) {
        if (!hasPermission(context)) return
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val dismiss = PendingIntent.getBroadcast(
            context, 1, Intent(context, AlarmReceiver::class.java).setAction(AlarmReceiver.ACTION_DISMISS), flags,
        )
        val builder = Notification.Builder(context, channel(context, settings.mode))
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(text)
            .setContentText("눌러서 끄기")
            .setCategory(Notification.CATEGORY_ALARM)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setContentIntent(dismiss)
            .addAction(Notification.Action.Builder(null, "끄기", dismiss).build())
        if (settings.durationSec > 0) builder.setTimeoutAfter(settings.durationSec * 1000L)
        if (!settings.headsUpOnly) {
            val screen = PendingIntent.getActivity(
                context, 2,
                Intent(context, AlarmActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    .putExtra(AlarmActivity.EXTRA_TEXT, text)
                    .putExtra(AlarmActivity.EXTRA_DURATION, settings.durationSec),
                flags,
            )
            builder.setContentIntent(screen).setFullScreenIntent(screen, true)
        }
        val notification = builder.build()
        // 소리·진동이 있으면 확인하거나 시간이 다할 때까지 반복한다.
        if (settings.mode != AlarmMode.SILENT) notification.flags = notification.flags or Notification.FLAG_INSISTENT
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.cancel(ID)
        manager.notify(ID, notification)
    }
}
