package io.github.rotationboard.core

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class WidgetModelTest {
    private val monday = LocalDate.of(2026, 1, 5)
    private fun at(h: Int, m: Int) = monday.atTime(h, m)

    private val data = AppData(
        meta = Meta(rhCount = 3, lhCount = 2, myWorkerId = 1),
        rows = listOf(
            ScheduleRow("a", "08:00", "09:00"),
            ScheduleRow("b", "09:10", "10:00"),
        ),
    )

    @Test fun headerShowsOrderPositionAndTimeWhileWorking() {
        val board = WidgetModel.build(data, at(9, 30))
        assertEquals("2", board.marker)
        assertEquals("작업자 2", board.name)
        assertEquals("3번 · 09:10~10:00", board.summary)
    }

    @Test fun starOutsideWorkAndTimeTextFollowsPhase() {
        fun summary(h: Int, m: Int) = WidgetModel.build(data, at(h, m)).summary.substringAfter(" · ")
        assertEquals("08:00 시작", summary(7, 0))
        assertEquals("09:10 재개", summary(9, 5))
        assertEquals("작업 종료", summary(11, 0))
        assertEquals("★", WidgetModel.build(data, at(9, 5)).marker)
    }

    @Test fun zonesMarkMineAndBundles() {
        val board = WidgetModel.build(
            data.copy(bundles = listOf(Bundle(0, listOf(3))), offSlots = setOf(4)), at(8, 30),
        )
        val (rh, lh) = board.zones
        assertEquals(listOf("RH", "LH"), listOf(rh.title, lh.title))
        assertEquals(listOf(3, 2), listOf(rh.count, lh.count))
        assertEquals(listOf("1+4", "", ""), rh.cells.map { it.tag })
        assertEquals("4+1", lh.cells[0].tag)
        assertEquals(listOf("", "1", ""), rh.cells.map { it.marker })
        assertEquals("작업 OFF", lh.cells[1].name)
        assertEquals(true, lh.cells[1].dim)
    }

    @Test fun longZonesAreCutToTwelveRows() {
        val board = WidgetModel.build(data.copy(meta = Meta(rhCount = 12, lhCount = 15)), at(8, 30))
        assertEquals(12, board.zones[0].cells.size)
        assertEquals(0, board.zones[0].hidden)
        assertEquals(11, board.zones[1].cells.size)
        assertEquals(4, board.zones[1].hidden)
        assertEquals(emptyList<WidgetZone>(), WidgetModel.build(AppData(), at(8, 0)).zones)
    }

    @Test fun nextBoundaryIsTheNextStartEndOrMidnight() {
        assertEquals(at(8, 0), RotationEngine.nextBoundary(data.rows, at(7, 0)))
        assertEquals(at(9, 0), RotationEngine.nextBoundary(data.rows, at(8, 0)))
        assertEquals(at(9, 10), RotationEngine.nextBoundary(data.rows, at(9, 0)))
        assertEquals(monday.plusDays(1).atStartOfDay(), RotationEngine.nextBoundary(data.rows, at(10, 0)))
        val night = listOf(ScheduleRow("n", "22:00", "02:00"))
        assertEquals(at(2, 0), RotationEngine.nextBoundary(night, at(1, 0)))
    }

    @Test fun miniShowsMySlotNumberZoneAndTime() {
        assertEquals(WidgetMini(3, true, "2", "작업자 2", "09:10~10:00", "", null), WidgetModel.mini(data, at(9, 30)))
        val lh = WidgetModel.mini(data.copy(meta = data.meta.copy(myWorkerId = 3)), at(8, 30))
        assertEquals(4, lh.number)
        assertEquals(false, lh.isRh)
    }

    @Test fun miniTimeTextFollowsPhase() {
        fun time(h: Int, m: Int) = WidgetModel.mini(data, at(h, m)).time
        assertEquals("08:00 시작", time(7, 0))
        assertEquals("09:10 재개", time(9, 5))
        assertEquals("작업 종료", time(11, 0))
    }

    @Test fun miniBadgeCombinesBundleAndSequenceGroup() {
        val bundled = data.copy(bundles = listOf(Bundle(1, listOf(4))))
        val one = WidgetModel.mini(bundled, at(7, 0))
        assertEquals("2+5", one.badge)
        assertEquals(0, one.bundle)
        val groups = Meta(3, 2, customEnabled = true, customGroups = listOf("1,2", "3,4,5"), myWorkerId = 1)
        assertEquals("2+5 · 지정 1", WidgetModel.mini(bundled.copy(meta = groups), at(7, 0)).badge)
        assertEquals("지정 1", WidgetModel.mini(data.copy(meta = groups), at(7, 0)).badge)
    }

    @Test fun miniWithoutSlotShowsReasonInsteadOfNumber() {
        val off = data.copy(workers = mapOf(1 to Worker("가", on = false)))
        assertEquals(WidgetMini(0, false, "1", "가", "08:00~09:00", "", null, "OFF"), WidgetModel.mini(off, at(8, 30)))
        val empty = WidgetModel.mini(AppData(), at(8, 0))
        assertEquals(0, empty.number)
        assertEquals("인원 미설정", empty.name)
    }
}
