package io.github.rotationboard.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.rotationboard.appStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** 홈 화면 순환 보드 위젯 */
class RotationBoardWidgetProvider : AppWidgetProvider() {
    override fun onReceive(context: Context, intent: Intent) {
        if (isWidgetRefresh(intent)) refreshWidgets(context) else super.onReceive(context, intent)
    }

    override fun onDisabled(context: Context) = WidgetUpdater.cancelIfUnused(context)

    companion object {
        const val ACTION_REFRESH = "io.github.rotationboard.WIDGET_REFRESH"
        const val ACTION_TICK = "io.github.rotationboard.WIDGET_TICK"
    }
}

internal fun isWidgetRefresh(intent: Intent) = intent.action in setOf(
    AppWidgetManager.ACTION_APPWIDGET_UPDATE,
    AppWidgetManager.ACTION_APPWIDGET_OPTIONS_CHANGED,
    RotationBoardWidgetProvider.ACTION_REFRESH,
    RotationBoardWidgetProvider.ACTION_TICK,
)

/** 저장된 데이터를 읽어 두 위젯을 함께 갱신한다. */
internal fun BroadcastReceiver.refreshWidgets(context: Context) {
    val result = goAsync()
    val app = context.applicationContext
    CoroutineScope(Dispatchers.IO).launch {
        try {
            WidgetUpdater.update(app, app.appStore.data.first())
        } finally {
            result.finish()
        }
    }
}
