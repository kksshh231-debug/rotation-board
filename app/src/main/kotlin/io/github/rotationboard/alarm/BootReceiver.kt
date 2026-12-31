package io.github.rotationboard.alarm

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.rotationboard.widget.WidgetUpdater

/** 재부팅·앱 업데이트·시각 변경·정확한 알람 허용 뒤에 다시 예약한다. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val handled = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED,
        )
        if (intent.action in handled) {
            withData(context) { app, data ->
                AlarmScheduler.reschedule(app, data)
                WidgetUpdater.update(app, data)
            }
        }
    }
}
