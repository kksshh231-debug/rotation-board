package io.github.rotationboard.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import io.github.rotationboard.core.AlarmPlanner
import io.github.rotationboard.core.AppData
import java.time.LocalDateTime
import java.time.ZoneId

/** 다음 알람 한 건만 예약하고, 울릴 때마다 그다음 것을 다시 예약한다. */
object AlarmScheduler {
    const val ACTION_FIRE = "io.github.rotationboard.ALARM_FIRE"
    const val ACTION_TEST = "io.github.rotationboard.ALARM_TEST"
    const val ACTION_SNOOZED = "io.github.rotationboard.ALARM_SNOOZED"
    const val EXTRA_AT = "at"
    const val EXTRA_TEXT = "text"
    const val EXTRA_MINUTES = "minutes"

    fun canExact(context: Context): Boolean =
        Build.VERSION.SDK_INT < 31 || context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    /** 정확하지 않은 알람이 늦게 오는 동안 기다려 주는 시간 */
    private const val LATE_MINUTES = 15L

    /**
     * [keepOverdue] 가 true 면, 시각이 지났지만 아직 도착하지 않은 예약을 덮어쓰지 않는다.
     * 앱 화면에서 다시 예약할 때 쓴다.
     */
    fun reschedule(
        context: Context,
        data: AppData,
        after: LocalDateTime = LocalDateTime.now(),
        keepOverdue: Boolean = false,
    ) {
        val prefs = context.getSharedPreferences("alarm", Context.MODE_PRIVATE)
        if (keepOverdue && data.alarmSettings.enabled) {
            val waiting = prefs.getString(EXTRA_AT, null)
                ?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() }
            val overdue = waiting != null && !waiting.isAfter(after) &&
                waiting.isAfter(after.minusMinutes(LATE_MINUTES))
            if (overdue && AlarmPlanner.next(data, waiting!!.minusSeconds(1))?.triggerAt == waiting) return
        }
        val next = AlarmPlanner.next(data, after)
        val manager = context.getSystemService(AlarmManager::class.java)
        prefs.edit().putString(EXTRA_AT, next?.triggerAt?.toString()).apply()
        if (next == null) {
            manager.cancel(pending(context, ACTION_FIRE, null))
        } else {
            val millis = next.triggerAt.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            set(context, millis, pending(context, ACTION_FIRE, next.triggerAt.toString()))
        }
    }

    fun scheduleTest(context: Context) {
        set(context, System.currentTimeMillis() + 5_000, pending(context, ACTION_TEST, null))
    }

    /** [minutes] 분 뒤 한 번만 다시 울린다. 정기 알람 예약과는 별개다. */
    fun snooze(context: Context, text: String, minutes: Int) {
        set(context, System.currentTimeMillis() + minutes * 60_000L, snoozed(context, text))
    }

    fun cancelSnooze(context: Context) =
        context.getSystemService(AlarmManager::class.java).cancel(snoozed(context, null))

    private fun snoozed(context: Context, text: String?): PendingIntent {
        val intent = Intent(context, AlarmReceiver::class.java).setAction(ACTION_SNOOZED)
        if (text != null) intent.putExtra(EXTRA_TEXT, text)
        return PendingIntent.getBroadcast(
            context, 4, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun set(context: Context, millis: Long, intent: PendingIntent) {
        val manager = context.getSystemService(AlarmManager::class.java)
        val exact = canExact(context) && runCatching {
            manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, intent)
        }.isSuccess
        if (!exact) manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, intent)
    }

    private fun pending(context: Context, action: String, at: String?): PendingIntent {
        val intent = Intent(context, AlarmReceiver::class.java).setAction(action)
        if (at != null) intent.putExtra(EXTRA_AT, at)
        return PendingIntent.getBroadcast(
            context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
