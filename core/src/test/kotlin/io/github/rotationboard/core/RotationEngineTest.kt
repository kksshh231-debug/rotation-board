package io.github.rotationboard.core

import java.time.LocalDate
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RotationEngineTest {
    private val monday = LocalDate.of(2026, 1, 5)

    private fun at(time: String, date: LocalDate = monday): LocalDateTime {
        val m = parseMinutes(time)!!
        return date.atTime(m / 60, m % 60)
    }

    private fun row(start: String, end: String, rot: Boolean = true, kind: String = "작업") =
        ScheduleRow(id = "$start-$end", start = start, end = end, rot = rot, kind = kind)

    private fun hours(n: Int) = (0 until n).map { row(formatTime(8 + it, 0), formatTime(9 + it, 0)) }

    private fun data(rh: Int, lh: Int, rows: List<ScheduleRow> = emptyList()) =
        AppData(meta = Meta(rhCount = rh, lhCount = lh), rows = rows)

    @Test fun rhoLoopSplitsPrefixAndCycle() {
        val g = RotationEngine.parseSequence("2,3,4,5,6,9,10,11,3", 11)
        assertEquals(listOf("2"), g.prefix.map { it.label })
        assertEquals(listOf("3", "4", "5", "6", "9", "10", "11"), g.cycle.map { it.label })
    }

    @Test fun rhoLoopMovesByOneForEightSteps() {
        val d = data(6, 5).copy(meta = Meta(6, 5, customEnabled = true, customGroups = listOf("2,3,4,5,6,9,10,11,3", "1,7,8")))
        val cycle = listOf(2, 3, 4, 5, 8, 9, 10)
        for (step in 0..8) {
            val p = RotationEngine.place(d, step)
            assertEquals("step $step", cycle[step % 7], p.slotOf(2))
            assertEquals("prefix 작업자는 고정", 1, p.slotOf(1))
            assertEquals("그룹 B는 독립 순환", listOf(0, 6, 7)[step % 3], p.slotOf(0))
            assertEquals(11, p.slotToWorker.size)
        }
    }

    @Test fun eightRowsGiveEightIncrements() {
        val rows = hours(8)
        for (i in 0 until 8) {
            assertEquals(i, RotationEngine.schedule(rows, at(formatTime(8 + i, 30))).step)
            assertEquals(i + 1, RotationEngine.schedule(rows, at(formatTime(9 + i, 0))).step)
        }
    }

    @Test fun firstRowCountsDuringTheFollowingGap() {
        val rows = listOf(row("08:00", "09:00"), row("09:10", "10:00"))
        val gap = RotationEngine.schedule(rows, at("09:05"))
        assertEquals(Phase.BREAK, gap.phase)
        assertEquals(1, gap.step)
    }

    @Test fun nonRotatingRowDoesNotCount() {
        val rows = listOf(row("08:00", "09:00"), row("09:00", "10:00", rot = false, kind = "휴식"), row("10:00", "11:00"))
        assertEquals(1, RotationEngine.schedule(rows, at("10:30")).step)
    }

    @Test fun beforeStartAndAfterEnd() {
        val rows = hours(2)
        assertEquals(Phase.BEFORE, RotationEngine.schedule(rows, at("07:59")).phase)
        val after = RotationEngine.schedule(rows, at("12:00"))
        assertEquals(Phase.AFTER, after.phase)
        assertEquals(2, after.step)
    }

    @Test fun rowCrossingMidnight() {
        val rows = listOf(row("22:50", "23:40"), row("23:40", "00:30"))
        val tuesday = monday.plusDays(1)
        val before = RotationEngine.schedule(rows, at("23:59"))
        val after = RotationEngine.schedule(rows, at("00:10", tuesday))
        assertEquals(1, before.step)
        assertEquals(1, after.step)
        assertEquals(1, after.rowIndex)
        assertEquals(monday, after.workDate)
        assertEquals(2, RotationEngine.schedule(rows, at("00:30", tuesday)).step)
        assertEquals(Phase.BEFORE, RotationEngine.schedule(rows, at("00:31", tuesday)).phase)
    }

    @Test fun rowStartingAfterMidnightStaysInSameShift() {
        val rows = listOf(row("23:00", "23:50"), row("00:00", "01:00"))
        val s = RotationEngine.schedule(rows, at("00:30", monday.plusDays(1)))
        assertEquals(1, s.step)
        assertEquals(1, s.rowIndex)
    }

    @Test fun midnightDoesNotAddDayOffsetMidShift() {
        val d = data(2, 2, listOf(row("22:00", "06:00"))).copy(dayRot = DayRot(baseDate = monday.toString()))
        assertEquals(0, RotationEngine.snapshot(d, at("23:59")).step)
        assertEquals(0, RotationEngine.snapshot(d, at("00:01", monday.plusDays(1))).step)
    }

    @Test fun fridayNightRowStillActiveOnSaturdayMorning() {
        val friday = monday.plusDays(4)
        val rows = listOf(row("22:00", "06:00").copy(override = true, days = listOf(1, 2, 3, 4, 5)))
        assertEquals(Phase.WORK, RotationEngine.schedule(rows, at("02:00", friday.plusDays(1))).phase)
    }

    @Test fun biweeklyAndWeekdayOverride() {
        val r = row("08:00", "09:00").copy(override = true, weeks = 2, startDate = monday.toString(), days = listOf(1, 3))
        assertTrue(RotationEngine.isRowActiveToday(r, monday))
        assertTrue(RotationEngine.isRowActiveToday(r, monday.plusDays(2)))
        assertFalse(RotationEngine.isRowActiveToday(r, monday.plusDays(1)))
        assertFalse(RotationEngine.isRowActiveToday(r, monday.plusDays(7)))
        assertTrue(RotationEngine.isRowActiveToday(r, monday.plusDays(14)))
        assertFalse(RotationEngine.isRowActiveToday(r, monday.minusDays(7)))
        assertTrue("override 가 꺼지면 무시", RotationEngine.isRowActiveToday(r.copy(override = false), monday.plusDays(7)))
    }

    @Test fun disabledAndPaused() {
        val r = row("08:00", "09:00")
        assertFalse(RotationEngine.isRowActiveToday(r.copy(enabled = false), monday))
        assertFalse(RotationEngine.isRowActiveToday(r.copy(paused = true), monday))
        val until = r.copy(paused = true, pauseUntil = monday.toString())
        assertFalse(RotationEngine.isRowActiveToday(until, monday))
        assertTrue(RotationEngine.isRowActiveToday(until, monday.plusDays(1)))
    }

    @Test fun dayRotSkipsHolidays() {
        val rot = DayRot(baseDate = monday.toString(), days = listOf(1, 2, 3, 4, 5))
        assertEquals(4, RotationEngine.autoOffset(rot, monday.plusDays(4)))
        assertEquals(4, RotationEngine.autoOffset(rot, monday.plusDays(6)))
        assertEquals(5, RotationEngine.autoOffset(rot, monday.plusDays(7)))
        assertEquals(-1, RotationEngine.autoOffset(rot, monday.minusDays(3)))
        assertEquals(0, RotationEngine.autoOffset(rot.copy(enabled = false), monday.plusDays(7)))
    }

    @Test fun manualOffsetKeepsAutoSyncAndExpiresNextDay() {
        var d = data(3, 3, hours(3)).copy(dayRot = DayRot(baseDate = monday.toString()))
        val now = at("08:30")
        d = RotationEngine.nudge(d, now, 1)
        d = RotationEngine.nudge(d, now, 1)
        assertTrue(d.meta.autoSync)
        assertEquals(2, RotationEngine.snapshot(d, now).step)
        assertEquals("시간이 지나도 보정 유지", 3, RotationEngine.snapshot(d, at("09:30")).step)
        assertEquals("다음 날은 일자 +1 만", 1, RotationEngine.snapshot(d, at("08:30", monday.plusDays(1))).step)
        assertEquals(0, RotationEngine.snapshot(RotationEngine.resetToNow(d), now).step)
    }

    @Test fun manualOffsetDoesNotAccumulateBelowZero() {
        var d = data(3, 3, hours(3))
        val now = at("08:30")
        repeat(3) { d = RotationEngine.nudge(d, now, -1) }
        d = RotationEngine.nudge(d, now, 1)
        assertEquals(1, RotationEngine.snapshot(d, now).step)
    }

    @Test fun manualModeUsesStoredStep() {
        var d = RotationEngine.toggleSync(data(3, 3, hours(3)), at("09:30"))
        assertFalse(d.meta.autoSync)
        assertEquals(1, RotationEngine.snapshot(d, at("10:30")).step)
        d = RotationEngine.nudge(d, at("10:30"), 1)
        assertEquals(2, d.meta.step)
    }

    @Test fun bundlesKeepAllSlotsAndWorkers() {
        val d = data(6, 5).copy(bundles = listOf(Bundle(1, listOf(8)), Bundle(2, listOf(5))))
        for (step in 0..12) {
            val p = RotationEngine.place(d, step)
            assertEquals(11, p.slotToWorker.size)
            assertEquals(11, p.slotToWorker.values.toSet().size)
            assertTrue(p.standby.isEmpty())
        }
        assertEquals("2+9", RotationEngine.slotTag(d.bundles, 1))
        assertEquals("9+2", RotationEngine.slotTag(d.bundles, 8))
        assertEquals("6+3", RotationEngine.slotTag(d.bundles, 5))
        assertEquals("1", RotationEngine.slotTag(d.bundles, 0))
    }

    @Test fun addBundleRemovesSelectedSlotsFromOldOnes() {
        val old = listOf(Bundle(0, listOf(1, 2)), Bundle(3, listOf(4)))
        assertEquals(
            listOf(Bundle(1, listOf(2)), Bundle(0, listOf(3))),
            RotationEngine.addBundle(old, listOf(0, 3)),
        )
    }

    @Test fun offSlotAndOffWorkerLeaveRotation() {
        val d = data(3, 2).copy(offSlots = setOf(1), workers = mapOf(3 to Worker("x", on = false)))
        val p = RotationEngine.place(d, 1)
        assertEquals(listOf(1, 3), p.off)
        assertFalse(1 in p.sequence.usedSlots)
        assertEquals(setOf(0, 2, 4), p.slotToWorker.values.toSet() + p.standby)
    }

    @Test fun restTokenMovesWorkerToResting() {
        val d = data(2, 0).copy(meta = Meta(2, 0, customEnabled = true, customGroups = listOf("1,2,쉼")))
        assertEquals(listOf(1), RotationEngine.place(d, 1).resting)
    }

    @Test fun defaultPatterns() {
        fun order(p: Pattern) = RotationEngine.defaultOrder(Meta(rhCount = 3, lhCount = 2, pattern = p))
        assertEquals(listOf(0, 1, 2, 3, 4), order(Pattern.CROSS_DOWN))
        assertEquals(listOf(2, 1, 0, 3, 4), order(Pattern.CW))
        assertEquals(listOf(0, 1, 2, 4, 3), order(Pattern.CCW))
        assertEquals(listOf(2, 1, 0, 4, 3), order(Pattern.CROSS_UP))
    }

    @Test fun sortKeepsNightShiftOrder() {
        val rows = listOf(row("00:00", "02:00"), row("22:00", "23:50"), row("02:10", "06:00"))
        assertEquals(listOf("22:00", "00:00", "02:10"), RotationEngine.sortRows(rows).map { it.start })
        val day = listOf(row("13:00", "14:00"), row("08:00", "09:00"))
        assertEquals(listOf("08:00", "13:00"), RotationEngine.sortRows(day).map { it.start })
    }

    @Test fun emptyDataDoesNotCrash() {
        val s = RotationEngine.snapshot(AppData(), at("12:00"))
        assertEquals(Phase.EMPTY, s.sched.phase)
        assertTrue(s.placement.slotToWorker.isEmpty())
    }

    private fun custom(off: Set<Int>, vararg groups: String) =
        data(5, 0).copy(meta = Meta(5, 0, customEnabled = true, customGroups = groups.toList()), offSlots = off)

    @Test fun offSlotInCustomCycleLeavesNoGap() {
        val d = custom(setOf(2), "1,2,3,4,5")
        for (step in 0..7) {
            val p = RotationEngine.place(d, step)
            assertEquals("step $step", setOf(0, 1, 3, 4), p.slotToWorker.keys)
            assertEquals(listOf(0, 1, 3, 4)[step % 4], p.slotOf(0))
            assertTrue(p.standby.isEmpty())
            assertEquals(listOf(2), p.off)
        }
    }

    @Test fun offSlotInCustomPrefixIsRemoved() {
        val d = custom(setOf(0), "1,2,3,4,5,3")
        assertEquals(listOf("2"), RotationEngine.resolveSequence(d).groups.single().prefix.map { it.label })
        for (step in 0..4) {
            val p = RotationEngine.place(d, step)
            assertEquals(setOf(1, 2, 3, 4), p.slotToWorker.keys)
            assertEquals(1, p.slotOf(1))
            assertEquals(listOf(2, 3, 4)[step % 3], p.slotOf(2))
        }
    }

    @Test fun restTokenStaysWhenSlotsAreOff() {
        val d = custom(setOf(1), "1,2,3,쉼")
        assertEquals(listOf("1", "3", "쉼"), RotationEngine.resolveSequence(d).groups.single().cycle.map { it.label })
        val p = RotationEngine.place(d, 1)
        assertEquals(2, p.slotOf(0))
        assertEquals(listOf(2), p.resting)
    }

    @Test fun workOrderCountsOnlyWorkRows() {
        val rows = listOf(
            row("08:00", "09:00"),
            row("09:00", "09:10", rot = false, kind = "휴식"),
            row("09:10", "10:00"),
            row("10:00", "11:00", rot = false, kind = "점심"),
            row("11:10", "12:00"),
        )
        fun order(time: String) = RotationEngine.schedule(rows, at(time)).workOrder
        assertEquals(1, order("08:30"))
        assertEquals(2, order("09:30"))
        assertEquals(3, order("11:30"))
        listOf("07:00", "09:05", "10:30", "11:05", "13:00").forEach { assertEquals(it, 0, order(it)) }
    }

    @Test fun masterSwitchRestoresMixedStates() {
        val flags = listOf(true, false)
        for (alarm in flags) for (dayRot in flags) for (sync in flags) {
            val d = data(3, 2, hours(4)).copy(
                meta = Meta(rhCount = 3, lhCount = 2, autoSync = sync, step = 7),
                dayRot = DayRot(enabled = dayRot, baseDate = monday.toString()),
                alarmSettings = AlarmSettings(enabled = alarm),
            )
            val off = RotationEngine.toggleMaster(d, at("10:30"))
            assertTrue(off.master.off)
            assertFalse(off.alarmSettings.enabled)
            assertFalse(off.dayRot.enabled)
            assertFalse(off.meta.autoSync)
            val on = RotationEngine.toggleMaster(off, at("11:30"))
            assertFalse(on.master.off)
            assertEquals(alarm, on.alarmSettings.enabled)
            assertEquals(dayRot, on.dayRot.enabled)
            assertEquals(sync, on.meta.autoSync)
        }
    }

    @Test fun masterOffKeepsTheBoardInPlace() {
        // 일자 이동 3일치와 당일 보정이 더해진 상태에서 끈다.
        val date = monday.plusDays(3)
        val d = data(3, 2, hours(4)).copy(
            dayRot = DayRot(baseDate = monday.toString(), manualDate = date.toString(), manualOffset = 1),
        )
        val now = at("10:30", date)
        val before = RotationEngine.snapshot(d, now)
        val after = RotationEngine.snapshot(RotationEngine.toggleMaster(d, now), now)
        assertEquals(6, before.step)
        assertEquals(before.step, after.step)
        assertEquals(before.placement.slotToWorker, after.placement.slotToWorker)
        // 꺼 둔 동안에는 시간이 지나도 그대로다.
        assertEquals(6, RotationEngine.snapshot(RotationEngine.toggleMaster(d, now), at("12:30", date)).step)
    }

    @Test fun masterOffBlocksSyncAndReset() {
        val date = monday.plusDays(2)
        val d = data(3, 2, hours(4)).copy(
            dayRot = DayRot(baseDate = monday.toString(), manualDate = date.toString(), manualOffset = 1),
        )
        val off = RotationEngine.toggleMaster(d, at("10:30", date))
        assertTrue(off.master.off)
        assertFalse(off.meta.autoSync)
        assertEquals("연동 버튼 무시", off, RotationEngine.toggleSync(off, at("11:30", date)))
        assertEquals("현재 버튼 무시", off, RotationEngine.resetToNow(off))
        assertFalse(off.meta.autoSync)
        assertEquals(1, off.dayRot.manualOffset)
    }

    @Test fun masterOffStopsAutoOffsetEvenIfDayRotIsOn() {
        val date = monday.plusDays(3)
        val d = data(3, 2, hours(4)).copy(dayRot = DayRot(enabled = true, baseDate = monday.toString()))
        assertEquals(3, RotationEngine.autoOffset(d, date))
        val off = RotationEngine.toggleMaster(d, at("10:30", date))
        assertFalse(off.dayRot.enabled)
        // 다른 경로로 일자 이동을 다시 켜도 전체 기능 OFF 동안에는 움직이지 않는다.
        val dayRotBackOn = off.copy(dayRot = off.dayRot.copy(enabled = true))
        assertEquals(0, RotationEngine.autoOffset(dayRotBackOn, date))
        val snap = RotationEngine.snapshot(dayRotBackOn, at("11:30", date))
        assertEquals(0, snap.autoOffset)
        assertEquals(off.meta.step, snap.step)
        assertEquals("시간이 지나도 고정", off.meta.step, RotationEngine.snapshot(dayRotBackOn, at("12:30", date)).step)
    }

    @Test fun nudgeWhileMasterOffOnlyMovesPinnedStep() {
        val date = monday.plusDays(2)
        val d = data(3, 2, hours(4)).copy(dayRot = DayRot(baseDate = monday.toString()))
        val off = RotationEngine.toggleMaster(d, at("10:30", date))
        val pinned = off.meta.step
        val moved = RotationEngine.nudge(off, at("10:30", date), 1)
        assertTrue(moved.master.off)
        assertFalse(moved.meta.autoSync)
        assertEquals(pinned + 1, moved.meta.step)
        assertEquals(pinned + 1, RotationEngine.snapshot(moved, at("12:30", date)).step)
    }

    @Test fun masterOnRestoresLiveStep() {
        val date = monday.plusDays(2)
        val d = data(3, 2, hours(4)).copy(dayRot = DayRot(baseDate = monday.toString()))
        val off = RotationEngine.toggleMaster(d, at("09:30", date))
        val frozen = RotationEngine.snapshot(off, at("09:30", date)).step
        assertEquals(frozen, RotationEngine.snapshot(off, at("11:30", date)).step)
        val on = RotationEngine.toggleMaster(off, at("11:30", date))
        assertFalse(on.master.off)
        assertEquals(
            RotationEngine.snapshot(d, at("11:30", date)).step,
            RotationEngine.snapshot(on, at("11:30", date)).step,
        )
        assertTrue(frozen < RotationEngine.snapshot(on, at("11:30", date)).step)
    }
}
