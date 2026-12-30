package io.github.rotationboard.ui

import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.rotationboard.AppViewModel
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.delay

private val TABS = listOf("🔁" to "순환 보드", "⏱" to "작업 시간", "👥" to "작업자 · 로그", "⚙" to "설정")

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
        bottomBar = { BottomTabs(tab) { tab = it } },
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
                            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            when (tab) {
                                0 -> BoardTab(model, current, now)
                                1 -> ScheduleTab(model, current, now)
                                2 -> WorkersTab(model, current, now)
                                else -> SettingsTab(model, current, now)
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

/** Material 기본(80dp)보다 얇은 하단 탭 */
@Composable
private fun BottomTabs(selected: Int, onSelect: (Int) -> Unit) {
    Surface(color = Palette.surface) {
        Row(Modifier.fillMaxWidth().windowInsetsPadding(NavigationBarDefaults.windowInsets)) {
            TABS.forEachIndexed { i, (icon, title) ->
                val on = selected == i
                Column(
                    Modifier.weight(1f)
                        .selectable(selected = on, role = Role.Tab) { onSelect(i) }
                        .heightIn(min = 50.dp)
                        .padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Surface(
                        color = if (on) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                        shape = RoundedCornerShape(50),
                    ) { Text(icon, Modifier.padding(horizontal = 14.dp, vertical = 1.dp), fontSize = 14.sp) }
                    Text(title, color = if (on) Palette.ink else Palette.muted, fontSize = 11.sp, maxLines = 1)
                }
            }
        }
    }
}

private fun currentMinute() = LocalDateTime.now().truncatedTo(ChronoUnit.MINUTES)
