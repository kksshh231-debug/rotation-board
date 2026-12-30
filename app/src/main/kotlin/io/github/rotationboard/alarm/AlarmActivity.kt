package io.github.rotationboard.alarm

import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.rotationboard.ui.ThemedScreen
import io.github.rotationboard.ui.cachedTheme
import kotlinx.coroutines.delay

/** 전체화면 알람 (상단 간편 알림을 끈 경우) */
class AlarmActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON,
            )
        }
        val text = intent.getStringExtra(EXTRA_TEXT) ?: "교대 알람"
        val duration = intent.getIntExtra(EXTRA_DURATION, 0)
        val snooze = intent.getIntExtra(EXTRA_SNOOZE, 0)
        AlarmNotifier.closeScreen = ::finish
        setContent {
            ThemedScreen(this, cachedTheme(this)) {
                BackHandler { dismiss() }
                if (duration > 0) {
                    LaunchedEffect(Unit) {
                        delay(duration * 1000L)
                        dismiss()
                    }
                }
                Surface(Modifier.fillMaxSize()) {
                    Column(
                        Modifier.fillMaxSize().padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(text, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(40.dp))
                        Button(onClick = ::dismiss, modifier = Modifier.fillMaxWidth().height(64.dp)) {
                            Text("끄기", fontSize = 20.sp)
                        }
                        if (snooze > 0) {
                            Spacer(Modifier.height(16.dp))
                            OutlinedButton(
                                onClick = { AlarmNotifier.snooze(this@AlarmActivity, text, snooze) },
                                modifier = Modifier.fillMaxWidth().height(56.dp),
                            ) { Text("${snooze}분 후 다시 알림", fontSize = 18.sp) }
                        }
                    }
                }
            }
        }
    }

    /** 유선 이어폰 버튼은 앞에 있는 화면으로 먼저 온다. */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean =
        HeadsetButtons.onKey(applicationContext, event) || super.dispatchKeyEvent(event)

    override fun onDestroy() {
        AlarmNotifier.closeScreen = null
        super.onDestroy()
    }

    private fun dismiss() {
        AlarmNotifier.cancel(this)
        finish()
    }

    companion object {
        const val EXTRA_TEXT = "text"
        const val EXTRA_DURATION = "duration"
        const val EXTRA_SNOOZE = "snooze"
    }
}
