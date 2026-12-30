package io.github.rotationboard.ui

import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.rotationboard.AppViewModel
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.delay

private val TABS = listOf("🔁" to "순환 보드", "⏱" to "작업 시간", "👥" to "작업자 · 로그")

@Composable
fun AppRoot(model: AppViewModel) {
    val context = LocalContext.current
    val data by model.data.collectAsStateWithLifecycle()
    val importText by model.importText.collectAsStateWithLifecycle()
    val busy by model.busy.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val saved = rememberSaveableStateHolder()
    // 분이 바뀔 때만 다시 계산된다.
    val now by produceState(currentMinute()) {
        while (true) {
            value = currentMinute()
            delay(1_000)
        }
    }

    LaunchedEffect(model) {
        model.messages.collect { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
    }

    Scaffold(
        bottomBar = {
            NavigationBar(containerColor = Palette.surface) {
                TABS.forEachIndexed { i, (icon, title) ->
                    NavigationBarItem(
                        selected = tab == i,
                        onClick = { tab = i },
                        icon = { Text(icon) },
                        label = { Text(title) },
                    )
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()) {
            val current = data
            if (current == null) {
                CircularProgressIndicator(Modifier.align(Alignment.Center))
            } else {
                saved.SaveableStateProvider(tab) {
                    Column(Modifier.fillMaxSize()) {
                        if (tab == 0) Banner(model, current, now)
                        Column(
                            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            when (tab) {
                                0 -> BoardTab(model, current, now)
                                1 -> ScheduleTab(model, current, now)
                                else -> WorkersTab(model, current, now)
                            }
                        }
                    }
                }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().align(Alignment.TopCenter))
        }
    }

    val text = importText
    if (text != null && data != null) ImportSheet(model, data!!, text)
}

private fun currentMinute() = LocalDateTime.now().truncatedTo(ChronoUnit.MINUTES)
