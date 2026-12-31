package io.github.rotationboard.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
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
        when (intent.action) {
            AppWidgetManager.ACTION_APPWIDGET_UPDATE,
            AppWidgetManager.ACTION_APPWIDGET_OPTIONS_CHANGED,
            ACTION_REFRESH,
            ACTION_TICK,
            -> refresh(context)
            else -> super.onReceive(context, intent)
        }
    }

    override fun onDisabled(context: Context) = WidgetUpdater.cancel(context)

    private fun refresh(context: Context) {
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

    companion object {
        const val ACTION_REFRESH = "io.github.rotationboard.WIDGET_REFRESH"
        const val ACTION_TICK = "io.github.rotationboard.WIDGET_TICK"
    }
}
