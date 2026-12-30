package io.github.rotationboard.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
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

@OptIn(ExperimentalMaterial3Api::class)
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
        // 본문 기본 줄 높이(24sp)가 모든 작은 글자에 적용되지 않게 한다.
        typography = Typography().let {
            it.copy(bodyLarge = it.bodyLarge.copy(lineHeight = TextUnit.Unspecified, letterSpacing = 0.sp))
        },
    ) {
        // 버튼·체크박스 둘레의 48dp 강제 여백을 없앤다.
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified, content = content)
    }
}

@Composable
fun Section(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = Palette.surface,
        border = BorderStroke(1.dp, Palette.line),
    ) {
        Column(
            Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            content = content,
        )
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

private val SmallPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)

@Composable
fun SmallButton(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentPadding: PaddingValues = SmallPadding,
    fontSize: TextUnit = 12.sp,
    onClick: () -> Unit,
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = 34.dp).defaultMinSize(minWidth = 36.dp),
        shape = RoundedCornerShape(8.dp),
        contentPadding = contentPadding,
    ) { Text(text, fontSize = fontSize, maxLines = 1) }
}

/** 주요 동작용 채움 버튼 */
@Composable
fun CompactButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = 38.dp),
        shape = RoundedCornerShape(8.dp),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
    ) { Text(text, fontSize = 13.sp) }
}

@Composable
fun ChoiceButton(
    text: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = SmallPadding,
    fontSize: TextUnit = 12.sp,
    onClick: () -> Unit,
) {
    if (selected) {
        Button(
            onClick,
            modifier.heightIn(min = 34.dp),
            shape = RoundedCornerShape(8.dp),
            contentPadding = contentPadding,
        ) { Text(text, fontSize = fontSize, maxLines = 1) }
    } else {
        SmallButton(text, modifier, contentPadding = contentPadding, fontSize = fontSize, onClick = onClick)
    }
}

@Composable
fun CheckRow(text: String, checked: Boolean, modifier: Modifier = Modifier, onChange: (Boolean) -> Unit) {
    // 체크박스가 작아진 대신 글자까지 누를 수 있게 한다.
    Row(
        modifier.heightIn(min = 34.dp)
            .toggleable(value = checked, role = Role.Checkbox, onValueChange = onChange)
            .padding(end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked, null)
        Spacer(Modifier.width(6.dp))
        Text(text, fontSize = 13.sp)
    }
}

/** 얇은 입력칸. 라벨은 칸 위에 작게 표시한다. */
@Composable
fun CompactField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String? = null,
    number: Boolean = false,
    color: Color = Palette.ink,
    minLines: Int = 1,
    maxLines: Int = 1,
    onFocus: (Boolean) -> Unit = {},
    leading: (@Composable () -> Unit)? = null,
) {
    var focused by remember { mutableStateOf(false) }
    Column(modifier) {
        if (label != null) {
            Text(label, color = Palette.muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            // isFocused 를 받으려면 입력칸 자체에 붙여야 한다.
            modifier = Modifier.fillMaxWidth().onFocusChanged {
                focused = it.isFocused
                onFocus(it.isFocused)
            },
            singleLine = maxLines == 1,
            minLines = minLines,
            maxLines = maxLines,
            textStyle = TextStyle(fontSize = 13.sp, color = color),
            keyboardOptions = if (number) KeyboardOptions(keyboardType = KeyboardType.Number) else KeyboardOptions.Default,
            cursorBrush = SolidColor(Palette.rh),
            decorationBox = { inner ->
                Box(
                    Modifier.heightIn(min = 36.dp)
                        .border(1.dp, if (focused) Palette.rh else Color(0xFF4A5A6E), RoundedCornerShape(8.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        leading?.invoke()
                        Box(Modifier.weight(1f)) {
                            if (value.isEmpty() && placeholder != null) {
                                Text(placeholder, color = Palette.muted, fontSize = 13.sp)
                            }
                            inner()
                        }
                    }
                }
            },
        )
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
    color: Color = Palette.ink,
    leading: (@Composable () -> Unit)? = null,
) {
    var text by remember { mutableStateOf(value) }
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(value, focused) { if (!focused) text = value }
    CompactField(
        value = text,
        onValueChange = { text = it; onChange(it) },
        modifier = modifier,
        label = label,
        placeholder = placeholder,
        number = number,
        color = color,
        onFocus = { focused = it },
        leading = leading,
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

/** 요일 7개를 항상 한 줄에 같은 폭으로 놓는다. */
@Composable
fun DayPills(days: List<Int>, onChange: (List<Int>) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        DAY_LABELS.forEachIndexed { i, name ->
            val day = i + 1
            val on = day in days
            Box(
                Modifier.weight(1f)
                    .heightIn(min = 34.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (on) Palette.rh else Palette.surface2)
                    .toggleable(value = on, role = Role.Checkbox) { checked ->
                        onChange(if (checked) (days + day).sorted() else days - day)
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(name, color = if (on) Color.White else Palette.muted, fontSize = 12.sp, maxLines = 1)
            }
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
