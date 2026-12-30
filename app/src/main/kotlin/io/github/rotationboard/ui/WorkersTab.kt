package io.github.rotationboard.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.rotationboard.AppViewModel
import io.github.rotationboard.core.AppData
import io.github.rotationboard.core.MAX_ZONE
import io.github.rotationboard.core.RotationEngine
import io.github.rotationboard.core.Worker
import java.time.LocalDateTime

@Composable
fun WorkersTab(model: AppViewModel, data: AppData, now: LocalDateTime) {
    val snap = remember(data, now) { RotationEngine.snapshot(data, now) }
    val meta = data.meta
    val bundles = RotationEngine.validBundles(data.bundles, meta.total)

    FoldableSection("투입 인원 · 시작 로그", data.foldWorkerTop, {
        model.update { it.copy(foldWorkerTop = !it.foldWorkerTop) }
    }) {
        var rh by rememberSaveable(meta.rhCount) { mutableStateOf(meta.rhCount.toString()) }
        var lh by rememberSaveable(meta.lhCount) { mutableStateOf(meta.lhCount.toString()) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(rh, { rh = it }, Modifier.weight(1f), label = { Text("${meta.rhName} 인원") }, singleLine = true)
            OutlinedTextField(lh, { lh = it }, Modifier.weight(1f), label = { Text("${meta.lhName} 인원") }, singleLine = true)
        }
        Button(
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                val r = rh.trim().toIntOrNull()
                val l = lh.trim().toIntOrNull()
                if (r == null || l == null || r !in 0..MAX_ZONE || l !in 0..MAX_ZONE) {
                    model.toast("인원은 구역마다 0~$MAX_ZONE 사이로 입력해 주세요")
                } else {
                    model.update { it.copy(meta = it.meta.copy(rhCount = r, lhCount = l)) }
                    model.toast("총 ${r + l}명 적용했어요")
                }
            },
        ) { Text("인원 적용 (현재 총 ${meta.total}명)") }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SyncedField(meta.rhName, { v -> model.update { it.copy(meta = it.meta.copy(rhName = v)) } }, Modifier.weight(1f), label = "왼쪽 구역 이름")
            SyncedField(meta.lhName, { v -> model.update { it.copy(meta = it.meta.copy(lhName = v)) } }, Modifier.weight(1f), label = "오른쪽 구역 이름")
        }
        HorizontalDivider(color = Palette.line)
        SectionTitle("일별 첫 시작 로그")
        Hint("하루 한 번, 실제 첫 시작 위치와 작업자를 기록합니다.")
        Button(
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                model.update { RotationEngine.logStart(it, now) }
                model.toast("로그를 저장했어요")
            },
        ) { Text("오늘 첫 시작 기록") }
        if (data.logs.isEmpty()) Hint("아직 기록된 로그가 없어요.")
        data.logs.forEach { log ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${log.date} ${log.time} · ${log.summary}", Modifier.weight(1f), fontSize = 13.sp)
                SmallButton("삭제") { model.update { d -> d.copy(logs = d.logs - log) } }
            }
        }
    }

    Section {
        SectionTitle("작업자 명단 (보드와 실시간 연동)")
        if (meta.total == 0) Hint("투입 인원을 먼저 설정해 주세요.")
        // 칸 번호순 → 쉼 → 대기 → OFF
        val rows = buildList {
            for (slot in 0 until meta.total) {
                val w = snap.placement.slotToWorker[slot] ?: continue
                val tag = RotationEngine.slotTag(bundles, slot)
                add(Triple(w, if ('+' in tag) tag else "${tag}번", RotationEngine.bundleIndexOf(bundles, slot)))
            }
            snap.placement.resting.forEach { add(Triple(it, "쉼", null)) }
            snap.placement.standby.forEach { add(Triple(it, "${it + 1}번·대기", null)) }
            snap.placement.off.forEach { add(Triple(it, "${it + 1}번·OFF", null)) }
        }
        rows.forEach { (id, tag, bundleIndex) ->
            key(id) {
                val worker = data.worker(id)
                val color = bundleIndex?.let { Palette.bundle(it) } ?: Palette.ink
                Row(Modifier.alpha(if (worker.on) 1f else 0.5f), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(worker.on, { on ->
                        model.update { d -> d.copy(workers = d.workers + (id to Worker(d.worker(id).name, on))) }
                    })
                    Text(tag, Modifier.width(62.dp), color = color, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.End)
                    Spacer(Modifier.width(8.dp))
                    if (id == meta.myWorkerId) TwinkleStar()
                    SyncedField(
                        worker.name,
                        { name ->
                            model.update { d ->
                                val value = name.trim().ifEmpty { AppData.defaultName(id) }
                                d.copy(workers = d.workers + (id to Worker(value, d.worker(id).on)))
                            }
                        },
                        Modifier.weight(1f),
                        color = color,
                    )
                }
            }
        }
    }

    Section {
        SectionTitle("이름 일괄 붙여넣기")
        var bulk by rememberSaveable { mutableStateOf("") }
        OutlinedTextField(bulk, { bulk = it }, Modifier.fillMaxWidth(), minLines = 3, placeholder = { Text("한 줄에 한 명씩, 1번부터", color = Palette.muted) })
        SmallButton("순서대로 이름 적용", Modifier.fillMaxWidth()) {
            val names = bulk.lines().map { it.trim() }.filter { it.isNotEmpty() }.take(meta.total)
            model.update { d ->
                d.copy(workers = d.workers + names.mapIndexed { i, n -> i to Worker(n, d.worker(i).on) })
            }
            model.toast("${names.size}명 이름을 반영했어요")
        }
    }
}
