package io.github.rotationboard.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import io.github.rotationboard.AppViewModel
import io.github.rotationboard.core.AppData
import io.github.rotationboard.core.ImportSelection
import io.github.rotationboard.core.MAX_ZONE
import io.github.rotationboard.core.NameDraft
import io.github.rotationboard.core.ROW_KINDS
import io.github.rotationboard.core.TextImport
import io.github.rotationboard.core.TimeDraft
import java.io.File

@Composable
fun ImportButtons(model: AppViewModel) {
    val context = LocalContext.current
    var open by remember { mutableStateOf(false) }
    var photo by rememberSaveable { mutableStateOf<String?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let(model::recognize)
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        val uri = photo
        if (taken && uri != null) model.recognize(android.net.Uri.parse(uri))
    }
    Box {
        Button(onClick = { open = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)) {
            Text("📷 자동 입력 (스크린샷 · 텍스트)")
        }
        DropdownMenu(open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text("갤러리 · 스크린샷") }, onClick = {
                open = false
                pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            })
            DropdownMenuItem(text = { Text("카메라") }, onClick = {
                open = false
                val file = File(context.cacheDir, "camera/capture.jpg").apply { parentFile?.mkdirs() }
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
                photo = uri.toString()
                runCatching { camera.launch(uri) }.onFailure { model.toast("카메라 앱을 열 수 없어요") }
            })
            DropdownMenuItem(text = { Text("텍스트 붙여넣기") }, onClick = {
                open = false
                model.openText("")
            })
        }
    }
}

private data class Checked<T>(val value: T, val on: Boolean = true)

/** 적용 전 미리보기: 체크하고 직접 고친 항목만 반영한다. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImportSheet(model: AppViewModel, data: AppData, source: String) {
    val sheet = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        // 스크롤하다 실수로 닫히지 않게 닫기 버튼으로만 닫는다.
        confirmValueChange = { it != SheetValue.Hidden },
    )
    var raw by remember(source) { mutableStateOf(source) }
    var parsedFrom by remember(source) { mutableStateOf(source) }
    var version by remember(source) { mutableIntStateOf(0) }
    val draft = remember(parsedFrom, version) { TextImport.parse(parsedFrom) }
    val times = remember(draft) { draft.times.map { Checked(it) }.toMutableStateList() }
    val orders = remember(draft) { draft.orders.map { Checked(it) }.toMutableStateList() }
    val bundles = remember(draft) { draft.bundles.map { Checked(it) }.toMutableStateList() }
    val names = remember(draft) { draft.names.map { Checked(it) }.toMutableStateList() }
    var replace by remember(source) { mutableStateOf(true) }
    val needed = draft.names.maxOfOrNull { it.number.toIntOrNull() ?: 0 } ?: 0
    var rh by remember(source) { mutableStateOf(data.meta.rhCount.toString()) }
    var lh by remember(source) { mutableStateOf(data.meta.lhCount.toString()) }

    ModalBottomSheet(onDismissRequest = model::closeImport, sheetState = sheet) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp).imePadding(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SectionTitle("자동 입력 미리보기")
            Hint("3↔8, 1↔7 처럼 잘못 읽은 글자가 없는지 확인하고 고쳐 주세요.")
            OutlinedTextField(
                raw, { raw = it }, Modifier.fillMaxWidth(), minLines = 3, maxLines = 8,
                label = { Text("인식 원문 · 붙여넣기") },
            )
            SmallButton("원문 분석", Modifier.fillMaxWidth()) {
                parsedFrom = raw
                version++
            }
            if (draft.isEmpty) Hint("추출된 항목이 없어요. 원문을 붙여넣거나 고친 뒤 ‘원문 분석’을 눌러 주세요.")

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(rh, { rh = it }, Modifier.weight(1f), label = { Text("${data.meta.rhName} 인원") }, singleLine = true)
                OutlinedTextField(lh, { lh = it }, Modifier.weight(1f), label = { Text("${data.meta.lhName} 인원") }, singleLine = true)
            }
            val total = (rh.toIntOrNull() ?: 0) + (lh.toIntOrNull() ?: 0)
            if (needed > total) Hint("⚠ ${needed}번까지 인식됐어요. 인원을 늘리지 않으면 ${total}번 초과는 제외됩니다.")
            else if (total == 0) Hint("⚠ 순서·묶음·이름을 적용하려면 인원을 먼저 입력하세요.")

            if (times.isNotEmpty()) {
                SectionTitle("시간 구간")
                CheckRow("기존 시간표를 바꾸기 (끄면 뒤에 추가)", replace) { replace = it }
                times.forEachIndexed { i, item ->
                    fun set(v: TimeDraft) { times[i] = item.copy(value = v) }
                    val t = item.value
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Checkbox(item.on, { times[i] = item.copy(on = it) })
                        TimeButton(t.start, Modifier.weight(1f)) { set(t.copy(start = it)) }
                        TimeButton(t.end, Modifier.weight(1f)) { set(t.copy(end = it)) }
                        Dropdown(t.kind, ROW_KINDS, { it }, Modifier.weight(1f)) { set(t.copy(kind = it)) }
                    }
                    OutlinedTextField(
                        t.label, { set(t.copy(label = it)) }, Modifier.fillMaxWidth().padding(start = 48.dp),
                        label = { Text("구간 이름", fontSize = 12.sp) }, singleLine = true,
                    )
                }
            }
            TextItems("지정 작업순서 (적용하면 기존 순서를 바꿉니다)", orders)
            TextItems("묶음 작업", bundles)
            if (names.isNotEmpty()) {
                SectionTitle("작업자 이름")
                names.forEachIndexed { i, item ->
                    fun set(v: NameDraft) { names[i] = item.copy(value = v) }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Checkbox(item.on, { names[i] = item.copy(on = it) })
                        OutlinedTextField(item.value.number, { set(item.value.copy(number = it)) }, Modifier.width(72.dp), singleLine = true)
                        OutlinedTextField(item.value.name, { set(item.value.copy(name = it)) }, Modifier.weight(1f), singleLine = true)
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallButton("닫기", Modifier.weight(1f), onClick = model::closeImport)
                Button(
                    modifier = Modifier.weight(2f),
                    enabled = times.any { it.on } || orders.any { it.on } || bundles.any { it.on } || names.any { it.on },
                    onClick = {
                        val r = rh.trim().toIntOrNull()
                        val l = lh.trim().toIntOrNull()
                        if (r == null || l == null || r !in 0..MAX_ZONE || l !in 0..MAX_ZONE) {
                            model.toast("인원은 0~$MAX_ZONE 사이로 입력해 주세요")
                        } else {
                            model.applyImport(
                                ImportSelection(
                                    rhCount = r,
                                    lhCount = l,
                                    times = times.filter { it.on }.map { it.value },
                                    replaceTimes = replace,
                                    orders = orders.filter { it.on }.map { it.value },
                                    bundles = bundles.filter { it.on }.map { it.value },
                                    names = names.filter { it.on }.map { it.value },
                                ),
                            )
                        }
                    },
                ) { Text("선택 항목 적용") }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun TextItems(title: String, items: MutableList<Checked<String>>) {
    if (items.isEmpty()) return
    SectionTitle(title)
    items.forEachIndexed { i, item ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(item.on, { items[i] = item.copy(on = it) })
            OutlinedTextField(item.value, { items[i] = item.copy(value = it) }, Modifier.weight(1f), singleLine = true)
        }
    }
}
