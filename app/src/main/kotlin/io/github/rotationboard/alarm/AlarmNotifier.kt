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
import android.widget.Toast
import io.github.rotationboard.R
import io.github.rotationboard.core.AlarmMode
import io.github.rotationboard.core.AlarmOutput
import io.github.rotationboard.core.AlarmPopupStyle
import io.github.rotationboard.core.AlarmSettings

object AlarmNotifier {
    const val ID = 1

    /** 열려 있는 전체화면 알람을 닫는다. */
    var closeScreen: (() -> Unit)? = null

    fun hasPermission(context: Context): Boolean =
        (Build.VERSION.SDK_INT < 33 ||
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
            context.getSystemService(NotificationManager::class.java).areNotificationsEnabled()

    fun canFullScreen(context: Context): Boolean =
        Build.VERSION.SDK_INT < 34 ||
            context.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()

    /** 알림·소리·진동·알약 바·전체화면을 함께 닫는다. */
    fun cancel(context: Context) {
        HeadsetButtons.stop()
        AlarmPillOverlay.hide()
        AlarmSoundService.stop(context)
        context.getSystemService(NotificationManager::class.java).cancel(ID)
        closeScreen?.invoke()
    }

    fun snooze(context: Context, text: String, minutes: Int) {
        cancel(context)
        AlarmScheduler.snooze(context, text, minutes)
        Toast.makeText(context.applicationContext, "${minutes}분 후 다시 알려드려요", Toast.LENGTH_SHORT).show()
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
        HeadsetButtons.stop()
        // 무음 알림은 울리지 않으므로 음악 조작을 가로채지 않는다.
        if (settings.headsetDoubleTapDismiss && settings.mode != AlarmMode.SILENT) {
            HeadsetButtons.start(context, settings.durationSec)
        }
        // 알약 바를 띄울 수 없으면(권한 없음·잠금 화면) 상단 배너로 알린다.
        val pill = settings.popupStyle == AlarmPopupStyle.PILL && AlarmPillOverlay.canShow(context) &&
            AlarmPillOverlay.show(context, text, settings)
        // '소리+진동' 은 직접 재생하고, 그럴 수 없으면 채널의 기본 알람음으로 울린다.
        if (settings.mode == AlarmMode.SOUND_VIBRATE && AlarmSoundService.start(context, settings, text, pill)) return
        AlarmSoundService.stop(context)
        showWithChannelSound(context, settings, text, pill)
    }

    /** 소리·진동을 알림 채널에 맡기는 알림 */
    fun showWithChannelSound(context: Context, settings: AlarmSettings, text: String, pill: Boolean) {
        // 여기서는 출력 장치를 고를 수 없으므로 '이어폰만' 은 스피커로 새지 않게 진동만 한다.
        val mode = if (settings.mode == AlarmMode.SOUND_VIBRATE && settings.outputMode == AlarmOutput.HEADSET) {
            AlarmMode.VIBRATE
        } else {
            settings.mode
        }
        val builder = builder(context, channel(context, mode, pill), settings, text)
        if (settings.durationSec > 0) builder.setTimeoutAfter(settings.durationSec * 1000L)
        val notification = builder.build()
        // 소리·진동이 있으면 확인하거나 시간이 다할 때까지 반복한다.
        if (settings.mode != AlarmMode.SILENT) notification.flags = notification.flags or Notification.FLAG_INSISTENT
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.cancel(ID)
        manager.notify(ID, notification)
    }

    /** 앱이 직접 소리를 낼 때 쓰는 알림. 채널에는 소리·진동이 없다. */
    fun ringingNotification(context: Context, settings: AlarmSettings, text: String, pill: Boolean): Notification {
        val id = if (pill) "shift_ring_pill" else "shift_ring"
        val channel = NotificationChannel(
            id,
            if (pill) "교대 알람 울림 (작은 바)" else "교대 알람 울림",
            if (pill) NotificationManager.IMPORTANCE_LOW else NotificationManager.IMPORTANCE_HIGH,
        )
        channel.setSound(null, null)
        channel.enableVibration(false)
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        val builder = builder(context, id, settings, text)
        if (Build.VERSION.SDK_INT >= 31) builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        return builder.build()
    }

    private fun builder(context: Context, channel: String, settings: AlarmSettings, text: String): Notification.Builder {
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        fun broadcast(code: Int, intent: Intent) = PendingIntent.getBroadcast(context, code, intent, flags)
        val receiver = Intent(context, AlarmReceiver::class.java)
        val dismiss = broadcast(1, Intent(receiver).setAction(AlarmReceiver.ACTION_DISMISS))
        val builder = Notification.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(text)
            .setContentText("눌러서 끄기")
            .setCategory(Notification.CATEGORY_ALARM)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setContentIntent(dismiss)
            .setDeleteIntent(dismiss)
        if (settings.snoozeMinutes > 0) {
            val snooze = broadcast(
                3,
                Intent(receiver).setAction(AlarmReceiver.ACTION_SNOOZE)
                    .putExtra(AlarmScheduler.EXTRA_TEXT, text)
                    .putExtra(AlarmScheduler.EXTRA_MINUTES, settings.snoozeMinutes),
            )
            builder.addAction(Notification.Action.Builder(null, "${settings.snoozeMinutes}분 후", snooze).build())
        }
        builder.addAction(Notification.Action.Builder(null, "끄기", dismiss).build())
        if (!settings.headsUpOnly) {
            val screen = PendingIntent.getActivity(
                context, 2,
                Intent(context, AlarmActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    .putExtra(AlarmActivity.EXTRA_TEXT, text)
                    .putExtra(AlarmActivity.EXTRA_DURATION, settings.durationSec)
                    .putExtra(AlarmActivity.EXTRA_SNOOZE, settings.snoozeMinutes),
                flags,
            )
            builder.setContentIntent(screen).setFullScreenIntent(screen, true)
        }
        return builder
    }
}
