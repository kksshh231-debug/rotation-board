package io.github.rotationboard.core

import java.time.LocalDate
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AlarmPlannerTest {
    private val monday = LocalDate.of(2026, 1, 5)
    private val friday = monday.plusDays(4)

    private fun at(time: String, date: LocalDate = monday): LocalDateTime {
        val m = parseMinutes(time)!!
        return date.atTime(m / 60, m % 60)
    }

    private fun row(start: String, end: String) = ScheduleRow(id = "$start-$end", start = start, end = end)

    private fun data(vararg rows: ScheduleRow, lead: Int = 0) = AppData(
        meta = Meta(rhCount = 3, lhCount = 3),
        rows = rows.toList(),
        dayRot = DayRot(baseDate = monday.toString(), days = listOf(1, 2, 3, 4, 5)),
        alarmSettings = AlarmSettings(enabled = true, leadMinutes = lead),
    )

    private fun trigger(d: AppData, after: LocalDateTime) = AlarmPlanner.next(d, after)?.triggerAt

    @Test fun disabledOrEmptyHasNoAlarm() {
        val d = data(row("08:00", "09:00"))
        assertNull(AlarmPlanner.next(d.copy(alarmSettings = AlarmSettings()), at("07:00")))
        assertNull(AlarmPlanner.next(data(), at("07:00")))
    }

    @Test fun nextStartIsStrictlyAfterNow() {
        val d = data(row("08:00", "09:00"), row("09:00", "10:00"))
        assertEquals(at("08:00"), trigger(d, at("07:00")))
        assertEquals(at("09:00"), trigger(d, at("08:00")))
        assertEquals(at("08:00", monday.plusDays(1)), trigger(d, at("09:00")))
    }

    @Test fun leadMinutesAreSubtracted() {
        val d = data(row("08:00", "09:00"), lead = 10)
        assertEquals(at("07:50"), trigger(d, at("07:00")))
        assertEquals(at("07:50", monday.plusDays(1)), trigger(d, at("07:50")))
    }

    @Test fun skipsRowsThatShouldNotRing() {
        val d = data(
            row("08:00", "09:00").copy(alarm = false),
            row("09:00", "10:00").copy(enabled = false),
            row("10:00", "11:00").copy(paused = true),
            row("11:00", "12:00"),
        )
        assertEquals(at("11:00"), trigger(d, at("07:00")))
    }

    @Test fun skipsNonOperatingDays() {
        val d = data(row("08:00", "09:00"))
        assertEquals(at("08:00", monday.plusDays(7)), trigger(d, at("09:00", friday)))
        val always = d.copy(dayRot = d.dayRot.copy(enabled = false))
        assertEquals(at("08:00", friday.plusDays(1)), trigger(always, at("09:00", friday)))
    }

    @Test fun overnightShiftKeepsWorkDate() {
        val d = data(row("23:00", "00:00"), row("00:30", "01:30"))
        val saturday = friday.plusDays(1)
        // 금요일 근무의 새벽 구간은 토요일에 울린다.
        assertEquals(at("00:30", saturday), trigger(d, at("23:30", friday)))
        assertEquals(at("23:00", monday.plusDays(7)), trigger(d, at("00:30", saturday)))
    }

    @Test fun leadCanCrossIntoPreviousDay() {
        val d = data(row("00:05", "01:00"), lead = 10)
        assertEquals(at("23:55"), trigger(d, at("12:00")))
    }

    @Test fun findsLongCycleRows() {
        val d = data(row("08:00", "09:00").copy(override = true, weeks = 8, startDate = monday.toString(), days = listOf(1)))
        assertEquals(at("08:00", monday.plusWeeks(8)), trigger(d, at("08:00")))
    }

    @Test fun masterOffHasNoAlarmEvenIfAlarmSettingIsOn() {
        val d = data(row("08:00", "09:00"))
        val off = RotationEngine.toggleMaster(d, at("07:00"))
        assertTrue(off.master.off)
        assertFalse(off.alarmSettings.enabled)
        // 다른 경로로 알람 설정을 다시 켜도 전체 기능 OFF 동안에는 울리지 않는다.
        val alarmBackOn = off.copy(alarmSettings = off.alarmSettings.copy(enabled = true))
        assertNull(AlarmPlanner.next(alarmBackOn, at("07:00")))
        // 전체 ON 으로 돌리면 이전 알람 설정이 복구된다.
        assertEquals(at("08:00"), trigger(RotationEngine.toggleMaster(off, at("07:00")), at("07:00")))
    }

    @Test fun messageShowsNextPositionBundleAndLabel() {
        val d = data(row("08:00", "09:00"), row("09:00", "10:00").copy(label = "오전"))
            .copy(bundles = listOf(Bundle(1, listOf(4))))
        val next = AlarmPlanner.next(d, at("08:30"))!!
        assertEquals("09:00 · 2+5 이동 · 오전", AlarmPlanner.message(d, next))
        val lunch = next.copy(row = next.row.copy(kind = "점심", label = ""))
        assertEquals("09:00 · 점심 시작", AlarmPlanner.message(d, lunch))
    }
}
