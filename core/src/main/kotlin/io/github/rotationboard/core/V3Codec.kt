package io.github.rotationboard.core

import kotlinx.serialization.json.*

/** reference-v3.html 의 v3_* 저장 구조를 읽고 쓴다. 앱 내부 저장에도 같은 형식을 쓴다. */
object V3Codec {
    private const val WORKER = "v3_w_"
    private val pretty = Json { prettyPrint = true }

    fun export(data: AppData): String = pretty.encodeToString(JsonElement.serializer(), toJson(data))

    /** 내부 저장용 */
    fun encodeState(data: AppData): String = toJson(data).toString()

    fun decodeState(text: String): AppData = import(text, AppData())

    private fun toJson(d: AppData): JsonObject = buildJsonObject {
        put("version", 3)
        putJsonObject("v3_meta") {
            val m = d.meta
            put("rhCount", m.rhCount)
            put("lhCount", m.lhCount)
            put("rhName", m.rhName)
            put("lhName", m.lhName)
            put("pattern", m.pattern.key)
            put("customEnabled", m.customEnabled)
            put("customRaw", m.customGroups.firstOrNull() ?: "")
            putJsonArray("customGroups") { m.customGroups.forEach { add(it) } }
            put("autoSync", m.autoSync)
            put("myWorkerId", m.myWorkerId.toString())
            put("step", m.step)
        }
        putJsonArray("v3_off_slots") { d.offSlots.sorted().forEach { add(it) } }
        putJsonArray("v3_bundles") {
            d.bundles.forEach { b ->
                addJsonObject {
                    put("head", b.head)
                    putJsonArray("members") { b.members.forEach { add(it) } }
                }
            }
        }
        val rows = JsonArray(d.rows.map(::rowJson))
        put("v3_sched_rows", rows)
        put("rows", rows) // HTML 의 '가져오기'가 읽는 키
        putJsonObject("v3_day_rot") {
            put("enabled", d.dayRot.enabled)
            put("baseDate", d.dayRot.baseDate)
            putJsonArray("days") { d.dayRot.days.forEach { add(it) } }
            put("manualDate", d.dayRot.manualDate)
            put("manualOffset", d.dayRot.manualOffset)
        }
        putJsonArray("v3_logs") {
            d.logs.forEach { l ->
                addJsonObject {
                    put("date", l.date)
                    put("time", l.time)
                    put("summary", l.summary)
                }
            }
        }
        putJsonObject("app_settings") {
            val a = d.alarmSettings
            put("enabled", a.enabled)
            put("leadMinutes", a.leadMinutes)
            put("mode", a.mode.name)
            put("durationSec", a.durationSec)
            put("headsUpOnly", a.headsUpOnly)
            put("ringWhileInUse", a.ringWhileInUse)
            put("popupStyle", a.popupStyle.name)
            put("pillColor", a.pillColor.name)
            put("soundUri", a.soundUri)
            put("snoozeMinutes", a.snoozeMinutes)
            put("fadeInSec", a.fadeInSec)
            put("headsetDoubleTapDismiss", a.headsetDoubleTapDismiss)
            put("outputMode", a.outputMode.name)
        }
        putJsonObject("app_ui") {
            put("foldSequence", d.foldSequence)
            put("foldWorkerTop", d.foldWorkerTop)
            put("foldDayRot", d.foldDayRot)
            // 이전 버전 앱이 읽는 키
            put("openDayRot", !d.foldDayRot)
            put("lastTab", d.lastTab)
            put("schedTodayOnly", d.schedTodayOnly)
            put("theme", d.theme.name)
            put("widgetTextScale", d.widgetTextScale)
            put("masterOff", d.master.off)
            put("prevAlarm", d.master.prevAlarm)
            put("prevDayRot", d.master.prevDayRot)
            put("prevAutoSync", d.master.prevAutoSync)
            putJsonArray("openRows") { d.openRows.forEach { add(it) } }
        }
        d.workers.toSortedMap().forEach { (id, w) ->
            putJsonObject("$WORKER$id") {
                put("id", id.toString())
                put("name", w.name)
                put("on", w.on)
            }
        }
    }

    private fun rowJson(r: ScheduleRow) = buildJsonObject {
        put("id", r.id)
        put("start", r.start)
        put("end", r.end)
        put("kind", r.kind)
        put("rot", r.rot)
        put("enabled", r.enabled)
        put("paused", r.paused)
        put("pauseUntil", r.pauseUntil)
        put("override", r.override)
        put("weeks", r.weeks)
        put("startDate", r.startDate)
        putJsonArray("days") { r.days.forEach { add(it) } }
        put("label", r.label)
        put("alarm", r.alarm)
    }

    /**
     * 백업에 들어 있는 항목만 [current] 위에 덮어쓴다.
     * 지원하지 않는 형식이면 IllegalArgumentException.
     */
    fun import(text: String, current: AppData): AppData {
        val root = Json.parseToJsonElement(text.removePrefix("\uFEFF")) as? JsonObject
            ?: throw IllegalArgumentException("JSON 객체가 아닙니다")
        // localStorage 덤프는 값이 문자열로 들어 있다.
        fun value(key: String): JsonElement? {
            val v = root[key] ?: return null
            return if (v is JsonPrimitive && v.isString) runCatching { Json.parseToJsonElement(v.content) }.getOrNull() else v
        }
        var out = current
        var found = false

        (value("v3_meta") as? JsonObject)?.let { m ->
            found = true
            val c = current.meta
            val groups = (m["customGroups"] as? JsonArray)?.mapNotNull { it.str()?.trim() }?.filter { it.isNotEmpty() }
                .orEmpty().ifEmpty { listOfNotNull(m.text("customRaw").trim().takeIf { it.isNotEmpty() }) }
            out = out.copy(
                meta = Meta(
                    rhCount = m.int("rhCount", c.rhCount).coerceIn(0, MAX_ZONE),
                    lhCount = m.int("lhCount", c.lhCount).coerceIn(0, MAX_ZONE),
                    rhName = m.text("rhName").ifBlank { c.rhName },
                    lhName = m.text("lhName").ifBlank { c.lhName },
                    pattern = Pattern.of(m.text("pattern")),
                    customEnabled = m.bool("customEnabled", false),
                    customGroups = groups,
                    autoSync = m.bool("autoSync", true),
                    myWorkerId = m.int("myWorkerId", 0).coerceAtLeast(0),
                    step = m.int("step", 0).coerceAtLeast(0),
                ),
            )
        }
        (value("v3_off_slots") as? JsonArray)?.let { a ->
            found = true
            out = out.copy(offSlots = a.mapNotNull { it.int() }.filter { it >= 0 }.toSet())
        }
        (value("v3_bundles") as? JsonArray)?.let { a ->
            found = true
            out = out.copy(bundles = a.mapNotNull { e ->
                val o = e as? JsonObject ?: return@mapNotNull null
                val head = o["head"]?.int()?.takeIf { it >= 0 } ?: return@mapNotNull null
                val members = (o["members"] as? JsonArray)?.mapNotNull { it.int() }
                    ?.filter { it >= 0 && it != head }?.distinct().orEmpty()
                if (members.isEmpty()) null else Bundle(head, members)
            })
        }
        ((value("v3_sched_rows") ?: value("rows")) as? JsonArray)?.let { a ->
            found = true
            out = out.copy(rows = rows(a))
        }
        (value("v3_day_rot") as? JsonObject)?.let { o ->
            found = true
            out = out.copy(
                dayRot = DayRot(
                    enabled = o.bool("enabled", true),
                    baseDate = o.text("baseDate"),
                    days = o.days("days"),
                    manualDate = o.text("manualDate"),
                    manualOffset = o.int("manualOffset", 0),
                ),
            )
        }
        (value("v3_logs") as? JsonArray)?.let { a ->
            found = true
            out = out.copy(logs = a.mapNotNull { e ->
                (e as? JsonObject)?.let { StartLog(it.text("date"), it.text("time"), it.text("summary")) }
            }.take(MAX_LOGS))
        }
        val workers = root.keys.filter { it.startsWith(WORKER) }.mapNotNull { key ->
            val id = key.removePrefix(WORKER).toIntOrNull()?.takeIf { it >= 0 } ?: return@mapNotNull null
            val o = value(key) as? JsonObject ?: return@mapNotNull null
            id to Worker(o.text("name").ifBlank { AppData.defaultName(id) }, o.bool("on", true))
        }.toMap()
        if (workers.isNotEmpty()) {
            found = true
            out = out.copy(workers = workers)
        }
        (value("app_settings") as? JsonObject)?.let { o ->
            found = true
            val c = current.alarmSettings
            out = out.copy(
                alarmSettings = AlarmSettings(
                    enabled = o.bool("enabled", c.enabled),
                    leadMinutes = o.int("leadMinutes", c.leadMinutes).coerceIn(0, 60),
                    mode = AlarmMode.entries.firstOrNull { it.name == o.text("mode") } ?: c.mode,
                    durationSec = o.int("durationSec", c.durationSec).coerceIn(0, 600),
                    // popupStyle 이 없는 예전 백업은 headsUpOnly 로 정한다.
                    popupStyle = AlarmPopupStyle.entries.firstOrNull { it.name == o.text("popupStyle") }
                        ?: if ("headsUpOnly" !in o) c.popupStyle
                        else if (o.bool("headsUpOnly", true)) AlarmPopupStyle.BANNER
                        else AlarmPopupStyle.FULL_SCREEN,
                    pillColor = PillColor.entries.firstOrNull { it.name == o.text("pillColor") } ?: c.pillColor,
                    soundUri = if ("soundUri" in o) o.text("soundUri") else c.soundUri,
                    snoozeMinutes = o.int("snoozeMinutes", c.snoozeMinutes).coerceIn(0, 60),
                    fadeInSec = o.int("fadeInSec", c.fadeInSec).coerceIn(0, 300),
                    ringWhileInUse = o.bool("ringWhileInUse", c.ringWhileInUse),
                    headsetDoubleTapDismiss = o.bool("headsetDoubleTapDismiss", c.headsetDoubleTapDismiss),
                    outputMode = AlarmOutput.entries.firstOrNull { it.name == o.text("outputMode") } ?: c.outputMode,
                ),
            )
        }
        (value("app_ui") as? JsonObject)?.let { o ->
            found = true
            out = out.copy(
                foldSequence = o.bool("foldSequence", current.foldSequence),
                foldWorkerTop = o.bool("foldWorkerTop", current.foldWorkerTop),
                foldDayRot = o.bool("foldDayRot", !o.bool("openDayRot", !current.foldDayRot)),
                lastTab = o.int("lastTab", current.lastTab).coerceIn(0, 3),
                schedTodayOnly = o.bool("schedTodayOnly", current.schedTodayOnly),
                theme = AppTheme.entries.firstOrNull { it.name == o.text("theme") } ?: current.theme,
                widgetTextScale = o.int("widgetTextScale", 100)
                    .coerceIn(WIDGET_TEXT_SCALES.first(), WIDGET_TEXT_SCALES.last()),
                master = MasterSwitch().let { m ->
                    MasterSwitch(
                        off = o.bool("masterOff", m.off),
                        prevAlarm = o.bool("prevAlarm", m.prevAlarm),
                        prevDayRot = o.bool("prevDayRot", m.prevDayRot),
                        prevAutoSync = o.bool("prevAutoSync", m.prevAutoSync),
                    )
                },
                openRows = (o["openRows"] as? JsonArray)?.mapNotNull { it.str() }?.toSet() ?: current.openRows,
            )
        }
        if (!found) {
            val rows = alarmRows(root)
            require(rows.isNotEmpty()) { "지원하지 않는 JSON 형식입니다" }
            out = out.copy(rows = rows)
        }
        return out
    }

    private fun rows(a: JsonArray): List<ScheduleRow> {
        val used = HashSet<String>()
        return a.mapIndexedNotNull { i, e ->
            val o = e as? JsonObject ?: return@mapIndexedNotNull null
            var id = o.text("id").ifBlank { "imp$i" }
            while (!used.add(id)) id += "_"
            ScheduleRow(
                id = id,
                start = o.text("start").takeIf { parseMinutes(it) != null } ?: return@mapIndexedNotNull null,
                end = o.text("end").takeIf { parseMinutes(it) != null } ?: return@mapIndexedNotNull null,
                kind = o.text("kind").ifBlank { "작업" },
                rot = o.bool("rot", true),
                enabled = o.bool("enabled", true),
                paused = o.bool("paused", false),
                pauseUntil = o.text("pauseUntil"),
                override = o.bool("override", false),
                weeks = o.int("weeks", 1).coerceIn(1, 8),
                startDate = o.text("startDate"),
                days = o.days("days"),
                label = o.text("label"),
                alarm = o.bool("alarm", true),
            )
        }
    }

    /** 알람 목록 형식(alarms / profiles[0].alarms)을 연속 구간으로 바꾼다. */
    private fun alarmRows(root: JsonObject): List<ScheduleRow> {
        val alarms = root["alarms"] as? JsonArray
            ?: ((root["profiles"] as? JsonArray)?.firstOrNull() as? JsonObject)?.get("alarms") as? JsonArray
            ?: return emptyList()
        val times = alarms.mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            val h = o.int("hour", 0)
            val m = o.int("minute", 0)
            if (h !in 0..23 || m !in 0..59) null
            else formatTime(h, m) to o.text("label").ifBlank { o.text("name") }
        }.sortedBy { it.first }
        return times.zipWithNext().mapIndexed { i, (a, b) ->
            val kind = when {
                Regex("점심|식사").containsMatchIn(a.second) -> "점심"
                Regex("휴식|쉼").containsMatchIn(a.second) -> "휴식"
                else -> "작업"
            }
            ScheduleRow(id = "al$i", start = a.first, end = b.first, kind = kind, rot = kind == "작업")
        }
    }

    private fun JsonElement.str(): String? = (this as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content
    private fun JsonElement.int(): Int? = str()?.toIntOrNull()
    private fun JsonObject.text(k: String) = this[k]?.str() ?: ""
    private fun JsonObject.int(k: String, d: Int) = this[k]?.int() ?: d
    private fun JsonObject.bool(k: String, d: Boolean) = this[k]?.str()?.toBooleanStrictOrNull() ?: d
    private fun JsonObject.days(k: String) =
        (this[k] as? JsonArray)?.mapNotNull { it.int() }?.filter { it in 1..7 }?.distinct()?.sorted().orEmpty()
}
