package io.github.rotationboard.alarm

import android.app.KeyguardManager
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import io.github.rotationboard.core.AlarmSettings
import io.github.rotationboard.core.PillColor

val PillColor.argb: Long
    get() = when (this) {
        PillColor.SLATE -> 0xFF334155
        PillColor.BLUE -> 0xFF1D4ED8
        PillColor.GREEN -> 0xFF15803D
        PillColor.PURPLE -> 0xFF6D28D9
        PillColor.AMBER -> 0xFFB45309
    }

/** 화면 상단 중앙에 띄우는 1줄 알약 바. 메인 스레드에서만 부른다. */
object AlarmPillOverlay {
    private val handler = Handler(Looper.getMainLooper())
    private var shown: View? = null
    private var timeout: Runnable? = null

    /** 권한이 있고, 화면이 켜져 잠금이 풀린 상태일 때만 띄울 수 있다. */
    fun canShow(context: Context): Boolean =
        Settings.canDrawOverlays(context) &&
            context.getSystemService(PowerManager::class.java).isInteractive &&
            !context.getSystemService(KeyguardManager::class.java).isKeyguardLocked

    /** 띄우지 못하면 false */
    fun show(context: Context, text: String, settings: AlarmSettings): Boolean {
        hide()
        val snooze = settings.snoozeMinutes
        val durationSec = settings.durationSec
        val app = context.applicationContext
        val metrics = app.resources.displayMetrics
        fun dp(value: Int) = (value * metrics.density).toInt()
        fun label(value: String, size: Float) = TextView(app).apply {
            this.text = value
            textSize = size
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
        }

        val pill = LinearLayout(app).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(44)
            setPadding(dp(18), dp(6), dp(12), dp(6))
            background = GradientDrawable().apply {
                cornerRadius = dp(100).toFloat()
                setColor(settings.pillColor.argb.toInt())
            }
            elevation = dp(6).toFloat()
            contentDescription = "$text, 눌러서 알람 끄기"
            addView(label(text, 15f).apply {
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                maxWidth = metrics.widthPixels - dp(if (snooze > 0) 180 else 110)
            })
            if (snooze > 0) {
                addView(label("${snooze}분 후", 13f).apply {
                    setPadding(dp(10), dp(4), dp(10), dp(4))
                    background = GradientDrawable().apply {
                        cornerRadius = dp(100).toFloat()
                        setColor(0x33FFFFFF)
                    }
                    setOnClickListener { AlarmNotifier.snooze(app, text, snooze) }
                }, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(10) })
            }
            addView(label("×", 20f).apply { setPadding(dp(14), 0, dp(4), 0) })
            setOnClickListener { AlarmNotifier.cancel(app) }
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            // 알약 바깥의 터치와 키 입력은 아래 앱으로 넘긴다.
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = dp(8)
        }
        val added = runCatching { app.getSystemService(WindowManager::class.java).addView(pill, params) }
        if (added.isFailure) return false
        shown = pill
        if (durationSec > 0) {
            val close = Runnable { AlarmNotifier.cancel(app) }
            timeout = close
            handler.postDelayed(close, durationSec * 1000L)
        }
        return true
    }

    fun hide() {
        timeout?.let(handler::removeCallbacks)
        timeout = null
        shown?.let { view ->
            runCatching { view.context.getSystemService(WindowManager::class.java).removeView(view) }
        }
        shown = null
    }
}
