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
import io.github.rotationboard.core.AlarmPopupStyle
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

    /** 알림(소리·진동)과 알약 바를 함께 닫는다. */
    fun cancel(context: Context) {
        AlarmPillOverlay.hide()
        context.getSystemService(NotificationManager::class.java).cancel(ID)
    }

    /** 채널은 만든 뒤 소리·진동을 바꿀 수 없어서 방식마다 하나씩 둔다. */
    private fun channel(context: Context, mode: AlarmMode, pill: Boolean): String {
        val (key, title) = when (mode) {
            AlarmMode.SOUND_VIBRATE -> "sound" to "소리+진동"
            AlarmMode.VIBRATE -> "vibrate" to "진동"
            AlarmMode.SILENT -> "silent" to "무음"
        }
        // 알약 바가 있을 때는 상단 배너가 겹치지 않게 중요도를 낮춘다.
        val id = if (pill) "shift_pill_$key" else "shift_$key"
        val name = if (pill) "교대 알람 작은 바 ($title)" else "교대 알람 ($title)"
        val importance = when {
            !pill -> NotificationManager.IMPORTANCE_HIGH
            mode == AlarmMode.SILENT -> NotificationManager.IMPORTANCE_LOW
            else -> NotificationManager.IMPORTANCE_DEFAULT
        }
        val channel = NotificationChannel(id, name, importance)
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
        AlarmPillOverlay.hide()
        // 알약 바를 띄울 수 없으면(권한 없음·잠금 화면) 상단 배너로 알린다.
        val pill = settings.popupStyle == AlarmPopupStyle.PILL && AlarmPillOverlay.canShow(context) &&
            AlarmPillOverlay.show(context, text, settings.pillColor, settings.durationSec)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val dismiss = PendingIntent.getBroadcast(
            context, 1, Intent(context, AlarmReceiver::class.java).setAction(AlarmReceiver.ACTION_DISMISS), flags,
        )
        val builder = Notification.Builder(context, channel(context, settings.mode, pill))
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(text)
            .setContentText("눌러서 끄기")
            .setCategory(Notification.CATEGORY_ALARM)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setContentIntent(dismiss)
            .setDeleteIntent(dismiss)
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
