package io.github.rotationboard.core

import java.time.LocalDateTime

/** 위젯 한 칸 */
data class WidgetCell(
    val number: Int,
    val name: String,
    /** 강조 작업자가 있는 칸이면 순번 또는 ★, 아니면 빈 문자열 */
    val marker: String,
    /** 묶음 표기(2+9). 묶음이 아니면 빈 문자열 */
    val tag: String,
    val bundle: Int?,
    /** OFF·제외·빈자리처럼 흐리게 보일 칸 */
    val dim: Boolean,
)

data class WidgetZone(
    val title: String,
    val count: Int,
    val cells: List<WidgetCell>,
    /** 다 보여 주지 못한 칸 수 */
    val hidden: Int,
)

data class WidgetBoard(
    val marker: String,
    val name: String,
    val summary: String,
    val zones: List<WidgetZone>,
)

/** 1줄 미니 위젯 */
data class WidgetMini(
    /** 내 자리 번호(1부터). 자리가 없으면 0 */
    val number: Int,
    val isRh: Boolean,
    val marker: String,
    val name: String,
    val time: String,
    /** SlotCard 오른쪽 배지: 묶음 태그, 지정 순서 그룹 */
    val badge: String,
    val bundle: Int?,
    /** 자리가 없는 이유(쉼·OFF·대기). 자리가 있으면 빈 문자열 */
    val status: String = "",
)

/** 홈 화면 위젯에 보여 줄 문자열과 행을 만든다. */
object WidgetModel {
    const val MAX_ROWS = 12

    fun marker(sched: SchedState): String =
        if (sched.phase == Phase.WORK && sched.workOrder > 0) sched.workOrder.toString() else "★"

    fun build(data: AppData, now: LocalDateTime): WidgetBoard {
        val snap = RotationEngine.snapshot(data, now)
        val meta = data.meta
        if (meta.total == 0) return WidgetBoard("", "인원 미설정", "앱에서 인원을 설정해 주세요", emptyList())

        val place = snap.placement
        val bundles = RotationEngine.validBundles(data.bundles, meta.total)
        val me = meta.myWorkerId.coerceIn(0, meta.total - 1)
        val mark = marker(snap.sched)

        val slot = place.slotOf(me)
        val position = when {
            slot != null -> RotationEngine.slotTag(bundles, slot).let { if ('+' in it) it else "${it}번" }
            me in place.resting -> "쉼"
            me in place.off -> "OFF"
            else -> "순환 대기"
        }

        fun zone(title: String, slots: IntRange): WidgetZone {
            val all = slots.toList()
            val shown = if (all.size > MAX_ROWS) all.take(MAX_ROWS - 1) else all
            val cells = shown.map { s ->
                val worker = place.slotToWorker[s]
                val off = s in data.offSlots
                val excluded = s !in place.sequence.usedSlots
                WidgetCell(
                    number = s + 1,
                    name = when {
                        worker != null -> data.worker(worker).name
                        off -> "작업 OFF"
                        excluded -> "순환 제외"
                        else -> "(빈자리)"
                    },
                    marker = if (worker == me) mark else "",
                    tag = if (RotationEngine.bundleIndexOf(bundles, s) != null) RotationEngine.slotTag(bundles, s) else "",
                    bundle = RotationEngine.bundleIndexOf(bundles, s),
                    dim = off || excluded || worker == null,
                )
            }
            return WidgetZone(title, all.size, cells, all.size - shown.size)
        }

        return WidgetBoard(
            marker = mark,
            name = data.worker(me).name,
            summary = "$position · ${timeText(data.rows, snap.sched, now)}",
            zones = listOf(
                zone(meta.rhName, 0 until meta.rhCount),
                zone(meta.lhName, meta.rhCount until meta.total),
            ),
        )
    }

    /** 순환 보드의 내 자리 칸과 시간 */
    fun mini(data: AppData, now: LocalDateTime): WidgetMini {
        val meta = data.meta
        if (meta.total == 0) return WidgetMini(0, false, "", "인원 미설정", "앱에서 인원을 설정해 주세요", "", null)

        val snap = RotationEngine.snapshot(data, now)
        val place = snap.placement
        val bundles = RotationEngine.validBundles(data.bundles, meta.total)
        val me = meta.myWorkerId.coerceIn(0, meta.total - 1)
        val slot = place.slotOf(me)
        val bundle = slot?.let { RotationEngine.bundleIndexOf(bundles, it) }
        val badge = if (slot == null) "" else listOfNotNull(
            bundle?.let { RotationEngine.slotTag(bundles, slot) },
            place.groupOfSlot[slot]?.takeIf { place.sequence.groups.size > 1 }?.let { "지정 ${it + 1}" },
        ).joinToString(" · ")
        return WidgetMini(
            number = slot?.plus(1) ?: 0,
            isRh = slot != null && slot < meta.rhCount,
            marker = marker(snap.sched),
            name = data.worker(me).name,
            time = timeText(data.rows, snap.sched, now),
            badge = badge,
            bundle = bundle,
            status = when {
                slot != null -> ""
                me in place.resting -> "쉼"
                me in place.off -> "OFF"
                else -> "대기"
            },
        )
    }

    private fun timeText(rows: List<ScheduleRow>, sched: SchedState, now: LocalDateTime): String {
        val inRow = RotationEngine.rowSpans(rows, sched.workDate).any { !now.isBefore(it.first) && now.isBefore(it.second) }
        val row = rows.getOrNull(sched.rowIndex)
        return when {
            sched.phase == Phase.EMPTY -> sched.text
            sched.phase == Phase.BEFORE -> "${sched.nextStart} 시작"
            sched.phase == Phase.AFTER -> "작업 종료"
            inRow && row != null -> "${row.start}~${row.end}"
            else -> "${sched.nextStart} 재개"
        }
    }
}
