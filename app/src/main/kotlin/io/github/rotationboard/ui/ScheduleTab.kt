package io.github.rotationboard.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.rotationboard.AppViewModel
import io.github.rotationboard.core.AppData
import io.github.rotationboard.core.ROW_KINDS
import io.github.rotationboard.core.RotationEngine
import io.github.rotationboard.core.ScheduleRow
import java.time.LocalDateTime
import java.util.UUID

@Composable
fun ScheduleTab(model: AppViewModel, data: AppData, now: LocalDateTime) {
    val sched = remember(data, now) { RotationEngine.schedule(data.rows, now) }
    val date = sched.workDate
    var todayOnly by rememberSaveable { mutableStateOf(false) }
    val active = data.rows.filter { RotationEngine.isRowActiveToday(it, date) }

    DayRotCard(model, data, RotationEngine.autoOffset(data.dayRot, date))

    Section {
        SectionTitle("작업 시간")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ChoiceButton("전체 보기", !todayOnly, Modifier.weight(1f)) { todayOnly = false }
            ChoiceButton("오늘 적용만", todayOnly, Modifier.weight(1f)) { todayOnly = true }
        }
        Hint("전체 ${data.rows.size}구간 · 오늘 적용 ${active.size}구간 · 교대 +1 ${active.count { it.rot }}회")
    }

    data.rows.forEachIndexed { index, row ->
        val activeToday = RotationEngine.isRowActiveToday(row, date)
        if (todayOnly && !activeToday) return@forEachIndexed
        key(row.id) { RowCard(model, data, row, sched.rowIndex == index, activeToday, date.toString()) }
    }

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        CompactButton(
            "+ 구간 추가",
            modifier = Modifier.weight(1f),
            onClick = {
                model.update {
                    // 마지막 구간이 끝나는 시각에서 이어서 추가한다.
                    val start = it.rows.lastOrNull()?.end ?: "08:00"
                    val hour = ((start.substringBefore(':').toIntOrNull() ?: 8) + 1) % 24
                    val end = "%02d:%s".format(hour, start.substringAfter(':'))
                    it.copy(rows = it.rows + ScheduleRow("r" + UUID.randomUUID(), start, end))
                }
            },
        )
        SmallButton("시간순 정렬", Modifier.weight(1f)) {
            model.update { it.copy(rows = RotationEngine.sortRows(it.rows)) }
        }
    }

    BackupCard(model)
}

@Composable
private fun RowCard(
    model: AppViewModel,
    data: AppData,
    row: ScheduleRow,
    current: Boolean,
    activeToday: Boolean,
    today: String,
) {
    val open = row.id in data.openRows
    var confirmDelete by remember { mutableStateOf(false) }
    fun edit(change: (ScheduleRow) -> ScheduleRow) =
        model.update { d -> d.copy(rows = d.rows.map { if (it.id == row.id) change(it) else it }) }

    Surface(
        modifier = Modifier.fillMaxWidth().alpha(if (activeToday) 1f else 0.6f),
        shape = RoundedCornerShape(10.dp),
        color = Palette.surface,
        border = BorderStroke(if (current) 2.dp else 1.dp, if (current) Palette.ok else Palette.line),
    ) {
        Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TimeButton(row.start, Modifier.weight(1f)) { v -> edit { it.copy(start = v) } }
                Text("~")
                TimeButton(row.end, Modifier.weight(1f)) { v -> edit { it.copy(end = v) } }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Dropdown(row.kind, ROW_KINDS, { it }, Modifier.weight(1f)) { v -> edit { it.copy(kind = v) } }
                CheckRow("+1", row.rot) { v -> edit { it.copy(rot = v) } }
                SmallButton(if (open) "접기 ▲" else "개별 ▾") {
                    model.update { it.copy(openRows = if (open) it.openRows - row.id else it.openRows + row.id) }
                }
                SmallButton("×", Modifier.padding(start = 4.dp)) { confirmDelete = true }
            }
            val summary = buildList {
                if (row.label.isNotBlank()) add(row.label)
                if (!row.enabled) add("OFF")
                else if (row.paused) add("일시중지" + if (row.pauseUntil.isNotBlank()) " ~${row.pauseUntil}" else "")
                if (row.override) {
                    val weeks = if (row.weeks <= 1) "매주" else "${row.weeks}주마다"
                    add("$weeks · ${describeDays(row.days)}")
                }
                if (!activeToday) add("오늘 미적용")
            }
            if (summary.isNotEmpty()) Hint(summary.joinToString(" · "))

            if (open) {
                HorizontalDivider(color = Palette.line)
                Row {
                    CheckRow("사용 ON", row.enabled) { v -> edit { it.copy(enabled = v) } }
                    CheckRow("일시중지", row.paused) { v -> edit { it.copy(paused = v) } }
                }
                DateButton(row.pauseUntil, "중지 종료일: 해제할 때까지", Modifier.fillMaxWidth(), row.paused) { v ->
                    edit { it.copy(pauseUntil = v) }
                }
                SyncedField(row.label, { v -> edit { it.copy(label = v) } }, Modifier.fillMaxWidth(), label = "구간 이름")
                CheckRow("개별 주기·요일 직접 지정", row.override) { v ->
                    edit { it.copy(override = v, startDate = it.startDate.ifBlank { today }) }
                }
                if (row.override) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Dropdown(
                            if (row.weeks <= 1) "매주" else "${row.weeks}주마다",
                            (1..8).toList(),
                            { if (it == 1) "매주 (1주)" else "${it}주마다" },
                            Modifier.weight(1f),
                        ) { v -> edit { it.copy(weeks = v) } }
                        DateButton(row.startDate, "시작일", Modifier.weight(1f)) { v -> edit { it.copy(startDate = v) } }
                    }
                    DayPills(row.days) { v -> edit { it.copy(days = v) } }
                    Hint("요일을 고르지 않으면 매일 적용합니다.")
                }
            }
        }
    }

    if (confirmDelete) {
        ConfirmDialog("${row.start}~${row.end} 구간을 삭제할까요?", "삭제", { confirmDelete = false }) {
            model.update { d -> d.copy(rows = d.rows.filter { it.id != row.id }, openRows = d.openRows - row.id) }
        }
    }
}

private fun describeDays(days: List<Int>) = when {
    days.isEmpty() || days.size == 7 -> "매일"
    days == listOf(1, 2, 3, 4, 5) -> "평일(월~금)"
    days == listOf(6, 7) -> "주말(토·일)"
    else -> days.joinToString("·") { DAY_LABELS[it - 1] }
}

@Composable
private fun DayRotCard(model: AppViewModel, data: AppData, offset: Int) {
    val rot = data.dayRot
    val open = data.openDayRot
    Section {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionTitle("일자 이동", Modifier.weight(1f))
            SmallButton(if (open) "접기 ▲" else "펼침 ▼") {
                model.update { it.copy(openDayRot = !it.openDayRot) }
            }
        }
        Hint(
            "자동 +1 ${if (rot.enabled) "ON" else "OFF"} · 기준일 ${rot.baseDate} · " +
                "${describeOperatingDays(rot.days)} · 보정 ${if (offset > 0) "+$offset" else "$offset"}",
        )
        if (open) {
            CheckRow("운영일이 지날 때마다 자동 +1", rot.enabled) { v ->
                model.update { it.copy(dayRot = it.dayRot.copy(enabled = v)) }
            }
            if (rot.enabled) {
                DateButton(rot.baseDate, "기준일 선택", Modifier.fillMaxWidth()) { v ->
                    if (v.isNotEmpty()) model.update { it.copy(dayRot = it.dayRot.copy(baseDate = v)) }
                }
                Hint("운영 요일 (선택이 없으면 월~토)")
                DayPills(rot.days) { v -> model.update { it.copy(dayRot = it.dayRot.copy(days = v)) } }
            }
        }
    }
}

/** 선택이 없으면 엔진 기본값(월~토). 3일 이상 이어지면 범위로 줄인다. */
private fun describeOperatingDays(days: List<Int>): String {
    if (days.isEmpty()) return "월~토"
    if (days.size == 7) return "매일"
    val first = days.first()
    return if (days.size >= 3 && days.last() - first == days.size - 1) {
        "${DAY_LABELS[first - 1]}~${DAY_LABELS[days.last() - 1]}"
    } else {
        days.joinToString("·") { DAY_LABELS[it - 1] }
    }
}

@Composable
private fun BackupCard(model: AppViewModel) {
    var confirmImport by remember { mutableStateOf(false) }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri?.let(model::exportTo)
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(model::importFrom)
    }
    Section {
        SectionTitle("백업 / 복원 (JSON)")
        Hint("v3 저장 구조(v3_*)와 호환됩니다.")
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
