package io.github.rotationboard.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import io.github.rotationboard.MainActivity
import io.github.rotationboard.R
import io.github.rotationboard.alarm.AlarmScheduler
import io.github.rotationboard.core.AppData
import io.github.rotationboard.core.AppTheme
import io.github.rotationboard.core.RotationEngine
import io.github.rotationboard.core.WidgetBoard
import io.github.rotationboard.core.WidgetCell
import io.github.rotationboard.core.WidgetMini
import io.github.rotationboard.core.WidgetModel
import io.github.rotationboard.core.WidgetZone
import io.github.rotationboard.ui.DarkColors
import io.github.rotationboard.ui.LightColors
import io.github.rotationboard.ui.ThemeColors
import java.time.LocalDateTime
import java.time.ZoneId

/** 홈 화면 위젯을 그리고, 내용이 바뀌는 다음 시각에 갱신을 예약한다. 전체 기능이 꺼지면 안내만 보인다. */
object WidgetUpdater {
    /** 칸이 적어도 한 칸이 너무 커지지 않게 채우는 최소 행 수 */
    private const val MIN_ROWS = 6

    private fun ids(context: Context, provider: Class<*>): IntArray =
        AppWidgetManager.getInstance(context).getAppWidgetIds(ComponentName(context, provider))

    fun update(context: Context, data: AppData) {
        val manager = AppWidgetManager.getInstance(context)
        val boards = ids(context, RotationBoardWidgetProvider::class.java)
        val minis = ids(context, RotationBoardMiniWidgetProvider::class.java)
        if (boards.isEmpty() && minis.isEmpty()) {
            cancel(context)
            return
        }
        val now = LocalDateTime.now()
        val scale = data.widgetTextScale.coerceIn(80, 140) / 100f
        if (data.master.off) {
            if (boards.isNotEmpty()) manager.updateAppWidget(boards, blindViews(context, data.theme, scale))
            if (minis.isNotEmpty()) manager.updateAppWidget(minis, miniOffViews(context, data.theme, scale))
            cancel(context)
            return
        }
        if (boards.isNotEmpty()) {
            val board = WidgetModel.build(data, now)
            boards.forEach { id ->
                val height = manager.getAppWidgetOptions(id).getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0)
                manager.updateAppWidget(id, views(context, data.theme, board, height, scale))
            }
        }
        if (minis.isNotEmpty()) {
            manager.updateAppWidget(minis, miniViews(context, data.theme, WidgetModel.mini(data, now), scale))
        }
        schedule(context, RotationEngine.nextBoundary(data.rows, now))
    }

    /** 위젯이 하나도 남지 않았을 때만 갱신 예약을 지운다. */
    fun cancelIfUnused(context: Context) {
        if (ids(context, RotationBoardWidgetProvider::class.java).isEmpty() &&
            ids(context, RotationBoardMiniWidgetProvider::class.java).isEmpty()
        ) {
            cancel(context)
        }
    }

    private fun miniViews(context: Context, theme: AppTheme, mini: WidgetMini, scale: Float): RemoteViews {
        val paint = Painter(context, theme)
        val views = RemoteViews(context.packageName, R.layout.widget_rotation_mini)
        val nameColor: (ThemeColors) -> Color = { c -> mini.bundle?.let { c.bundles[it % c.bundles.size] } ?: c.ink }
        // 앱의 내 자리 칸과 같은 강조 카드
        // 모서리가 일그러지지 않도록 이미지를 늘리지 않고 <shape> 를 배경으로 쓴다.
        views.setInt(R.id.mini_root, "setBackgroundResource", miniBackground(context, theme))

        // 자리가 없으면 번호 대신 이유를 회색 배지로 보여 준다.
        val label = if (mini.number > 0) mini.number.toString() else mini.status
        views.setViewVisibility(R.id.mini_badge_box, if (label.isEmpty()) View.GONE else View.VISIBLE)
        views.setTextViewText(R.id.mini_number, label)
        paint.fill(views, R.id.mini_badge) {
            when {
                mini.number == 0 -> it.outline
                mini.isRh -> it.rh
                else -> it.lh
            }
        }
        views.setTextViewText(R.id.mini_marker, mini.marker)
        paint.text(views, R.id.mini_marker) { it.star }
        views.setTextViewText(R.id.mini_name, mini.name)
        paint.text(views, R.id.mini_name, nameColor)
        views.setTextViewText(R.id.mini_time, mini.time)
        paint.text(views, R.id.mini_time) { it.muted }
        views.setViewVisibility(R.id.mini_badge_text, if (mini.badge.isEmpty()) View.GONE else View.VISIBLE)
        views.setTextViewText(R.id.mini_badge_text, mini.badge)
        paint.text(views, R.id.mini_badge_text) { c -> mini.bundle?.let { c.bundles[it % c.bundles.size] } ?: c.muted }
        paint.text(views, R.id.mini_refresh) { it.ink }
        // 기준 크기는 widget_rotation_mini.xml 의 값
        views.textSize(R.id.mini_number, 11f, scale)
        views.textSize(R.id.mini_marker, 15f, scale)
        views.textSize(R.id.mini_name, 14f, scale)
        views.textSize(R.id.mini_time, 12f, scale)
        views.textSize(R.id.mini_badge_text, 11f, scale)
        views.textSize(R.id.mini_refresh, 17f, scale)
        views.setOnClickPendingIntent(R.id.mini_root, openApp(context))
        views.setOnClickPendingIntent(
            R.id.mini_refresh,
            broadcast(context, 11, RotationBoardWidgetProvider.ACTION_REFRESH),
        )
        return views
    }

    private fun miniOffViews(context: Context, theme: AppTheme, scale: Float): RemoteViews {
        val paint = Painter(context, theme)
        val views = RemoteViews(context.packageName, R.layout.widget_rotation_mini_off)
        views.setInt(R.id.mini_root, "setBackgroundResource", miniBackground(context, theme))
        paint.text(views, R.id.mini_marker) { it.muted }
        paint.text(views, R.id.mini_name) { it.muted }
        views.textSize(R.id.mini_marker, 15f, scale)
        views.textSize(R.id.mini_name, 14f, scale)
        views.setOnClickPendingIntent(R.id.mini_root, openApp(context))
        return views
    }

    /** 전체 보드 위젯의 블라인드 상태: 보드를 숨기고 안내만 보인다. */
    private fun blindViews(context: Context, theme: AppTheme, scale: Float): RemoteViews {
        val paint = Painter(context, theme)
        val views = RemoteViews(context.packageName, R.layout.widget_board)
        paint.fill(views, R.id.widget_bg) { it.bg }
        showBoard(views, false)
        // 가려진 보드에 이름이 남지 않게 비운다.
        views.removeAllViews(R.id.widget_rh)
        views.removeAllViews(R.id.widget_lh)
        listOf(R.id.widget_name, R.id.widget_summary, R.id.widget_rh_title, R.id.widget_lh_title).forEach {
            views.setTextViewText(it, "")
        }
        paint.text(views, R.id.widget_blind_title) { it.ink }
        paint.text(views, R.id.widget_blind_text) { it.muted }
        views.textSize(R.id.widget_blind_title, 15f, scale)
        views.textSize(R.id.widget_blind_text, 11f, scale)
        views.setOnClickPendingIntent(R.id.widget_root, openApp(context))
        return views
    }

    /** 위젯은 이전 상태 위에 다시 그려지므로 보이기·숨기기를 항상 함께 지정한다. */
    private fun showBoard(views: RemoteViews, show: Boolean) {
        val board = if (show) View.VISIBLE else View.GONE
        listOf(R.id.widget_header, R.id.widget_titles, R.id.widget_columns).forEach {
            views.setViewVisibility(it, board)
        }
        views.setViewVisibility(R.id.widget_blind, if (show) View.GONE else View.VISIBLE)
    }

    private fun miniBackground(context: Context, theme: AppTheme): Int = when {
        theme == AppTheme.DARK -> R.drawable.widget_mini_bg_dark
        theme == AppTheme.LIGHT -> R.drawable.widget_mini_bg_light
        Build.VERSION.SDK_INT >= 31 -> R.drawable.widget_mini_bg_system
        // Android 11 이하는 글자색을 갱신할 때 정하므로 배경도 같은 시점의 테마로 맞춘다.
        isNight(context) -> R.drawable.widget_mini_bg_dark
        else -> R.drawable.widget_mini_bg_light
    }

    private fun isNight(context: Context) =
        context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

    private fun openApp(context: Context) = PendingIntent.getActivity(
        context,
        10,
        Intent(context, MainActivity::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    /** '시스템 설정' 은 Android 12 이상에서 시스템 테마를 바로 따라간다. */
    private class Painter(private val context: Context, private val theme: AppTheme) {
        fun paint(views: RemoteViews, id: Int, method: String, pick: (ThemeColors) -> Color) {
            if (theme == AppTheme.SYSTEM && Build.VERSION.SDK_INT >= 31) {
                views.setColorInt(id, method, pick(LightColors).toArgb(), pick(DarkColors).toArgb())
                return
            }
            val dark = theme == AppTheme.DARK || (theme == AppTheme.SYSTEM && isNight(context))
            views.setInt(id, method, pick(if (dark) DarkColors else LightColors).toArgb())
        }

        fun text(views: RemoteViews, id: Int, pick: (ThemeColors) -> Color) = paint(views, id, "setTextColor", pick)

        fun fill(views: RemoteViews, id: Int, pick: (ThemeColors) -> Color) = paint(views, id, "setColorFilter", pick)
    }

    private fun views(context: Context, theme: AppTheme, board: WidgetBoard, height: Int, scale: Float): RemoteViews {
        val paint = Painter(context, theme)
        val views = RemoteViews(context.packageName, R.layout.widget_board)
        paint.fill(views, R.id.widget_bg) { it.bg }
        showBoard(views, true)
        views.setTextViewText(R.id.widget_marker, board.marker)
        paint.text(views, R.id.widget_marker) { it.star }
        views.setTextViewText(R.id.widget_name, board.name)
        paint.text(views, R.id.widget_name) { it.ink }
        views.setTextViewText(R.id.widget_summary, board.summary)
        paint.text(views, R.id.widget_summary) { it.muted }
        paint.text(views, R.id.widget_refresh) { it.ink }
        // 기준 크기는 widget_board.xml 의 값
        views.textSize(R.id.widget_marker, 15f, scale)
        views.textSize(R.id.widget_name, 14f, scale)
        views.textSize(R.id.widget_summary, 11f, scale)
        views.textSize(R.id.widget_refresh, 17f, scale)
        views.textSize(R.id.widget_rh_title, 11f, scale)
        views.textSize(R.id.widget_lh_title, 11f, scale)

        val rows = maxOf(MIN_ROWS, board.zones.maxOfOrNull { it.cells.size + if (it.hidden > 0) 1 else 0 } ?: 0)
        // 헤더를 뺀 높이를 행 수로 나눠 글자 크기를 정한다.
        val rowHeight = if (height > 0) (height - 62) / rows else 24
        val textSize = when {
            rowHeight < 17 -> 9f
            rowHeight < 21 -> 11f
            else -> 13f
        }
        listOf(
            Triple(R.id.widget_rh_title, R.id.widget_rh, 0),
            Triple(R.id.widget_lh_title, R.id.widget_lh, 1),
        ).forEach { (titleId, columnId, index) ->
            val zone: WidgetZone? = board.zones.getOrNull(index)
            val zoneColor: (ThemeColors) -> Color = { if (index == 0) it.rh else it.lh }
            views.setViewVisibility(titleId, if (zone == null) View.INVISIBLE else View.VISIBLE)
            // 다시 그릴 때 이전 행이 남지 않게 비운다.
            views.removeAllViews(columnId)
            if (zone == null) return@forEach
            views.setTextViewText(titleId, "${zone.title} · ${zone.count}명")
            paint.text(views, titleId, zoneColor)
            zone.cells.forEach { views.addView(columnId, cell(context, paint, it, zoneColor, textSize, scale)) }
            var used = zone.cells.size
            if (zone.hidden > 0) {
                val more = WidgetCell(0, "외 ${zone.hidden}칸", "", "", null, true)
                views.addView(columnId, cell(context, paint, more, zoneColor, textSize, scale))
                used++
            }
            repeat(rows - used) { views.addView(columnId, RemoteViews(context.packageName, R.layout.widget_spacer)) }
        }

        views.setOnClickPendingIntent(R.id.widget_root, openApp(context))
        views.setOnClickPendingIntent(
            R.id.widget_refresh,
            broadcast(context, 11, RotationBoardWidgetProvider.ACTION_REFRESH),
        )
        return views
    }

    private fun cell(
        context: Context,
        paint: Painter,
        cell: WidgetCell,
        zoneColor: (ThemeColors) -> Color,
        textSize: Float,
        scale: Float,
    ): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_cell)
        val mine = cell.marker.isNotEmpty()
        val color: (ThemeColors) -> Color = { c ->
            when {
                cell.bundle != null -> c.bundles[cell.bundle!! % c.bundles.size]
                cell.dim -> c.muted
                else -> c.ink
            }
        }
        paint.fill(views, R.id.cell_border) { if (mine) it.star else it.line }
        paint.fill(views, R.id.cell_bg) { if (mine) it.surface2 else it.surface }
        paint.fill(views, R.id.cell_badge, zoneColor)
        views.setTextViewText(R.id.cell_number, if (cell.number > 0) cell.number.toString() else "…")
        views.setViewVisibility(R.id.cell_marker, if (mine) View.VISIBLE else View.GONE)
        views.setTextViewText(R.id.cell_marker, cell.marker)
        paint.text(views, R.id.cell_marker) { it.star }
        views.setTextViewText(R.id.cell_name, cell.name)
        paint.text(views, R.id.cell_name, color)
        views.setViewVisibility(R.id.cell_tag, if (cell.tag.isEmpty()) View.GONE else View.VISIBLE)
        views.setTextViewText(R.id.cell_tag, cell.tag)
        paint.text(views, R.id.cell_tag, color)
        views.textSize(R.id.cell_marker, textSize, scale)
        views.textSize(R.id.cell_name, textSize, scale)
        views.textSize(R.id.cell_number, 9f, scale)
        views.textSize(R.id.cell_tag, 9f, scale)
        return views
    }

    private fun RemoteViews.textSize(id: Int, baseSp: Float, scale: Float) =
        setTextViewTextSize(id, TypedValue.COMPLEX_UNIT_SP, baseSp * scale)

    private fun broadcast(context: Context, code: Int, action: String) = PendingIntent.getBroadcast(
        context,
        code,
        Intent(context, RotationBoardWidgetProvider::class.java).setAction(action),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    /**
     * 화면을 깨우지 않는 알람(RTC)을 쓴다. 'WhileIdle' 알람은 앱마다 횟수 제한이 있어
     * 위젯이 쓰면 교대 알람이 밀릴 수 있다.
     */
    private fun schedule(context: Context, at: LocalDateTime) {
        val manager = context.getSystemService(AlarmManager::class.java)
        val millis = at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val intent = broadcast(context, 12, RotationBoardWidgetProvider.ACTION_TICK)
        val exact = AlarmScheduler.canExact(context) &&
            runCatching { manager.setExact(AlarmManager.RTC, millis, intent) }.isSuccess
        if (!exact) manager.set(AlarmManager.RTC, millis, intent)
    }

    private fun cancel(context: Context) = context.getSystemService(AlarmManager::class.java)
        .cancel(broadcast(context, 12, RotationBoardWidgetProvider.ACTION_TICK))
}
