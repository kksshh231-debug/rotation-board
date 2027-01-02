package io.github.rotationboard.core

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

data class SeqToken(val idx: Int?, val label: String) {
    val isRest get() = idx == null
}

data class SeqGroup(val prefix: List<SeqToken>, val cycle: List<SeqToken>) {
    val usedSlots: Set<Int> get() = (prefix + cycle).mapNotNull { it.idx }.toSet()
    val valid get() = cycle.isNotEmpty()
}

data class Sequence(val custom: Boolean, val groups: List<SeqGroup>) {
    val usedSlots: Set<Int> get() = groups.flatMap { it.usedSlots }.toSet()
}

enum class Phase { EMPTY, BEFORE, WORK, BREAK, AFTER }

data class SchedState(
    val phase: Phase,
    val step: Int,
    val rowIndex: Int,
    val text: String,
    /** 이 시간표가 속한 근무일. 자정을 넘긴 근무는 시작한 날짜 */
    val workDate: LocalDate,
    /** 다음으로 시작하는 구간의 시각 */
    val nextStart: String? = null,
    /** 작업 중일 때 오늘 몇 번째 '작업' 구간인지(1부터). 그 밖에는 0 */
    val workOrder: Int = 0,
)

data class Placement(
    val sequence: Sequence,
    /** 칸 → 작업자 번호 (배정 순서 유지) */
    val slotToWorker: Map<Int, Int>,
    val resting: List<Int>,
    val standby: List<Int>,
    val off: List<Int>,
    val groupOfSlot: Map<Int, Int>,
) {
    fun slotOf(workerId: Int): Int? = slotToWorker.entries.firstOrNull { it.value == workerId }?.key
}

data class Snapshot(
    val sched: SchedState,
    val autoOffset: Int,
    val manualOffset: Int,
    val step: Int,
    val placement: Placement,
)

/** 보드·시간표·명단이 공유하는 단일 순환 엔진. 안드로이드에 의존하지 않는다. */
object RotationEngine {
    private const val DAY = 1440
    private val DEFAULT_OPERATING_DAYS = listOf(1, 2, 3, 4, 5, 6)
    private val REST = Regex("""^(쉼|휴식|휴|rest|off|-)$""", RegexOption.IGNORE_CASE)

    fun isRowActiveToday(row: ScheduleRow, date: LocalDate): Boolean {
        if (!row.enabled) return false
        if (row.paused) {
            val until = parseDate(row.pauseUntil) ?: return false
            if (!date.isAfter(until)) return false
        }
        if (row.override) {
            if (row.days.isNotEmpty() && date.dayOfWeek.value !in row.days) return false
            val w = row.weeks.coerceIn(1, 8)
            val start = parseDate(row.startDate)
            if (w > 1 && start != null) {
                val diff = ChronoUnit.DAYS.between(start, date)
                if (Math.floorMod(Math.floorDiv(diff, 7L), w.toLong()) != 0L) return false
            }
        }
        return true
    }

    private class Span(val index: Int, val row: ScheduleRow, val s: Int, val e: Int)

    /** 목록 순서대로 읽으며 앞 구간보다 이른 시각은 다음 날로 본다. */
    private fun normalize(rows: List<ScheduleRow>, date: LocalDate): List<Span> {
        val out = ArrayList<Span>()
        var prev = -1
        rows.forEachIndexed { i, r ->
            if (!isRowActiveToday(r, date)) return@forEachIndexed
            var s = parseMinutes(r.start) ?: return@forEachIndexed
            var e = parseMinutes(r.end) ?: return@forEachIndexed
            while (prev >= 0 && s < prev) s += DAY
            while (e <= s) e += DAY
            out.add(Span(i, r, s, e))
            prev = s
        }
        return out
    }

    /** workDate 근무에 적용되는 구간과 실제 시작 시각 (자정을 넘긴 구간은 다음 날) */
    fun rowStarts(rows: List<ScheduleRow>, workDate: LocalDate): List<Pair<ScheduleRow, LocalDateTime>> =
        normalize(rows, workDate).map { it.row to workDate.atStartOfDay().plusMinutes(it.s.toLong()) }

    /** workDate 근무에 적용되는 구간의 실제 시작·끝 시각 */
    fun rowSpans(rows: List<ScheduleRow>, workDate: LocalDate): List<Pair<LocalDateTime, LocalDateTime>> =
        normalize(rows, workDate).map {
            val day = workDate.atStartOfDay()
            day.plusMinutes(it.s.toLong()) to day.plusMinutes(it.e.toLong())
        }

    /** now 이후에 화면 내용이 바뀌는 첫 시각: 구간의 시작·끝, 늦어도 다음 자정 */
    fun nextBoundary(rows: List<ScheduleRow>, now: LocalDateTime): LocalDateTime {
        val today = now.toLocalDate()
        val edges = (-1L..0L).flatMap { rowSpans(rows, today.plusDays(it)) }.flatMap { listOf(it.first, it.second) }
        return (edges + today.plusDays(1).atStartOfDay()).filter { it.isAfter(now) }.min()
    }

    fun isOperatingDay(dayRot: DayRot, date: LocalDate): Boolean =
        !dayRot.enabled || date.dayOfWeek.value in dayRot.days.ifEmpty { DEFAULT_OPERATING_DAYS }

    fun schedule(rows: List<ScheduleRow>, now: LocalDateTime): SchedState {
        var date = now.toLocalDate()
        var nowM = now.hour * 60 + now.minute

        // 어제 시작해 자정을 넘긴 근무가 아직 끝나지 않았으면 어제 근무일로 계산한다.
        val yesterday = normalize(rows, date.minusDays(1))
        val spans: List<Span>
        if (yesterday.isNotEmpty() && nowM < yesterday.first().s && nowM + DAY <= yesterday.maxOf { it.e }) {
            spans = yesterday
            date = date.minusDays(1)
            nowM += DAY
        } else {
            spans = normalize(rows, date)
        }

        if (spans.isEmpty()) {
            val text = if (rows.isEmpty()) "시간표 없음" else "오늘 적용 구간 없음"
            return SchedState(Phase.EMPTY, 0, -1, text, date)
        }
        if (nowM < spans.first().s) {
            val first = spans.first().row
            return SchedState(Phase.BEFORE, 0, -1, "시업 전 (${first.start} 시작)", date, first.start)
        }

        var step = 0
        var workCount = 0
        for ((k, it) in spans.withIndex()) {
            if (it.row.kind == "작업") workCount++
            val next = spans.getOrNull(k + 1)
            if (nowM >= it.s && nowM < it.e) {
                val label = if (it.row.label.isNotBlank()) " ${it.row.label}" else ""
                val working = it.row.kind == "작업"
                val suffix = if (working) "작업 중" else it.row.kind
                return SchedState(
                    if (working) Phase.WORK else Phase.BREAK, step, it.index,
                    "${it.row.start}~${it.row.end}$label $suffix", date, next?.row?.start,
                    workOrder = if (working) workCount else 0,
                )
            }
            if (nowM >= it.e) {
                // 끝난 구간은 어떤 경우에도 바로 +1. 빈 시간 판정보다 먼저 처리한다.
                if (it.row.rot) step++
                if (next != null && nowM < next.s) {
                    return SchedState(Phase.BREAK, step, it.index, "휴식/식사 중 (${next.row.start} 재개)", date, next.row.start)
                }
            }
        }
        return SchedState(Phase.AFTER, step, -1, "금일 작업 종료", date)
    }

    /** base 다음 날부터 target 까지의 운영일 수. target 이 과거면 음수 */
    fun countOperatingDays(base: LocalDate, target: LocalDate, days: List<Int>): Int {
        if (base == target) return 0
        val dir = if (target.isAfter(base)) 1L else -1L
        var d = base
        var count = 0
        while (d != target) {
            d = d.plusDays(dir)
            if (days.isEmpty() || d.dayOfWeek.value in days) count += dir.toInt()
        }
        return count
    }

    fun autoOffset(dayRot: DayRot, date: LocalDate): Int {
        if (!dayRot.enabled) return 0
        val base = parseDate(dayRot.baseDate) ?: return 0
        return countOperatingDays(base, date, dayRot.days.ifEmpty { DEFAULT_OPERATING_DAYS })
    }

    /** 전체 기능 OFF 이면 일자 이동을 멈춘다. */
    fun autoOffset(data: AppData, date: LocalDate): Int =
        if (data.master.off) 0 else autoOffset(data.dayRot, date)

    fun manualOffset(dayRot: DayRot, date: LocalDate) =
        if (dayRot.manualDate == date.toString()) dayRot.manualOffset else 0

    fun parseSequence(raw: String, total: Int): SeqGroup {
        val seq = raw.split(Regex("""[,→>\s]+""")).filter { it.isNotBlank() }.mapNotNull { t ->
            when {
                REST.matches(t) -> SeqToken(null, "쉼")
                t.contains('/') -> {
                    val nums = t.split('/').mapNotNull { leadingInt(it) }.filter { it in 1..total }
                    nums.firstOrNull()?.let { SeqToken(it - 1, nums.joinToString("/")) }
                }
                else -> leadingInt(t)?.takeIf { it in 1..total }?.let { SeqToken(it - 1, it.toString()) }
            }
        }
        if (seq.size >= 2) {
            // 마지막 토큰이 앞에 나온 토큰이면 ρ-루프: 그 지점부터 반복
            val match = seq.dropLast(1).indexOf(seq.last())
            if (match >= 0) return SeqGroup(seq.take(match), seq.subList(match, seq.size - 1))
        }
        return SeqGroup(emptyList(), seq)
    }

    private fun leadingInt(s: String): Int? = s.trim().takeWhile { it.isDigit() }.toIntOrNull()

    fun defaultOrder(meta: Meta): List<Int> {
        val r = (0 until meta.rhCount).toList()
        val l = (meta.rhCount until meta.total).toList()
        return when (meta.pattern) {
            Pattern.CW -> r.reversed() + l
            Pattern.CCW -> r + l.reversed()
            Pattern.CROSS_UP -> r.reversed() + l.reversed()
            Pattern.CROSS_DOWN -> r + l
        }
    }

    fun resolveSequence(data: AppData): Sequence {
        val meta = data.meta
        if (meta.customEnabled) {
            // OFF 칸은 빈자리가 남지 않도록 순서에서 뺀다. '쉼' 은 남긴다.
            fun List<SeqToken>.active() = filter { it.idx == null || it.idx !in data.offSlots }
            val groups = meta.customGroups.map { parseSequence(it, meta.total) }
                .map { SeqGroup(it.prefix.active(), it.cycle.active()) }
                .filter { it.valid }
            if (groups.isNotEmpty()) return Sequence(true, groups)
        }
        // 묶음의 짝 칸도 순환에 남는다. 직접 끈 칸만 빠진다.
        val cycle = defaultOrder(meta).filter { it !in data.offSlots }.map { SeqToken(it, (it + 1).toString()) }
        return Sequence(false, listOf(SeqGroup(emptyList(), cycle)))
    }

    fun place(data: AppData, step: Int): Placement {
        val total = data.meta.total
        val seq = resolveSequence(data)
        val eff = step.coerceAtLeast(0)
        val off = (0 until total).filter { !data.worker(it).on || it in data.offSlots }
        val slots = LinkedHashMap<Int, Int>()
        val resting = ArrayList<Int>()
        val standby = ArrayList<Int>()
        val placed = HashSet<Int>()
        val groupOfSlot = HashMap<Int, Int>()

        seq.groups.forEachIndexed { gi, g ->
            val positions = g.prefix + g.cycle
            val p = g.prefix.size
            val c = g.cycle.size
            val home = HashMap<Int, Int>()
            positions.forEachIndexed { i, t ->
                val idx = t.idx ?: return@forEachIndexed
                groupOfSlot.putIfAbsent(idx, gi)
                home.putIfAbsent(idx, i)
            }
            for (w in 0 until total) {
                if (w in off || w in placed) continue
                val h = home[w] ?: continue
                val target = if (h >= p && c > 0) p + Math.floorMod((h - p).toLong() + eff, c.toLong()).toInt() else h
                val slot = positions[target].idx
                when {
                    slot == null -> resting.add(w)
                    slot in slots -> standby.add(w)
                    else -> slots[slot] = w
                }
                placed.add(w)
            }
        }
        for (w in 0 until total) if (w !in off && w !in placed) standby.add(w)
        return Placement(seq, slots, resting, standby, off, groupOfSlot)
    }

    fun snapshot(data: AppData, now: LocalDateTime): Snapshot {
        val sched = schedule(data.rows, now)
        val locked = data.master.off
        val auto = autoOffset(data, sched.workDate)
        val manual = manualOffset(data.dayRot, sched.workDate)
        // 전체 기능 OFF 동안에는 시간이 지나도 고정한 step 그대로 둔다.
        val step = if (!locked && data.meta.autoSync) {
            (sched.step + auto + manual).coerceAtLeast(0)
        } else data.meta.step.coerceAtLeast(0)
        return Snapshot(sched, auto, manual, step, place(data, step))
    }

    /** ◀ / ▶. 연동 중에는 연동을 끄지 않고 당일 오프셋만 바꾼다. */
    fun nudge(data: AppData, now: LocalDateTime, delta: Int): AppData {
        val meta = data.meta
        // 전체 기능 OFF 동안에는 고정된 step 만 손으로 옮기고 연동은 다시 켜지 않는다.
        if (data.master.off || !meta.autoSync) {
            return data.copy(meta = meta.copy(step = (meta.step + delta).coerceAtLeast(0)))
        }
        val s = snapshot(data, now)
        // step 0 아래로는 쌓지 않는다.
        if (delta < 0 && s.sched.step + s.autoOffset + s.manualOffset <= 0) return data
        return data.copy(
            dayRot = data.dayRot.copy(manualDate = s.sched.workDate.toString(), manualOffset = s.manualOffset + delta),
        )
    }

    /** 연동 ↔ 수동 전환. 수동으로 바꿀 때 지금 step 에서 이어간다. 전체 기능 OFF 동안에는 바뀌지 않는다. */
    fun toggleSync(data: AppData, now: LocalDateTime): AppData {
        if (data.master.off) return data
        val meta = data.meta
        return if (meta.autoSync) data.copy(meta = meta.copy(autoSync = false, step = snapshot(data, now).step))
        else data.copy(meta = meta.copy(autoSync = true))
    }

    /** 교대 알람·일자 이동·시간 연동을 한 번에 끄고, 다시 누르면 끄기 전 상태로 되돌린다. */
    fun toggleMaster(data: AppData, now: LocalDateTime): AppData {
        val master = data.master
        if (master.off) {
            return data.copy(
                alarmSettings = data.alarmSettings.copy(enabled = master.prevAlarm),
                dayRot = data.dayRot.copy(enabled = master.prevDayRot),
                meta = data.meta.copy(autoSync = master.prevAutoSync),
                master = master.copy(off = false),
            )
        }
        // 일자 이동을 끄기 전의 step 을 고정해야 보드 숫자가 튀지 않는다.
        val step = if (data.meta.autoSync) snapshot(data, now).step else data.meta.step
        return data.copy(
            alarmSettings = data.alarmSettings.copy(enabled = false),
            dayRot = data.dayRot.copy(enabled = false),
            meta = data.meta.copy(autoSync = false, step = step),
            master = MasterSwitch(
                off = true,
                prevAlarm = data.alarmSettings.enabled,
                prevDayRot = data.dayRot.enabled,
                prevAutoSync = data.meta.autoSync,
            ),
        )
    }

    /** `현재` 버튼: 연동 복귀 + 수동 보정 초기화. 전체 기능 OFF 동안에는 바뀌지 않는다. */
    fun resetToNow(data: AppData): AppData {
        if (data.master.off) return data
        return data.copy(
            meta = data.meta.copy(autoSync = true),
            dayRot = data.dayRot.copy(manualDate = "", manualOffset = 0),
        )
    }

    /** 인원을 줄인 뒤 범위를 벗어난 칸은 화면에서 제외한다. */
    fun validBundles(bundles: List<Bundle>, total: Int): List<Bundle> = bundles.mapNotNull { b ->
        val slots = b.all.filter { it in 0 until total }
        if (slots.size >= 2) Bundle(slots.first(), slots.drop(1)) else null
    }

    fun bundleIndexOf(bundles: List<Bundle>, slot: Int): Int? =
        bundles.indexOfFirst { slot in it.all }.takeIf { it >= 0 }

    /** 묶음 표기: 자기 번호를 앞에 둔다 (2+9 ↔ 9+2). 묶음이 아니면 번호만 */
    fun slotTag(bundles: List<Bundle>, slot: Int): String {
        val b = bundleIndexOf(bundles, slot)?.let { bundles[it] } ?: return (slot + 1).toString()
        return (listOf(slot) + b.all.filter { it != slot }).joinToString("+") { (it + 1).toString() }
    }

    /** 새 묶음을 추가한다. 선택한 칸은 기존 묶음에서 빠지고, 1칸만 남은 묶음은 해제된다. */
    fun addBundle(bundles: List<Bundle>, selected: List<Int>): List<Bundle> {
        val sel = selected.distinct()
        if (sel.size < 2) return bundles
        val kept = bundles.mapNotNull { b ->
            val rest = b.all.filter { it !in sel }
            if (rest.size >= 2) Bundle(rest.first(), rest.drop(1)) else null
        }
        return kept + Bundle(sel.first(), sel.drop(1))
    }

    fun logStart(data: AppData, now: LocalDateTime): AppData {
        val s = snapshot(data, now)
        val first = s.placement.slotToWorker.entries.firstOrNull()
        val summary = if (first == null) "배정 없음"
        else "첫 시작 ${first.key + 1}번 → ${data.worker(first.value).name}"
        val date = s.sched.workDate.toString()
        val log = StartLog(date, formatTime(now.hour, now.minute), summary)
        return data.copy(logs = (listOf(log) + data.logs.filter { it.date != date }).take(MAX_LOGS))
    }

    /** 시작 시각순 정렬. 가장 긴 빈 시간 다음 구간을 첫 구간으로 삼아 야간 근무 순서를 지킨다. */
    fun sortRows(rows: List<ScheduleRow>): List<ScheduleRow> {
        val sorted = rows.sortedBy { parseMinutes(it.start) ?: 0 }
        if (sorted.size < 2) return sorted
        fun gapBefore(i: Int): Int {
            val prev = sorted[(i + sorted.size - 1) % sorted.size]
            val ps = parseMinutes(prev.start) ?: 0
            var pe = parseMinutes(prev.end) ?: 0
            if (pe <= ps) pe += DAY
            var s = parseMinutes(sorted[i].start) ?: 0
            if (i == 0) s += DAY
            return s - pe
        }
        var best = 0
        for (i in 1 until sorted.size) if (gapBefore(i) > gapBefore(best)) best = i
        return sorted.drop(best) + sorted.take(best)
    }
}
