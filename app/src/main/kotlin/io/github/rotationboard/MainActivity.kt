package io.github.rotationboard

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.rotationboard.ui.AppRoot
import io.github.rotationboard.ui.ThemedScreen
import io.github.rotationboard.ui.cacheTheme
import io.github.rotationboard.ui.cachedTheme

class MainActivity : ComponentActivity() {
    private val model: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 화면 회전 등으로 다시 만들어질 때는 공유 내용을 또 처리하지 않는다.
        val fromHistory = intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        if (savedInstanceState == null && !fromHistory) model.handleShare(intent)
        val startTheme = cachedTheme(this)
        setContent {
            val data by model.data.collectAsStateWithLifecycle()
            val theme = data?.theme ?: startTheme
            LaunchedEffect(theme) { cacheTheme(this@MainActivity, theme) }
            ThemedScreen(this, theme) { AppRoot(model) }
        }
    }

    override fun onResume() {
        super.onResume()
        model.rescheduleAlarm()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        model.handleShare(intent)
    }
}
