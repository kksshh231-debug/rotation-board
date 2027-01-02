package io.github.rotationboard.core

import java.time.LocalDateTime

data class PlannedAlarm(
    /** 알림을 울릴 시각 (구간 시작 - 미리알림) */
    val triggerAt: LocalDateTime,
    val startAt: LocalDateTime,
    val row: ScheduleRow,
)

/** 다음 교대 알람 계산. 안드로이드에 의존하지 않는다. */
object AlarmPlanner {
    /** 8주 주기 구간까지 찾을 수 있는 범위 */
    private const val SEARCH_DAYS = 70L

    /** after 보다 뒤에 울릴 가장 이른 알람. 알람이 꺼져 있거나 전체 기능 OFF 거나 대상이 없으면 null */
    fun next(data: AppData, after: LocalDateTime): PlannedAlarm? {
        val settings = data.alarmSettings
        if (data.master.off || !settings.enabled) return null
        val lead = settings.leadMinutes.toLong()
        var best: PlannedAlarm? = null
        // 어제 시작한 야간 근무의 새벽 구간부터 본다.
        var date = after.toLocalDate().minusDays(1)
        val last = date.plusDays(SEARCH_DAYS)
        while (!date.isAfter(last)) {
            val found = best
            if (found != null && !date.atStartOfDay().minusMinutes(lead).isBefore(found.triggerAt)) break
            if (RotationEngine.isOperatingDay(data.dayRot, date)) {
                for ((row, startAt) in RotationEngine.rowStarts(data.rows, date)) {
                    if (!row.alarm) continue
                    val trigger = startAt.minusMinutes(lead)
                    if (trigger.isAfter(after) && (best == null || trigger.isBefore(best.triggerAt))) {
                        best = PlannedAlarm(trigger, startAt, row)
                    }
                }
            }
            date = date.plusDays(1)
        }
        return best
    }

    /** 예) `20:40 · 5번 이동 · 야간` — 구간이 시작될 때의 강조 작업자 위치 */
    fun message(data: AppData, alarm: PlannedAlarm): String {
        val row = alarm.row
        val parts = mutableListOf(row.start)
        val total = data.meta.total
        parts += when {
            row.kind != "작업" -> "${row.kind} 시작"
            total == 0 -> "구간 시작"
            else -> {
                val placement = RotationEngine.snapshot(data, alarm.startAt).placement
                val me = data.meta.myWorkerId.coerceIn(0, total - 1)
                val slot = placement.slotOf(me)
                when {
                    slot != null -> {
                        val tag = RotationEngine.slotTag(RotationEngine.validBundles(data.bundles, total), slot)
                        (if ('+' in tag) tag else "${tag}번") + " 이동"
                    }
                    me in placement.resting -> "쉼"
                    me in placement.off -> "OFF"
                    else -> "순환 대기"
                }
            }
        }
        if (row.label.isNotBlank()) parts += row.label
        return parts.joinToString(" · ")
    }
}
