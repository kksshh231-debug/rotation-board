package io.github.rotationboard.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.rotationboard.AppViewModel
import io.github.rotationboard.alarm.AlarmNotifier
import io.github.rotationboard.alarm.AlarmScheduler
import io.github.rotationboard.alarm.AudioOutputs
import io.github.rotationboard.alarm.argb
import io.github.rotationboard.core.AlarmMode
import io.github.rotationboard.core.AlarmOutput
import io.github.rotationboard.core.AlarmPlanner
import io.github.rotationboard.core.AlarmPopupStyle
import io.github.rotationboard.core.AlarmSettings
import io.github.rotationboard.core.AppData
import io.github.rotationboard.core.WIDGET_TEXT_SCALES
import io.github.rotationboard.core.AppTheme
import io.github.rotationboard.core.PillColor
import io.github.rotationboard.core.formatTime
import java.time.LocalDateTime
import kotlinx.coroutines.delay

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

private fun styleTitle(style: AlarmPopupStyle) = when (style) {
    AlarmPopupStyle.FULL_SCREEN -> "전체화면"
    AlarmPopupStyle.BANNER -> "상단 배너 (간편 알림)"
    AlarmPopupStyle.PILL -> "작은 바 (1줄 알약)"
}

private fun colorTitle(color: PillColor) = when (color) {
    PillColor.SLATE -> "슬레이트"
    PillColor.BLUE -> "블루"
    PillColor.GREEN -> "그린"
    PillColor.PURPLE -> "퍼플"
    PillColor.AMBER -> "앰버"
}

private val SNOOZES = listOf(0, 3, 5, 10)
private val FADES = listOf(0, 15, 30, 60)

private fun snoozeTitle(min: Int) = if (min == 0) "끄기" else "${min}분"
private fun fadeTitle(sec: Int) = if (sec == 0) "끄기 (처음부터 최대)" else "${sec}초"

private fun outputTitle(output: AlarmOutput) = when (output) {
    AlarmOutput.BOTH -> "휴대폰+이어폰"
    AlarmOutput.HEADSET -> "이어폰만"
    AlarmOutput.SPEAKER -> "휴대폰만"
}

private fun themeTitle(theme: AppTheme) = when (theme) {
    AppTheme.SYSTEM -> "시스템 설정"
    AppTheme.DARK -> "다크"
    AppTheme.LIGHT -> "라이트"
}

private data class Permissions(val notify: Boolean, val exact: Boolean, val fullScreen: Boolean, val overlay: Boolean)

private fun permissions(context: Context) = Permissions(
    AlarmNotifier.hasPermission(context),
    AlarmScheduler.canExact(context),
    AlarmNotifier.canFullScreen(context),
    Settings.canDrawOverlays(context),
)

@Composable
fun SettingsTab(model: AppViewModel, data: AppData, now: LocalDateTime) {
    Section {
        SectionTitle("화면 테마")
        LabeledDropdown("테마", themeTitle(data.theme), AppTheme.entries, ::themeTitle) { v ->
            model.update { it.copy(theme = v) }
        }
        LabeledDropdown("위젯 글자 크기", scaleTitle(data.widgetTextScale), WIDGET_TEXT_SCALES, ::scaleTitle) { v ->
            // 저장되면 ViewModel 이 WidgetUpdater 로 두 위젯을 다시 그린다.
            model.update { it.copy(widgetTextScale = v) }
        }
    }
    AlarmSection(model, data, now)
    BackupSection(model)
}

private fun scaleTitle(percent: Int) = if (percent == 100) "100% (기본)" else "$percent%"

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
        if (data.master.off) {
            Hint("⏸ 전체 기능 OFF 상태예요. ‘순환 보드’의 ‘⚡ 전체 ON’을 누르면 알람을 다시 켤 수 있어요.")
        }
        SwitchRow("알람 사용", null, settings.enabled) { on ->
            if (data.master.off) {
                model.toast(MASTER_OFF_HINT)
            } else {
                edit { it.copy(enabled = on) }
                if (on) requestNotifications() else AlarmScheduler.cancelSnooze(context)
            }
        }
        LabeledDropdown("미리알림", leadTitle(settings.leadMinutes), LEADS, ::leadTitle) { v ->
            edit { it.copy(leadMinutes = v) }
        }
        LabeledDropdown("알림 방식", modeTitle(settings.mode), AlarmMode.entries, ::modeTitle) { v ->
            edit { it.copy(mode = v) }
        }
        LabeledDropdown("알람 출력", outputTitle(settings.outputMode), AlarmOutput.entries, ::outputTitle) { v ->
            edit { it.copy(outputMode = v) }
        }
        Hint(
            if (settings.outputMode == AlarmOutput.HEADSET) "미디어 음량을 따르며, 이어폰이 없으면 소리 없이 알립니다."
            else "기기·OS에 따라 출력 위치가 다를 수 있습니다.",
        )
        LabeledDropdown("울림 시간", durationTitle(settings.durationSec), DURATIONS, ::durationTitle) { v ->
            edit { it.copy(durationSec = v) }
        }
        val withSound = settings.mode == AlarmMode.SOUND_VIBRATE
        SoundRow(model, settings.soundUri) { v -> edit { it.copy(soundUri = v) } }
        LabeledDropdown("다시 알림(스누즈)", snoozeTitle(settings.snoozeMinutes), SNOOZES, ::snoozeTitle) { v ->
            edit { it.copy(snoozeMinutes = v) }
            if (v == 0) AlarmScheduler.cancelSnooze(context)
        }
        LabeledDropdown(
            "점점 커지게", fadeTitle(settings.fadeInSec), FADES, ::fadeTitle,
        ) { v -> edit { it.copy(fadeInSec = v) } }
        if (!withSound) Hint("알람 출력·알람음·점점 커지게는 ‘소리+진동’에서만 적용됩니다.")
        LabeledDropdown(
            "팝업 크기", styleTitle(settings.popupStyle), AlarmPopupStyle.entries, ::styleTitle,
        ) { v -> edit { it.copy(popupStyle = v) } }
        val pill = settings.popupStyle == AlarmPopupStyle.PILL
        PillColorRow(settings.pillColor, enabled = pill) { v -> edit { it.copy(pillColor = v) } }
        if (pill) {
            Hint("잠금 화면이거나 ‘다른 앱 위에 표시’가 꺼져 있으면 상단 배너로 알립니다.")
            if (!settings.ringWhileInUse) {
                Hint("‘휴대폰 사용 중 알림’이 꺼져 있으면 실제 알람에는 작은 바가 뜨지 않습니다.")
            }
        }
        SwitchRow(
            "휴대폰 사용 중 알림", "끄면 화면이 켜져 잠금해제된 동안에는 울리지 않습니다.", settings.ringWhileInUse,
        ) { v -> edit { it.copy(ringWhileInUse = v) } }

        SwitchRow(
            "이어폰 버튼 2번으로 알람 종료",
            "‘다음 곡’ 신호는 1번에 끕니다. 기기에 따라 안 될 수 있습니다." +
                if (settings.mode == AlarmMode.SILENT) " 무음 알림에는 적용되지 않습니다." else "",
            settings.headsetDoubleTapDismiss,
        ) { v -> edit { it.copy(headsetDoubleTapDismiss = v) } }

        HorizontalDivider(color = Palette.line)
        val status = buildList {
            add("알림 " + if (granted.notify) "허용" else "차단")
            add("정확한 알람 " + if (granted.exact) "허용" else "미허용(몇 분 늦을 수 있음)")
            if (!settings.headsUpOnly) add("전체화면 " + if (granted.fullScreen) "허용" else "차단")
            add("다른 앱 위에 표시 " + if (granted.overlay) "허용" else "차단")
        }
        Hint(status.joinToString(" · "))
        if (settings.enabled) {
            val next = remember(data, now) { AlarmPlanner.next(data, LocalDateTime.now()) }
            Hint(
                next?.let { "다음 알람: ${it.triggerAt.toLocalDate()} ${formatTime(it.triggerAt.hour, it.triggerAt.minute)}" }
                    ?: "예약할 구간이 없어요.",
            )
        }
        AudioStatusLine()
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
        SmallButton("다른 앱 위에 표시 설정", Modifier.fillMaxWidth()) {
            open(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)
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
                model.toast(
                    when {
                        !granted.exact -> "정확한 알람이 꺼져 있어 늦을 수 있어요"
                        pill && granted.overlay -> "5초 뒤에 울려요. 화면을 켜 두세요"
                        else -> "5초 뒤에 울려요"
                    },
                )
            }
        }
    }
}

private data class AudioStatus(val headset: String?, val alarm: Int, val media: Int)

private fun audioStatus(context: Context) = AudioStatus(
    AudioOutputs.headset(context)?.let(AudioOutputs::headsetKind),
    AudioOutputs.volumePercent(context, AudioManager.STREAM_ALARM),
    AudioOutputs.volumePercent(context, AudioManager.STREAM_MUSIC),
)

/** 소리가 안 들릴 때 확인할 수 있게 연결과 음량을 보여 준다. */
@Composable
private fun AudioStatusLine() {
    val context = LocalContext.current
    val status by produceState(audioStatus(context)) {
        while (true) {
            delay(1_000)
            value = audioStatus(context)
        }
    }
    val warn = SpanStyle(color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
    Text(
        buildAnnotatedString {
            append(status.headset?.let { "이어폰 연결됨 ($it)" } ?: "이어폰 미연결")
            listOf("알람 볼륨" to status.alarm, "미디어 볼륨" to status.media).forEach { (name, percent) ->
                append(" · ")
                if (percent == 0) withStyle(warn) { append("$name 0%") } else append("$name $percent%")
            }
        },
        color = Palette.muted,
        fontSize = 11.sp,
    )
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

/** 선택 상자가 있는 행. 모든 행이 같은 비율이라 상자의 양 끝이 맞는다. */
@Composable
private fun SelectRow(title: String, modifier: Modifier = Modifier, box: @Composable () -> Unit) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(0.44f).padding(end = 6.dp), fontSize = 13.sp)
        Box(Modifier.weight(0.56f)) { box() }
    }
}

/** 한 줄 상자. 좁거나 글꼴이 크면 글자를 줄이고, 그래도 넘치면 말줄임한다. */
@Composable
private fun SelectBox(text: String, enabled: Boolean = true, dot: PillColor? = null, onClick: () -> Unit) {
    var size by remember(text) { mutableFloatStateOf(12f) }
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth().heightIn(min = 34.dp),
        shape = RoundedCornerShape(8.dp),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
    ) {
        if (dot != null) {
            ColorDot(dot)
            Spacer(Modifier.width(6.dp))
        }
        Text(
            "$text ▾", fontSize = size.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
            onTextLayout = { if (size > 9f && (it.hasVisualOverflow || it.isLineEllipsized(0))) size -= 1f },
        )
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
    var open by remember { mutableStateOf(false) }
    SelectRow(title) {
        SelectBox(selected) { open = true }
        DropdownMenu(open, onDismissRequest = { open = false }) {
            options.forEach { option ->
                DropdownMenuItem(text = { Text(label(option)) }, onClick = { open = false; onSelect(option) })
            }
        }
    }
}

@Composable
private fun SoundRow(model: AppViewModel, uri: String, onPick: (String) -> Unit) {
    val context = LocalContext.current
    val default = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
    val name = remember(uri) {
        if (uri.isBlank()) {
            "기본 알람음"
        } else {
            runCatching { RingtoneManager.getRingtone(context, Uri.parse(uri))?.getTitle(context) }
                .getOrNull() ?: "알 수 없는 알람음"
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            @Suppress("DEPRECATION")
            val picked = result.data?.getParcelableExtra<Uri>(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            onPick(if (picked == null || picked == default) "" else picked.toString())
        }
    }
    SelectRow("알람음") {
        SelectBox(name) {
            val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_DEFAULT_URI, default)
                .putExtra(
                    RingtoneManager.EXTRA_RINGTONE_EXISTING_URI,
                    if (uri.isBlank()) default else Uri.parse(uri),
                )
            runCatching { picker.launch(intent) }.onFailure { model.toast("알람음 선택기를 열 수 없어요") }
        }
    }
}

@Composable
private fun PillColorRow(selected: PillColor, enabled: Boolean, onSelect: (PillColor) -> Unit) {
    var open by remember { mutableStateOf(false) }
    SelectRow("알약 표시 색상", Modifier.alpha(if (enabled) 1f else 0.4f)) {
        SelectBox(colorTitle(selected), enabled, dot = selected) { open = true }
        DropdownMenu(open && enabled, onDismissRequest = { open = false }) {
            PillColor.entries.forEach { color ->
                DropdownMenuItem(
                    text = { Text(colorTitle(color)) },
                    leadingIcon = { ColorDot(color) },
                    onClick = { open = false; onSelect(color) },
                )
            }
        }
    }
}

@Composable
private fun ColorDot(color: PillColor) =
    Box(Modifier.size(14.dp).background(Color(color.argb), CircleShape))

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
