package io.github.rotationboard.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.rotationboard.core.parseDate
import io.github.rotationboard.core.parseMinutes
import io.github.rotationboard.core.formatTime
import java.time.LocalDate

object Palette {
    val bg = Color(0xFF0F1419)
    val surface = Color(0xFF171E26)
    val surface2 = Color(0xFF1F2833)
    val line = Color(0xFF2B3746)
    val ink = Color(0xFFEEF3F8)
    val muted = Color(0xFF8FA0B2)
    val rh = Color(0xFF3B82F6)
    val lh = Color(0xFF14B8A6)
    val ok = Color(0xFF22C55E)
    val warn = Color(0xFFF59E0B)
    val star = Color(0xFFFACC15)
    private val bundles = listOf(
        Color(0xFFD8B4FE), Color(0xFFF9A8D4), Color(0xFF7DD3FC), Color(0xFF6EE7B7), Color(0xFFFCD34D),
    )

    fun bundle(index: Int) = bundles[index % bundles.size]
}

val DAY_LABELS = listOf("월", "화", "수", "목", "금", "토", "일")

fun <T> stateListSaver() = listSaver<SnapshotStateList<T>, T>(
    save = { it.toList() },
    restore = { it.toMutableStateList() },
)

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Palette.rh, onPrimary = Color.White,
            secondaryContainer = Color(0xFF263B5A), onSecondaryContainer = Color.White,
            background = Palette.bg, onBackground = Palette.ink,
            surface = Palette.bg, onSurface = Palette.ink,
            surfaceVariant = Palette.surface2, onSurfaceVariant = Palette.muted,
            surfaceContainer = Palette.surface, surfaceContainerLow = Palette.surface,
            surfaceContainerHigh = Palette.surface2, surfaceContainerHighest = Palette.surface2,
            outline = Color(0xFF4A5A6E), outlineVariant = Palette.line,
        ),
        content = content,
    )
}

@Composable
fun Section(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = Palette.surface,
        border = BorderStroke(1.dp, Palette.line),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

@Composable
fun FoldableSection(title: String, folded: Boolean, onToggle: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Section {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionTitle(title, Modifier.weight(1f))
            SmallButton(if (folded) "펼침 ▼" else "접기 ▲", onClick = onToggle)
        }
        if (!folded) content()
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, fontWeight = FontWeight.Bold, fontSize = 14.sp)

@Composable
fun Hint(text: String) = Text(text, color = Palette.muted, fontSize = 12.sp)

@Composable
fun SmallButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = 44.dp).defaultMinSize(minWidth = 44.dp),
        shape = RoundedCornerShape(10.dp),
        contentPadding = PaddingValues(horizontal = 10.dp),
    ) { Text(text, fontSize = 13.sp) }
}

@Composable
fun ChoiceButton(text: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    if (selected) {
        Button(onClick, modifier.heightIn(min = 44.dp), shape = RoundedCornerShape(10.dp), contentPadding = PaddingValues(4.dp)) {
            Text(text, fontSize = 12.sp)
        }
    } else {
        SmallButton(text, modifier, onClick = onClick)
    }
}

@Composable
fun CheckRow(text: String, checked: Boolean, modifier: Modifier = Modifier, onChange: (Boolean) -> Unit) {
    Row(modifier.heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked, onChange)
        Text(text, fontSize = 13.sp)
    }
}

/** 입력할 때마다 저장하되, 편집 중에는 바깥 값으로 덮어쓰지 않는다 (한글 조합 유지). */
@Composable
fun SyncedField(
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String? = null,
    number: Boolean = false,
    color: Color = Color.Unspecified,
) {
    var text by remember { mutableStateOf(value) }
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(value, focused) { if (!focused) text = value }
    OutlinedTextField(
        value = text,
        onValueChange = { text = it; onChange(it) },
        modifier = modifier.onFocusChanged { focused = it.isFocused },
        label = label?.let { { Text(it) } },
        placeholder = placeholder?.let { { Text(it, color = Palette.muted) } },
        singleLine = true,
        textStyle = LocalTextStyle.current.copy(fontSize = 14.sp, color = if (color == Color.Unspecified) Palette.ink else color),
        keyboardOptions = if (number) KeyboardOptions(keyboardType = KeyboardType.Number) else KeyboardOptions.Default,
    )
}

@Composable
fun <T> Dropdown(
    selected: String,
    options: List<T>,
    label: (T) -> String,
    modifier: Modifier = Modifier,
    onSelect: (T) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        SmallButton("$selected ▾", Modifier.fillMaxWidth()) { open = true }
        DropdownMenu(open, onDismissRequest = { open = false }) {
            options.forEach { option ->
                DropdownMenuItem(text = { Text(label(option)) }, onClick = { open = false; onSelect(option) })
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimeButton(value: String, modifier: Modifier = Modifier, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    SmallButton(value.ifBlank { "--:--" }, modifier) { open = true }
    if (open) {
        val minutes = parseMinutes(value) ?: 0
        val state = rememberTimePickerState(minutes / 60, minutes % 60, is24Hour = true)
        AlertDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton({ open = false; onPick(formatTime(state.hour, state.minute)) }) { Text("확인") }
            },
            dismissButton = { TextButton({ open = false }) { Text("취소") } },
            text = { TimePicker(state) },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateButton(value: String, empty: String, modifier: Modifier = Modifier, enabled: Boolean = true, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    SmallButton(value.ifBlank { empty }, modifier, enabled) { open = true }
    if (open) {
        val state = rememberDatePickerState(
            initialSelectedDateMillis = parseDate(value)?.toEpochDay()?.times(86_400_000L),
        )
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton({
                    open = false
                    state.selectedDateMillis?.let { onPick(LocalDate.ofEpochDay(it / 86_400_000L).toString()) }
                }) { Text("확인") }
            },
            dismissButton = { TextButton({ open = false; onPick("") }) { Text("지우기") } },
        ) { DatePicker(state) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DayPills(days: List<Int>, onChange: (List<Int>) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        DAY_LABELS.forEachIndexed { i, name ->
            val day = i + 1
            FilterChip(
                selected = day in days,
                onClick = { onChange(if (day in days) days - day else (days + day).sorted()) },
                label = { Text(name) },
                modifier = Modifier.heightIn(min = 44.dp),
            )
        }
    }
}

@Composable
fun ConfirmDialog(message: String, confirm: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        text = { Text(message) },
        confirmButton = { TextButton({ onDismiss(); onConfirm() }) { Text(confirm) } },
        dismissButton = { TextButton(onDismiss) { Text("취소") } },
    )
}

@Composable
fun TwinkleStar() {
    val phase by rememberInfiniteTransition(label = "star").animateFloat(
        initialValue = 1f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(tween(550, easing = LinearEasing), RepeatMode.Reverse),
        label = "twinkle",
    )
    Text(
        "★",
        color = Palette.star,
        fontSize = 14.sp,
        modifier = Modifier.padding(end = 3.dp).scale(0.86f + 0.32f * phase).alpha(0.28f + 0.72f * phase),
    )
}
