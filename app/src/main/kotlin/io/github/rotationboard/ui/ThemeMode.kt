package io.github.rotationboard.ui

import android.content.Context
import android.graphics.drawable.ColorDrawable
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.graphics.toArgb
import io.github.rotationboard.core.AppTheme

private const val PREFS = "ui"
private const val KEY = "theme"

/** 데이터를 읽기 전과 전체화면 알람에서 쓰려고 마지막 테마를 따로 적어 둔다. */
fun cachedTheme(context: Context): AppTheme {
    val name = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
    return AppTheme.entries.firstOrNull { it.name == name } ?: AppTheme.DARK
}

fun cacheTheme(context: Context, theme: AppTheme) =
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, theme.name).apply()

/** 테마를 적용하고 상태바·내비게이션바 아이콘 명암을 맞춘다. */
@Composable
fun ThemedScreen(activity: ComponentActivity, theme: AppTheme, content: @Composable () -> Unit) {
    val dark = when (theme) {
        AppTheme.SYSTEM -> isSystemInDarkTheme()
        AppTheme.DARK -> true
        AppTheme.LIGHT -> false
    }
    DisposableEffect(dark) {
        val clear = android.graphics.Color.TRANSPARENT
        val bar = if (dark) SystemBarStyle.dark(clear) else SystemBarStyle.light(clear, clear)
        activity.enableEdgeToEdge(statusBarStyle = bar, navigationBarStyle = bar)
        activity.window.setBackgroundDrawable(ColorDrawable((if (dark) DarkColors else LightColors).bg.toArgb()))
        onDispose { }
    }
    RotationTheme(dark, content)
}
