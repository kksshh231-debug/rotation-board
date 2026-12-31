package io.github.rotationboard.core

import java.time.LocalDate

/** 칸·작업자 번호는 내부에서 0부터, 화면에서는 1부터 표시한다. */
const val MAX_ZONE = 30
const val MAX_LOGS = 60

enum class Pattern(val key: String, val title: String) {
    CROSS_DOWN("cross-down", "X교차 ↓"),
    CW("cw", "시계 ↻"),
    CCW("ccw", "반시계 ↺"),
    CROSS_UP("cross-up", "X교차 ↑");

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: CROSS_DOWN
    }
}

val ROW_KINDS = listOf("작업", "휴식", "점심", "기타")

data class Meta(
    val rhCount: Int = 0,
    val lhCount: Int = 0,
    val rhName: String = "RH",
    val lhName: String = "LH",
    val pattern: Pattern = Pattern.CROSS_DOWN,
    val customEnabled: Boolean = false,
    val customGroups: List<String> = emptyList(),
    val autoSync: Boolean = true,
    val myWorkerId: Int = 0,
    /** 수동 모드에서 쓰는 교대 step */
    val step: Int = 0,
) {
    val total get() = rhCount + lhCount
}

data class Bundle(val head: Int, val members: List<Int>) {
    val all get() = listOf(head) + members
}

data class ScheduleRow(
    val id: String,
    val start: String,
    val end: String,
    val kind: String = "작업",
    val rot: Boolean = true,
    val enabled: Boolean = true,
    val paused: Boolean = false,
    val pauseUntil: String = "",
    val override: Boolean = false,
    val weeks: Int = 1,
    val startDate: String = "",
    /** 1=월 .. 7=일, 비어 있으면 매일 */
    val days: List<Int> = emptyList(),
    val label: String = "",
    /** 이 구간 시작 알람 */
    val alarm: Boolean = true,
)

data class DayRot(
    val enabled: Boolean = true,
    val baseDate: String = "",
    /** 운영 요일. 비어 있으면 월~토 (v3 호환) */
    val days: List<Int> = emptyList(),
    val manualDate: String = "",
    val manualOffset: Int = 0,
)

data class Worker(val name: String, val on: Boolean = true)

data class StartLog(val date: String, val time: String, val summary: String)

enum class AlarmMode { SOUND_VIBRATE, VIBRATE, SILENT }

/** 알람이 화면에 나타나는 모양 */
enum class AlarmPopupStyle { FULL_SCREEN, BANNER, PILL }

/** 작은 바(알약) 배경색 */
enum class PillColor { SLATE, BLUE, GREEN, PURPLE, AMBER }

/** 알람 소리를 내보낼 곳 */
enum class AlarmOutput { BOTH, HEADSET, SPEAKER }

data class AlarmSettings(
    val enabled: Boolean = false,
    /** 미리알림(분). 0=정시 */
    val leadMinutes: Int = 0,
    val mode: AlarmMode = AlarmMode.SOUND_VIBRATE,
    /** 울림 시간(초). 0=누를 때까지 */
    val durationSec: Int = 0,
    /** false 면 휴대폰 사용 중에는 울리지 않음 */
    val ringWhileInUse: Boolean = true,
    val popupStyle: AlarmPopupStyle = AlarmPopupStyle.BANNER,
    val pillColor: PillColor = PillColor.SLATE,
    /** 빈 문자열이면 기본 알람음 */
    val soundUri: String = "",
    /** 다시 알림(분). 0=사용 안 함 */
    val snoozeMinutes: Int = 0,
    /** 점점 커지게(초). 0=처음부터 최대 */
    val fadeInSec: Int = 0,
    /** 울리는 동안 이어폰 버튼 2번으로 끄기 */
    val headsetDoubleTapDismiss: Boolean = false,
    val outputMode: AlarmOutput = AlarmOutput.BOTH,
) {
    /** 예전 백업과의 호환용. 전체화면이 아니면 true */
    val headsUpOnly: Boolean get() = popupStyle != AlarmPopupStyle.FULL_SCREEN
}

/** 화면 테마 */
enum class AppTheme { SYSTEM, DARK, LIGHT }

/** 전체 기능 ON/OFF. 끌 때의 알람·일자 이동·시간 연동 상태를 기억해 다시 켤 때 되돌린다. */
data class MasterSwitch(
    val off: Boolean = false,
    val prevAlarm: Boolean = true,
    val prevDayRot: Boolean = true,
    val prevAutoSync: Boolean = true,
)

/** 위젯 글자 크기 선택지(%) */
val WIDGET_TEXT_SCALES = listOf(80, 90, 100, 110, 120, 130, 140)

data class AppData(
    val meta: Meta = Meta(),
    val offSlots: Set<Int> = emptySet(),
    val bundles: List<Bundle> = emptyList(),
    val rows: List<ScheduleRow> = emptyList(),
    val dayRot: DayRot = DayRot(),
    val workers: Map<Int, Worker> = emptyMap(),
    val logs: List<StartLog> = emptyList(),
    val foldSequence: Boolean = false,
    val foldWorkerTop: Boolean = false,
    val openRows: Set<String> = emptySet(),
    /** 일자 이동 카드는 기본 접힘 */
    val foldDayRot: Boolean = true,
    /** 마지막에 보던 하단 탭 (0~3) */
    val lastTab: Int = 0,
    /** 작업 시간 탭에서 '오늘 적용만' 선택 */
    val schedTodayOnly: Boolean = false,
    val alarmSettings: AlarmSettings = AlarmSettings(),
    val theme: AppTheme = AppTheme.DARK,
    /** 홈 화면 위젯 글자 크기(%) */
    val widgetTextScale: Int = 100,
    val master: MasterSwitch = MasterSwitch(),
) {
    fun worker(id: Int): Worker = workers[id] ?: Worker(defaultName(id))

    companion object {
        fun defaultName(id: Int) = "작업자 ${id + 1}"
    }
}

fun parseDate(s: String): LocalDate? =
    if (Regex("""\d{4}-\d{2}-\d{2}""").matches(s)) runCatching { LocalDate.parse(s) }.getOrNull() else null

/** "HH:mm" → 분. 형식이 틀리면 null */
fun parseMinutes(s: String): Int? {
    val m = Regex("""^(\d{1,2}):(\d{2})$""").find(s.trim()) ?: return null
    val h = m.groupValues[1].toInt()
    val min = m.groupValues[2].toInt()
    return if (h <= 23 && min <= 59) h * 60 + min else null
}

fun formatTime(h: Int, m: Int) = "%02d:%02d".format(h, m)
