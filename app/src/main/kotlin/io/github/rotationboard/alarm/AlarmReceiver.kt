package io.github.rotationboard.alarm

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import io.github.rotationboard.appStore
import io.github.rotationboard.core.AlarmPlanner
import io.github.rotationboard.core.AppData
import java.time.LocalDateTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** 저장된 데이터를 읽어 리시버 작업을 마친다. */
internal fun BroadcastReceiver.withData(context: Context, block: (Context, AppData) -> Unit) {
    val result = goAsync()
    val app = context.applicationContext
    CoroutineScope(Dispatchers.Main).launch {
        try {
            block(app, app.appStore.data.first())
        } finally {
            result.finish()
        }
    }
}

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_DISMISS -> AlarmNotifier.cancel(context)
            // 테스트는 화면을 보고 누르므로 '사용 중 알림' 설정과 무관하게 울린다.
            AlarmScheduler.ACTION_TEST -> withData(context) { app, data ->
                AlarmNotifier.show(app, data.alarmSettings, "테스트 알람")
            }
            AlarmScheduler.ACTION_FIRE -> {
                val at = intent.getStringExtra(AlarmScheduler.EXTRA_AT)
                    ?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() } ?: return
                withData(context) { app, data -> fire(app, data, at) }
            }
        }
    }

    private fun fire(context: Context, data: AppData, at: LocalDateTime) {
        // 예약한 뒤 설정이 바뀌었으면 울리지 않는다.
        val planned = AlarmPlanner.next(data, at.minusSeconds(1))
        val muted = !data.alarmSettings.ringWhileInUse && isInUse(context)
        if (planned != null && planned.triggerAt == at && !muted) {
            AlarmNotifier.show(context, data.alarmSettings, AlarmPlanner.message(data, planned))
        }
        AlarmScheduler.reschedule(context, data, maxOf(LocalDateTime.now(), at))
    }

    private fun isInUse(context: Context) =
        context.getSystemService(PowerManager::class.java).isInteractive &&
            !context.getSystemService(KeyguardManager::class.java).isKeyguardLocked

    companion object {
        const val ACTION_DISMISS = "io.github.rotationboard.ALARM_DISMISS"
    }
}
