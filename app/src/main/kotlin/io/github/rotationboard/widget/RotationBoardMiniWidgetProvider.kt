package io.github.rotationboard.widget

import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent

/** 강조 작업자의 상태만 1줄로 보여 주는 위젯 */
class RotationBoardMiniWidgetProvider : AppWidgetProvider() {
    override fun onReceive(context: Context, intent: Intent) {
        if (isWidgetRefresh(intent)) refreshWidgets(context) else super.onReceive(context, intent)
    }

    override fun onDisabled(context: Context) = WidgetUpdater.cancelIfUnused(context)
}
