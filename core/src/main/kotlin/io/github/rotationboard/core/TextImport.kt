package io.github.rotationboard.core

data class TimeDraft(val start: String, val end: String, val kind: String, val label: String)
data class NameDraft(val number: String, val name: String)

/** 미리보기 시트에서 고칠 수 있도록 문자열 상태로 돌려준다. */
data class ImportDraft(
    val times: List<TimeDraft> = emptyList(),
    val orders: List<String> = emptyList(),
    val bundles: List<String> = emptyList(),
    val names: List<NameDraft> = emptyList(),
) {
    val isEmpty get() = times.isEmpty() && orders.isEmpty() && bundles.isEmpty() && names.isEmpty()
}

/** OCR 한 줄의 위치 */
data class OcrLine(val text: String, val left: Int, val top: Int, val bottom: Int)

object TextImport {
    private const val SEP = """\s*[~\-–—〜]\s*"""
    private val CLOCK = Regex("""(?<![\d:])(\d{1,2}):(\d{2})$SEP(\d{1,2}):(\d{2})(?![\d:])""")
    private val COMPACT = Regex("""(?<![\d\-:])(\d{2})(\d{2})$SEP(\d{2})(\d{2})(?![\d\-:])""")

    private const val TOKEN = """(?:\d{1,2}(?:/\d{1,2})*|쉼|휴식)"""
    private const val LINK = """(?:\s*(?:,|→|->|>)\s*)"""
    private val ORDER = Regex("""(?<![\d:])$TOKEN(?:$LINK$TOKEN){2,}(?![\d:])""")

    private val BUNDLE = Regex("""(?<![\d:+/.\-])\d{1,2}(?:\s*[+/]\s*\d{1,2})+(?![\d:+/.\-])""")

    private const val NAME = """(?:[가-힣]{2,5}|[A-Za-z]{2,15})"""
    private val PAIR = Regex("""(\d{1,2})\s*(?:번|[.):])?\s*($NAME)(?![가-힣A-Za-z0-9])""")
    private val NAME_LINE = Regex("""^\s*(?:\d{1,2}\s*(?:번|[.):])?\s*$NAME[\s,|]*)+$""")
    private val NOT_NAMES = setOf(
        "작업", "휴식", "점심", "식사", "기타", "주마다", "공정", "라인", "오전", "오후", "야간", "주간",
        "작업자", "교대", "시간", "순서", "묶음", "인원",
    )

    /** 같은 높이의 조각을 한 줄로 합친다 (표 형태 스크린샷 대응). */
    fun joinOcrLines(lines: List<OcrLine>): String {
        val rows = ArrayList<MutableList<OcrLine>>()
        for (line in lines.sortedBy { it.top + it.bottom }) {
            val center = (line.top + line.bottom) / 2
            val row = rows.lastOrNull()?.takeIf { r -> center >= r.first().top && center <= r.first().bottom }
            if (row != null) row.add(line) else rows.add(mutableListOf(line))
        }
        return rows.joinToString("\n") { r -> r.sortedBy { it.left }.joinToString(" ") { it.text } }
    }

    fun parse(text: String): ImportDraft {
        val times = ArrayList<TimeDraft>()
        val orders = ArrayList<String>()
        val bundles = ArrayList<String>()
        val names = ArrayList<NameDraft>()

        for (raw in normalize(text).lines()) {
            var line = raw
            val found = ArrayList<Pair<Int, Pair<String, String>>>()
            for (regex in listOf(CLOCK, COMPACT)) {
                line = regex.replace(line) { m ->
                    val (h1, m1, h2, m2) = m.destructured
                    val s = time(h1, m1)
                    val e = time(h2, m2)
                    if (s == null || e == null) m.value
                    else {
                        found.add(m.range.first to (s to e))
                        " ".repeat(m.value.length)
                    }
                }
            }
            if (found.isNotEmpty()) {
                val rest = line.replace(Regex("""[|\[\](){}]"""), " ").trim().replace(Regex("""\s+"""), " ")
                val kind = when {
                    Regex("점심|식사").containsMatchIn(rest) -> "점심"
                    Regex("휴식|쉼").containsMatchIn(rest) -> "휴식"
                    else -> "작업"
                }
                val label = rest.split(' ').filter { it.isNotBlank() && it !in ROW_KINDS }.joinToString(" ")
                found.sortedBy { it.first }.forEach { (_, t) -> times.add(TimeDraft(t.first, t.second, kind, label)) }
                continue
            }

            line = ORDER.replace(line) { m ->
                orders.add(m.value.replace("->", "→").replace(">", "→").replace(Regex("""\s+"""), ""))
                " "
            }
            line = BUNDLE.replace(line) { m ->
                val nums = m.value.split('+', '/').map { it.trim().toInt() }
                if (nums.all { it in 1..MAX_ZONE * 2 } && nums.distinct().size == nums.size) {
                    bundles.add(nums.joinToString("+"))
                    " "
                } else m.value
            }
            if (NAME_LINE.matches(line)) {
                PAIR.findAll(line).forEach { m ->
                    val (n, name) = m.destructured
                    if (n.toInt() >= 1 && name !in NOT_NAMES) names.add(NameDraft(n.toInt().toString(), name))
                }
            }
        }
        return ImportDraft(times, orders.distinct(), bundles.distinct(), names.distinctBy { it.number })
    }

    private fun normalize(text: String) = buildString {
        for (c in text) append(
            when (c) {
                in '！'..'～' -> (c.code - 0xFEE0).toChar()
                '∼' -> '~'
                '\u00A0', '\u3000', '\t' -> ' '
                else -> c
            },
        )
    }

    private fun time(h: String, m: String): String? {
        val hh = h.toInt()
        val mm = m.toInt()
        // 24:00 은 자정으로 본다.
        return when {
            hh == 24 && mm == 0 -> formatTime(0, 0)
            hh <= 23 && mm <= 59 -> formatTime(hh, mm)
            else -> null
        }
    }

    /** "2+9", "2/9" → 0 기반 칸 목록. 2개 미만이거나 범위 밖이면 null */
    fun bundleSlots(text: String, total: Int): List<Int>? {
        val nums = text.split('+', '/', ',').map { it.trim().toIntOrNull() ?: return null }
        if (nums.size < 2 || nums.any { it !in 1..total } || nums.distinct().size != nums.size) return null
        return nums.map { it - 1 }
    }
}
