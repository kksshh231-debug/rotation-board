package io.github.rotationboard.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ImportTest {
    @Test fun parsesTimeFormats() {
        val d = TextImport.parse("08:00~09:00 오전\n9:00 - 10:00\n1000~1100\n12：00 ∼ 13：00 점심\n2026-01-05")
        assertEquals(listOf("08:00", "09:00", "10:00", "12:00"), d.times.map { it.start })
        assertEquals("오전", d.times[0].label)
        assertEquals("점심", d.times[3].kind)
        assertEquals(emptyList<String>(), d.bundles)
    }

    @Test fun parsesOrdersBundlesAndNames() {
        val d = TextImport.parse("2,3,4,5,6,9,10,11,3\n2→3→4\n묶음 2+9, 3+6\n1. 가나다\n2 라마바 3 사아자")
        assertEquals(listOf("2,3,4,5,6,9,10,11,3", "2→3→4"), d.orders)
        assertEquals(listOf("2+9", "3+6"), d.bundles)
        assertEquals(listOf("가나다", "라마바", "사아자"), d.names.map { it.name })
        assertEquals(listOf("1", "2", "3"), d.names.map { it.number })
    }

    @Test fun slashBundle() {
        assertEquals(listOf("2+9"), TextImport.parse("2/9").bundles)
        assertEquals(listOf(1, 8), TextImport.bundleSlots("2+9", 11))
        assertNull(TextImport.bundleSlots("2+19", 11))
        assertNull(TextImport.bundleSlots("2", 11))
    }

    @Test fun joinsTableCellsByRow() {
        val lines = listOf(
            OcrLine("가나다", 100, 2, 20), OcrLine("1", 0, 0, 20),
            OcrLine("2", 0, 40, 60), OcrLine("라마바", 100, 41, 61),
        )
        assertEquals("1 가나다\n2 라마바", TextImport.joinOcrLines(lines))
    }

    @Test fun v3RoundTrip() {
        val data = AppData(
            meta = Meta(rhCount = 3, lhCount = 2, customEnabled = true, customGroups = listOf("1,2,3,1"), myWorkerId = 2),
            offSlots = setOf(1),
            bundles = listOf(Bundle(0, listOf(3))),
            rows = listOf(ScheduleRow("a", "08:00", "09:00", override = true, weeks = 2, days = listOf(1), label = "오전")),
            dayRot = DayRot(baseDate = "2026-01-05", manualDate = "2026-01-06", manualOffset = -1),
            workers = mapOf(0 to Worker("가나다"), 4 to Worker("라마바", on = false)),
            logs = listOf(StartLog("2026-01-05", "08:00", "첫 시작")),
        )
        assertEquals(data, V3Codec.import(V3Codec.export(data), AppData()))
        val ui = data.copy(foldSequence = true, openRows = setOf("a"), foldDayRot = false)
        assertEquals(ui, V3Codec.decodeState(V3Codec.encodeState(ui)))
    }

    @Test fun importsLocalStorageDumpWithStringValues() {
        val dump = """{"v3_meta":"{\"rhCount\":2,\"lhCount\":1,\"customRaw\":\"1,2\",\"myWorkerId\":\"1\"}",
            "v3_w_1":"{\"id\":\"1\",\"name\":\"가나다\",\"on\":false}","v3_off_slots":"[0]"}"""
        val d = V3Codec.import(dump, AppData())
        assertEquals(3, d.meta.total)
        assertEquals(listOf("1,2"), d.meta.customGroups)
        assertEquals(Worker("가나다", false), d.worker(1))
        assertEquals(setOf(0), d.offSlots)
    }

    @Test fun importsHtmlScheduleExportAndKeepsOtherData() {
        val current = AppData(meta = Meta(rhCount = 4))
        val d = V3Codec.import("""{"version":3,"rows":[{"id":"x","start":"08:00","end":"09:00","rot":false}]}""", current)
        assertEquals(4, d.meta.rhCount)
        assertEquals(false, d.rows.single().rot)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsUnknownJson() {
        V3Codec.import("""{"hello":1}""", AppData())
    }

    @Test fun appliesOnlyValidSelection() {
        var n = 0
        val result = ImportApply.apply(
            AppData(),
            ImportSelection(
                rhCount = 2, lhCount = 1,
                times = listOf(TimeDraft("8:00", "9:00", "작업", ""), TimeDraft("25:00", "09:00", "작업", "")),
                orders = listOf("1,2,3,1"),
                bundles = listOf("1+3", "1+9"),
                names = listOf(NameDraft("2", "가나다"), NameDraft("7", "라마바")),
            ),
        ) { "r${n++}" }
        assertEquals(4, result.applied)
        assertEquals(3, result.skipped)
        assertEquals("08:00", result.data.rows.single().start)
        assertEquals(true, result.data.meta.customEnabled)
        assertEquals(listOf(Bundle(0, listOf(2))), result.data.bundles)
        assertEquals("가나다", result.data.worker(1).name)
    }

    @Test fun settingsAndUiRoundTripWithV3Keys() {
        val data = AppData(
            meta = Meta(rhCount = 2, lhCount = 2, myWorkerId = 3),
            rows = listOf(ScheduleRow("a", "08:00", "09:00", alarm = false)),
            alarmSettings = AlarmSettings(true, 10, AlarmMode.VIBRATE, 30, false, AlarmPopupStyle.PILL, PillColor.AMBER,
                "content://media/internal/audio/media/12", 5, 30, true),
            foldWorkerTop = true,
            foldDayRot = false,
            lastTab = 3,
            schedTodayOnly = true,
            openRows = setOf("a"),
        )
        val json = V3Codec.export(data)
        listOf("v3_meta", "v3_off_slots", "v3_bundles", "v3_sched_rows", "v3_day_rot", "v3_logs", "app_settings", "app_ui")
            .forEach { assertEquals(it, true, "\"$it\"" in json) }
        assertEquals(data, V3Codec.import(json, AppData()))
        assertEquals(data, V3Codec.decodeState(V3Codec.encodeState(data)))
    }

    @Test fun oldV3BackupKeepsCurrentSettingsAndDefaultsRowAlarm() {
        val current = AppData(alarmSettings = AlarmSettings(enabled = true, leadMinutes = 5))
        val d = V3Codec.import("""{"v3_sched_rows":[{"id":"x","start":"08:00","end":"09:00"}]}""", current)
        assertEquals(current.alarmSettings, d.alarmSettings)
        assertEquals(true, d.rows.single().alarm)
    }

    private fun settings(json: String, current: AlarmSettings = AlarmSettings()) =
        V3Codec.import("""{"app_settings":$json}""", AppData(alarmSettings = current)).alarmSettings

    @Test fun headsUpOnlyMapsToPopupStyleWhenStyleIsMissing() {
        val pill = AlarmSettings(popupStyle = AlarmPopupStyle.PILL, pillColor = PillColor.GREEN)
        assertEquals(AlarmPopupStyle.BANNER, settings("""{"headsUpOnly":true}""", pill).popupStyle)
        assertEquals(AlarmPopupStyle.FULL_SCREEN, settings("""{"headsUpOnly":false}""", pill).popupStyle)
        assertEquals(PillColor.GREEN, settings("""{"headsUpOnly":false}""", pill).pillColor)
        assertEquals(pill, settings("""{}""", pill))
    }

    @Test fun popupStyleWinsAndUnknownValuesKeepCurrent() {
        val d = settings("""{"popupStyle":"PILL","pillColor":"PURPLE","headsUpOnly":false}""")
        assertEquals(AlarmPopupStyle.PILL, d.popupStyle)
        assertEquals(PillColor.PURPLE, d.pillColor)
        assertEquals(true, d.headsUpOnly)
        assertEquals(PillColor.SLATE, settings("""{"pillColor":"PINK"}""").pillColor)
    }

    @Test fun exportKeepsHeadsUpOnlyForOlderApps() {
        val json = V3Codec.export(AppData(alarmSettings = AlarmSettings(popupStyle = AlarmPopupStyle.FULL_SCREEN)))
        assertEquals(true, Regex(""""headsUpOnly":\s*false""").containsMatchIn(json))
        assertEquals(true, "\"popupStyle\"" in json && "\"pillColor\"" in json)
    }

    @Test fun soundSnoozeAndFadeSurviveRoundTripAndDefaultForOldJson() {
        val a = AlarmSettings(soundUri = "content://media/internal/audio/media/7", snoozeMinutes = 10, fadeInSec = 60)
        assertEquals(a, V3Codec.import(V3Codec.export(AppData(alarmSettings = a)), AppData()).alarmSettings)
        val old = settings("""{"enabled":true,"headsUpOnly":true}""")
        assertEquals("", old.soundUri)
        assertEquals(0, old.snoozeMinutes)
        assertEquals(0, old.fadeInSec)
        assertEquals(a, settings("""{}""", a))
        assertEquals("", settings("""{"soundUri":""}""", a).soundUri)
    }

    private fun ui(json: String, current: AppData = AppData()) = V3Codec.import("""{"app_ui":$json}""", current)

    @Test fun oldUiStateKeysStillLoad() {
        assertEquals(false, ui("""{"openDayRot":true}""").foldDayRot)
        assertEquals(true, ui("""{"openDayRot":false}""", AppData(foldDayRot = false)).foldDayRot)
        val current = AppData(lastTab = 2, schedTodayOnly = true, foldDayRot = false)
        val kept = ui("""{}""", current)
        assertEquals(current, kept)
        val fresh = ui("""{"foldSequence":false}""")
        assertEquals(0, fresh.lastTab)
        assertEquals(false, fresh.schedTodayOnly)
        assertEquals(true, fresh.foldDayRot)
        assertEquals(3, ui("""{"lastTab":9}""").lastTab)
    }

    @Test fun headsetDismissDefaultsOffAndSurvivesRoundTrip() {
        assertEquals(false, settings("""{"enabled":true}""").headsetDoubleTapDismiss)
        val a = AlarmSettings(headsetDoubleTapDismiss = true)
        assertEquals(a, V3Codec.import(V3Codec.export(AppData(alarmSettings = a)), AppData()).alarmSettings)
    }

    @Test fun alarmOutputDefaultsToBothAndSurvivesRoundTrip() {
        assertEquals(AlarmOutput.BOTH, settings("""{"enabled":true}""").outputMode)
        assertEquals(AlarmOutput.BOTH, settings("""{"outputMode":"CAR"}""").outputMode)
        AlarmOutput.entries.forEach { mode ->
            val a = AlarmSettings(outputMode = mode)
            assertEquals(a, V3Codec.import(V3Codec.export(AppData(alarmSettings = a)), AppData()).alarmSettings)
            assertEquals(a, settings("""{}""", a))
        }
    }

    @Test fun themeDefaultsToDarkAndSurvivesRoundTrip() {
        assertEquals(AppTheme.DARK, ui("""{"lastTab":1}""").theme)
        assertEquals(AppTheme.DARK, ui("""{"theme":"SEPIA"}""").theme)
        assertEquals(AppTheme.DARK, V3Codec.import("""{"v3_sched_rows":[]}""", AppData()).theme)
        AppTheme.entries.forEach { theme ->
            assertEquals(theme, V3Codec.import(V3Codec.export(AppData(theme = theme)), AppData()).theme)
            assertEquals(theme, ui("""{}""", AppData(theme = theme)).theme)
        }
    }

    @Test fun widgetTextScaleSurvivesRoundTrip() {
        WIDGET_TEXT_SCALES.forEach { scale ->
            val json = V3Codec.export(AppData(widgetTextScale = scale))
            assertEquals(scale, V3Codec.import(json, AppData()).widgetTextScale)
        }
    }

    @Test fun widgetTextScaleDefaultsTo100AndIsClamped() {
        assertEquals(100, AppData().widgetTextScale)
        assertEquals(100, ui("""{"lastTab":1}""", AppData(widgetTextScale = 130)).widgetTextScale)
        assertEquals(80, ui("""{"widgetTextScale":10}""").widgetTextScale)
        assertEquals(140, ui("""{"widgetTextScale":500}""").widgetTextScale)
    }

    @Test fun masterSwitchSurvivesRoundTrip() {
        val master = MasterSwitch(off = true, prevAlarm = false, prevDayRot = true, prevAutoSync = false)
        assertEquals(master, V3Codec.import(V3Codec.export(AppData(master = master)), AppData()).master)
    }

    @Test fun masterSwitchDefaultsWhenKeysAreMissing() {
        val current = AppData(master = MasterSwitch(off = true, prevAlarm = false))
        assertEquals(MasterSwitch(), ui("""{"lastTab":1}""", current).master)
    }
}
