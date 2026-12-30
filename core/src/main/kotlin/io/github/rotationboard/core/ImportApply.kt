package io.github.rotationboard.core

/** 미리보기에서 체크한 항목만 담는다. */
data class ImportSelection(
    val rhCount: Int,
    val lhCount: Int,
    val times: List<TimeDraft> = emptyList(),
    val replaceTimes: Boolean = true,
    val orders: List<String> = emptyList(),
    val bundles: List<String> = emptyList(),
    val names: List<NameDraft> = emptyList(),
)

data class ApplyResult(val data: AppData, val applied: Int, val skipped: Int)

object ImportApply {
    fun apply(current: AppData, sel: ImportSelection, newId: () -> String): ApplyResult {
        val meta = current.meta.copy(
            rhCount = sel.rhCount.coerceIn(0, MAX_ZONE),
            lhCount = sel.lhCount.coerceIn(0, MAX_ZONE),
        )
        var data = current.copy(meta = meta)
        var applied = 0
        var skipped = 0

        val rows = sel.times.mapNotNull {
            val s = parseMinutes(it.start)
            val e = parseMinutes(it.end)
            if (s == null || e == null || s == e) {
                skipped++
                null
            } else {
                applied++
                ScheduleRow(
                    id = newId(), start = formatTime(s / 60, s % 60), end = formatTime(e / 60, e % 60),
                    kind = it.kind, rot = it.kind == "작업", label = it.label.trim(),
                )
            }
        }
        if (rows.isNotEmpty()) data = data.copy(rows = if (sel.replaceTimes) rows else data.rows + rows)

        val orders = sel.orders.map { it.trim() }.filter {
            val ok = RotationEngine.parseSequence(it, meta.total).valid
            if (ok) applied++ else skipped++
            ok
        }
        if (orders.isNotEmpty()) data = data.copy(meta = data.meta.copy(customGroups = orders, customEnabled = true))

        for (text in sel.bundles) {
            val slots = TextImport.bundleSlots(text, meta.total)
            if (slots == null) skipped++
            else {
                data = data.copy(bundles = RotationEngine.addBundle(data.bundles, slots))
                applied++
            }
        }

        for (n in sel.names) {
            val id = n.number.trim().toIntOrNull()?.minus(1)
            val name = n.name.trim()
            if (id == null || id !in 0 until meta.total || name.isEmpty()) skipped++
            else {
                data = data.copy(workers = data.workers + (id to Worker(name, data.worker(id).on)))
                applied++
            }
        }
        return ApplyResult(data, applied, skipped)
    }
}
