package io.github.rotationboard.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.rotationboard.AppViewModel
import io.github.rotationboard.alarm.AlarmNotifier
import io.github.rotationboard.alarm.AlarmScheduler
import io.github.rotationboard.core.AlarmMode
import io.github.rotationboard.core.AlarmPlanner
import io.github.rotationboard.core.AlarmSettings
import io.github.rotationboard.core.AppData
import io.github.rotationboard.core.formatTime
import java.time.LocalDateTime

private val LEADS = listOf(0, 5, 10, 15)
private val DURATIONS = listOf(0, 10, 30, 60)

private fun leadTitle(min: Int) = if (min == 0) "정시" else "${min}분 전"
private fun durationTitle(sec: Int) = when {
    sec == 0 -> "누를 때까지"
    sec % 60 == 0 -> "${sec / 60}분"
    else -> "${sec}초"
}

private fun modeTitle(mode: AlarmMode) = when (mode) {
    AlarmMode.SOUND_VIBRATE -> "소리+진동"
    AlarmMode.VIBRATE -> "진동만"
    AlarmMode.SILENT -> "무음 알림"
}

private data class Permissions(val notify: Boolean, val exact: Boolean, val fullScreen: Boolean)

private fun permissions(context: Context) = Permissions(
    AlarmNotifier.hasPermission(context),
    AlarmScheduler.canExact(context),
    AlarmNotifier.canFullScreen(context),
)

@Composable
fun SettingsTab(model: AppViewModel, data: AppData, now: LocalDateTime) {
    AlarmSection(model, data, now)
    BackupSection(model)
}

@Composable
private fun AlarmSection(model: AppViewModel, data: AppData, now: LocalDateTime) {
    val context = LocalContext.current
    val settings = data.alarmSettings
    var granted by remember { mutableStateOf(permissions(context)) }
    // 시스템 설정에서 돌아오면 다시 확인한다.
    LifecycleResumeEffect(Unit) {
        granted = permissions(context)
        onPauseOrDispose { }
    }

    fun edit(change: (AlarmSettings) -> AlarmSettings) =
        model.update { it.copy(alarmSettings = change(it.alarmSettings)) }

    fun open(action: String, withPackage: Boolean = true) {
        val intent = Intent(action)
        if (withPackage) intent.data = Uri.parse("package:${context.packageName}")
        intent.putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        runCatching { context.startActivity(intent) }.onFailure { model.toast("설정 화면을 열 수 없어요") }
    }

    fun openNotificationSettings() = open(Settings.ACTION_APP_NOTIFICATION_SETTINGS, withPackage = false)

    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        granted = permissions(context)
        if (!ok) model.toast("알림이 꺼져 있어요. ‘알림 권한’에서 허용해 주세요")
    }

    fun requestNotifications() {
        if (Build.VERSION.SDK_INT >= 33 && !granted.notify) request.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    Section {
        SectionTitle("교대 알람")
        SwitchRow("알람 사용", null, settings.enabled) { on ->
            edit { it.copy(enabled = on) }
            if (on) requestNotifications()
        }
        LabeledDropdown("미리알림", leadTitle(settings.leadMinutes), LEADS, ::leadTitle) { v ->
            edit { it.copy(leadMinutes = v) }
        }
        LabeledDropdown("알림 방식", modeTitle(settings.mode), AlarmMode.entries, ::modeTitle) { v ->
            edit { it.copy(mode = v) }
        }
        LabeledDropdown("울림 시간", durationTitle(settings.durationSec), DURATIONS, ::durationTitle) { v ->
            edit { it.copy(durationSec = v) }
        }
        SwitchRow(
            "상단 간편 알림", "전체화면 없이 위쪽 알림만 띄우고, 누르면 바로 닫힙니다.", settings.headsUpOnly,
        ) { v -> edit { it.copy(headsUpOnly = v) } }
        SwitchRow(
            "휴대폰 사용 중 알림", "끄면 화면이 켜져 잠금해제된 동안에는 울리지 않습니다.", settings.ringWhileInUse,
        ) { v -> edit { it.copy(ringWhileInUse = v) } }

        HorizontalDivider(color = Palette.line)
        val status = buildList {
            add("알림 " + if (granted.notify) "허용" else "차단")
            add("정확한 알람 " + if (granted.exact) "허용" else "미허용(몇 분 늦을 수 있음)")
            if (!settings.headsUpOnly) add("전체화면 " + if (granted.fullScreen) "허용" else "차단")
        }
        Hint(status.joinToString(" · "))
        if (settings.enabled) {
            val next = remember(data, now) { AlarmPlanner.next(data, LocalDateTime.now()) }
            Hint(
                next?.let { "다음 알람: ${it.triggerAt.toLocalDate()} ${formatTime(it.triggerAt.hour, it.triggerAt.minute)}" }
                    ?: "예약할 구간이 없어요.",
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SmallButton("알림 권한", Modifier.weight(1f)) {
                if (Build.VERSION.SDK_INT >= 33 && !granted.notify) requestNotifications()
                else openNotificationSettings()
            }
            SmallButton("정확한 알람", Modifier.weight(1f)) {
                if (Build.VERSION.SDK_INT >= 31) open(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
                else model.toast("이 기기는 따로 허용할 필요가 없어요")
            }
        }
        // 권한 요청이 거절된 뒤에도 설정 화면으로 갈 수 있게 한다.
        if (!granted.notify) SmallButton("앱 알림 설정 열기", Modifier.fillMaxWidth()) { openNotificationSettings() }
        if (!settings.headsUpOnly && !granted.fullScreen && Build.VERSION.SDK_INT >= 34) {
            SmallButton("전체화면 알림 허용", Modifier.fillMaxWidth()) {
                open(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT)
            }
        }
        CompactButton("5초 뒤 테스트 알람", Modifier.fillMaxWidth()) {
            if (!granted.notify) {
                model.toast("먼저 알림 권한을 허용해 주세요")
            } else {
                AlarmScheduler.scheduleTest(context)
                model.toast(if (granted.exact) "5초 뒤에 울려요" else "정확한 알람이 꺼져 있어 늦을 수 있어요")
            }
        }
    }
}

@Composable
private fun SwitchRow(title: String, description: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 36.dp)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, fontSize = 13.sp)
            if (description != null) Hint(description)
        }
        Switch(checked, null)
    }
}

@Composable
private fun <T> LabeledDropdown(
    title: String,
    selected: String,
    options: List<T>,
    label: (T) -> String,
    onSelect: (T) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), fontSize = 13.sp)
        Dropdown(selected, options, label, Modifier.width(150.dp), onSelect)
    }
}

@Composable
private fun BackupSection(model: AppViewModel) {
    var confirmImport by remember { mutableStateOf(false) }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri?.let(model::exportTo)
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(model::importFrom)
    }
    Section {
        SectionTitle("백업 / 복원 (JSON)")
        Hint("작업자 · 묶음 · 지정순서 · 시간표 · 일자 이동 · 로그 · 설정 상태를 함께 저장·복원합니다.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SmallButton("가져오기", Modifier.weight(1f)) { confirmImport = true }
            SmallButton("내보내기", Modifier.weight(1f)) { export.launch("rotation-backup.json") }
        }
    }
    if (confirmImport) {
        ConfirmDialog(
            "백업 파일에 들어 있는 항목이 현재 데이터를 덮어씁니다. 필요하면 먼저 내보내기를 해 주세요.",
            "파일 선택", { confirmImport = false },
        ) { importer.launch(arrayOf("application/json", "text/*", "application/octet-stream")) }
    }
}
