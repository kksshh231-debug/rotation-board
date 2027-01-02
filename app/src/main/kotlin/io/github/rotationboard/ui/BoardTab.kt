package io.github.rotationboard.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.rotationboard.AppViewModel
import io.github.rotationboard.alarm.AlarmScheduler
import io.github.rotationboard.core.Phase
import io.github.rotationboard.core.AppData
import io.github.rotationboard.core.Bundle
import io.github.rotationboard.core.MasterSwitch
import io.github.rotationboard.core.Pattern
import io.github.rotationboard.core.RotationEngine
import io.github.rotationboard.core.SeqGroup
import io.github.rotationboard.core.Snapshot
import io.github.rotationboard.core.formatTime
import java.time.LocalDateTime

@Composable
fun Banner(model: AppViewModel, data: AppData, now: LocalDateTime) {
    val snap = remember(data, now) { RotationEngine.snapshot(data, now) }
    val locked = data.master.off
    val bundles = RotationEngine.validBundles(data.bundles, data.meta.total)
    val me = data.meta.myWorkerId.coerceIn(0, (data.meta.total - 1).coerceAtLeast(0))
    val name = data.worker(me).name
    val slot = snap.placement.slotOf(me)
    val position = when {
        data.meta.total == 0 -> "투입 인원을 설정해 주세요"
        slot != null -> {
            val tag = RotationEngine.slotTag(bundles, slot)
            (if ('+' in tag) tag else "${tag}번") + " · $name"
        }
        me in snap.placement.resting -> "쉼 · $name"
        me in snap.placement.off -> "OFF · $name"
        else -> "순환 대기 · $name"
    }
    val total = snap.autoOffset + snap.manualOffset
    val correction = when {
        total != 0 -> " · 일자보정 ${signed(total)}"
        snap.manualOffset != 0 -> " · 수동보정 ${signed(snap.manualOffset)}"
        else -> ""
    }
    // 전체 기능 OFF 동안에는 시계·구간 문구를 멈춘 안내로 바꾼다.
    val status = if (locked) "⏸ 전체 기능 OFF · 알람·일자 이동·연동 정지 · step ${snap.step}"
        else "${formatTime(now.hour, now.minute)} · ${snap.sched.text} · 교대 step ${snap.step}$correction"

    Section(Modifier.padding(start = 10.dp, end = 10.dp, top = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(position, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                Hint(status)
            }
            ChoiceButton(if (data.meta.autoSync) "연동 ON" else "수동", data.meta.autoSync, enabled = !locked) {
                model.update { RotationEngine.toggleSync(it, now) }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Dropdown(
                selected = if (data.meta.total == 0) "강조 작업자" else name,
                options = (0 until data.meta.total).toList(),
                label = { "${it + 1}. ${data.worker(it).name}" },
                modifier = Modifier.weight(1f),
                leading = if (data.meta.total == 0) null else {
                    { BoardMarker(snap, locked) }
                },
            ) { id -> model.update { it.copy(meta = it.meta.copy(myWorkerId = id)) } }
            SmallButton("◀") { model.update { RotationEngine.nudge(it, now, -1) } }
            SmallButton("현재", enabled = !locked) { model.update { RotationEngine.resetToNow(it) } }
            SmallButton("▶") { model.update { RotationEngine.nudge(it, now, 1) } }
        }
    }
}

/** 강조 작업자 표시: 작업 중이면 오늘의 작업 구간 순번, 아니면 ★ */
private fun activeMarker(snap: Snapshot): String =
    if (snap.sched.phase == Phase.WORK && snap.sched.workOrder > 0) snap.sched.workOrder.toString() else "★"

/** 전체 기능 OFF 동안에는 반짝이지 않는 ⏸ 를 보여 준다. */
@Composable
private fun BoardMarker(snap: Snapshot, locked: Boolean) {
    if (locked) {
        Text("⏸", color = Palette.muted, fontSize = 13.sp, modifier = Modifier.padding(end = 3.dp))
    } else {
        TwinkleStar(activeMarker(snap))
    }
}

/** 교대 알람·일자 이동·시간 연동을 한 번에 끄고 되돌린다. 알람 예약 갱신은 저장 후 ViewModel 이 처리한다. */
@Composable
private fun MasterToggle(model: AppViewModel, master: MasterSwitch, modifier: Modifier) {
    val context = LocalContext.current
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (!ok) model.toast("알림이 꺼져 있어요. ‘설정’ 탭의 ‘알림 권한’에서 허용해 주세요")
    }
    fun toggle() {
        val turningOn = master.off
        model.update { RotationEngine.toggleMaster(it, LocalDateTime.now()) }
        if (!turningOn) {
            AlarmScheduler.cancelSnooze(context)
            model.toast("전체 기능을 껐어요 (알람·일자 이동·연동)")
            return
        }
        model.toast("이전 상태로 전체 기능을 복구했어요")
        if (master.prevAlarm && Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) request.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    if (master.off) SmallButton("⏸ 전체 OFF", modifier.heightIn(min = 38.dp), fontSize = 13.sp, onClick = ::toggle)
    else CompactButton("⚡ 전체 ON", modifier, onClick = ::toggle)
}

private fun signed(n: Int) = if (n > 0) "+$n" else n.toString()

@Composable
fun BoardTab(model: AppViewModel, data: AppData, now: LocalDateTime) {
    val snap = remember(data, now) { RotationEngine.snapshot(data, now) }
    var bundleMode by rememberSaveable { mutableStateOf(false) }
    val selection = rememberSaveable(saver = stateListSaver<Int>()) { mutableStateListOf<Int>() }
    val bundles = RotationEngine.validBundles(data.bundles, data.meta.total)

    SequenceCard(model, data, snap, bundleMode) {
        bundleMode = it
        selection.clear()
    }

    if (bundleMode) {
        Section {
            Text(
                if (selection.isEmpty()) "묶을 칸 2개 이상 선택"
                else "선택: " + selection.joinToString(" + ") { "${it + 1}번" },
                fontSize = 13.sp,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallButton("취소") { bundleMode = false; selection.clear() }
                CompactButton(
                    "묶기",
                    enabled = selection.size >= 2,
                    onClick = {
                        val picked = selection.toList()
                        model.update { it.copy(bundles = RotationEngine.addBundle(it.bundles, picked)) }
                        bundleMode = false
                        selection.clear()
                        model.toast("묶음 작업을 저장했어요")
                    },
                )
            }
        }
    }

    if (data.meta.total == 0) {
        Section { Hint("‘작업자 · 로그’ 탭에서 투입 인원을 설정하거나, 위의 지정 작업순서 카드를 펼쳐 ‘스샷 · 텍스트’를 사용하세요.") }
        return
    }

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(
            Triple(data.meta.rhName, 0 until data.meta.rhCount, Palette.rh),
            Triple(data.meta.lhName, data.meta.rhCount until data.meta.total, Palette.lh),
        ).forEach { (zone, slots, color) ->
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Surface(color = color.copy(alpha = 0.2f), shape = RoundedCornerShape(8.dp)) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 5.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(zone, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
                        Text("${slots.count()}명", fontSize = 13.sp)
                    }
                }
                for (slot in slots) {
                    SlotCard(data, snap, bundles, slot, color, slot in selection) {
                        if (bundleMode) {
                            if (!selection.remove(slot)) selection.add(slot)
                        } else {
                            val wasOff = slot in data.offSlots
                            model.update {
                                it.copy(offSlots = if (wasOff) it.offSlots - slot else it.offSlots + slot)
                            }
                            model.toast("${slot + 1}번 작업 ${if (wasOff) "ON" else "OFF"}")
                        }
                    }
                }
            }
        }
    }

    val waiting = snap.placement.resting.map { "쉼: ${data.worker(it).name}" } +
        snap.placement.standby.map { data.worker(it).name }
    Section {
        SectionTitle("휴식 · 순환 대기 (${waiting.size}명)")
        Hint(if (waiting.isEmpty()) "대기 인원 없음" else waiting.joinToString("  ·  "))
    }

    if (bundles.isNotEmpty()) {
        Section {
            SectionTitle("묶음 작업 목록")
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                bundles.forEachIndexed { i, b ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            b.all.joinToString(" + ") { "${it + 1}번" },
                            Modifier.weight(1f), color = Palette.bundle(i),
                            fontSize = 13.sp, fontWeight = FontWeight.ExtraBold,
                        )
                        SmallButton("해제") {
                            val head = b.all.toSet()
                            model.update { d -> d.copy(bundles = d.bundles.filter { it.all.none(head::contains) }) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SlotCard(
    data: AppData,
    snap: Snapshot,
    bundles: List<Bundle>,
    slot: Int,
    zoneColor: Color,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val worker = snap.placement.slotToWorker[slot]
    val isOff = slot in data.offSlots
    val excluded = slot !in snap.placement.sequence.usedSlots
    val bundleIndex = RotationEngine.bundleIndexOf(bundles, slot)
    val textColor = bundleIndex?.let { Palette.bundle(it) } ?: Palette.ink
    val group = snap.placement.groupOfSlot[slot]
    val badges = buildList {
        if (bundleIndex != null) add(RotationEngine.slotTag(bundles, slot))
        if (snap.placement.sequence.groups.size > 1 && group != null) add("지정 ${group + 1}")
        if (isOff) add("OFF") else if (excluded) add("제외")
    }
    Surface(
        modifier = Modifier.fillMaxWidth().heightIn(min = 38.dp)
            .alpha(if (isOff || excluded) 0.5f else 1f)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(9.dp),
        color = Palette.surface2,
        border = if (selected) BorderStroke(2.dp, Palette.bundle(0)) else BorderStroke(1.dp, Palette.line),
    ) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(color = zoneColor, shape = RoundedCornerShape(6.dp)) {
                Text(
                    "${slot + 1}", Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                    color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold,
                )
            }
            Spacer(Modifier.width(6.dp))
            if (worker != null && worker == data.meta.myWorkerId) {
                BoardMarker(snap, data.master.off)
            }
            Text(
                when {
                    worker != null -> data.worker(worker).name
                    isOff -> "작업 OFF"
                    excluded -> "순환 제외"
                    else -> "(빈자리)"
                },
                Modifier.weight(1f),
                color = textColor, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (badges.isNotEmpty()) {
                Text(
                    badges.joinToString(" · "),
                    // 좁은 화면에서 긴 배지가 이름 자리를 모두 차지하지 않게 폭을 제한한다.
                    Modifier.padding(start = 4.dp).widthIn(max = 72.dp),
                    color = textColor, fontSize = 10.sp, textAlign = TextAlign.End,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun SequenceCard(
    model: AppViewModel,
    data: AppData,
    snap: Snapshot,
    bundleMode: Boolean,
    onMode: (Boolean) -> Unit,
) {
    FoldableSection(
        "순환 · 지정 작업순서 설정",
        data.foldSequence,
        { model.update { it.copy(foldSequence = !it.foldSequence) } },
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MasterToggle(model, data.master, Modifier.weight(1f))
            ImportButtons(model, Modifier.weight(1f))
        }
        Hint("1. 순환 순서 (기본 로테이션)")
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Pattern.entries.forEach { p ->
                ChoiceButton(
                    p.title, data.meta.pattern == p, Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 2.dp, vertical = 4.dp),
                    fontSize = 11.sp,
                ) {
                    model.update { it.copy(meta = it.meta.copy(pattern = p)) }
                }
            }
        }
        HorizontalDivider(color = Palette.line)
        CheckRow("2. 지정 작업순서 (켜면 입력한 순서대로 순환)", data.meta.customEnabled) { on ->
            model.update { it.copy(meta = it.meta.copy(customEnabled = on)) }
        }
        val saved = data.meta.customGroups
        val drafts = rememberSaveable(saved, saver = stateListSaver<String>()) { saved.ifEmpty { listOf("") }.toMutableStateList() }
        drafts.forEachIndexed { i, text ->
            Row(verticalAlignment = Alignment.Bottom) {
                CompactField(
                    value = text,
                    onValueChange = { drafts[i] = it },
                    label = "지정 ${i + 1}",
                    placeholder = "번호를 쉼표로 구분",
                    modifier = Modifier.weight(1f),
                )
                if (drafts.size > 1) SmallButton("삭제", Modifier.padding(start = 6.dp)) { drafts.removeAt(i) }
            }
        }
        Hint("마지막 번호가 앞의 번호와 같으면 그 지점부터 반복합니다. ‘쉼’도 넣을 수 있어요.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SmallButton("＋ 지정 작업 추가") { drafts.add("") }
            CompactButton("적용") {
                val values = drafts.map { it.trim() }.filter { it.isNotEmpty() }
                model.update { it.copy(meta = it.meta.copy(customGroups = values, customEnabled = values.isNotEmpty())) }
                model.toast(if (values.isEmpty()) "기본 순서로 돌아갔어요" else "지정 작업순서를 적용했어요")
            }
        }
        Text(sequenceStatus(snap), color = Palette.info, fontSize = 12.sp)
        HorizontalDivider(color = Palette.line)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ChoiceButton("일반 / OFF 모드", !bundleMode, Modifier.weight(1f)) { onMode(false) }
            ChoiceButton("묶음 설정 모드", bundleMode, Modifier.weight(1f)) { onMode(true) }
        }
    }
}

private fun sequenceStatus(snap: Snapshot): String {
    val seq = snap.placement.sequence
    if (!seq.custom) return "기본 로테이션 순서 적용 중"
    fun describe(g: SeqGroup) = (g.prefix + g.cycle).joinToString(" → ") { it.label }
    return if (seq.groups.size == 1) describe(seq.groups[0])
    else seq.groups.mapIndexed { i, g -> "[지정 ${i + 1}] ${describe(g)}" }.joinToString("\n")
}
