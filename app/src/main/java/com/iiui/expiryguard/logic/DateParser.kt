package com.iiui.expiryguard.logic

import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale

/**
 * Regex-based expiry date parser for ML Kit OCR packaging text.
 *
 * Pipeline notes for viva:
 * 1. Normalizes raw OCR text line-by-line into uppercase.
 * 2. Matches full dates (dd/MM/yyyy, dd-MM-yy, yyyy-MM-dd, 12DEC2027, DEC 12 2027) and
 *    month-only dates (MM/yyyy, MM/yy, EXP 12 2027, DEC 2027).
 * 3. Month-only dates resolve to the LAST valid day of that month via YearMonth.atEndOfMonth().
 * 4. Scores each candidate by proximity to expiry keywords (EXP, USE BY, BEST BEFORE, BB) while
 *    penalizing manufacturing keywords (MFG, MFD, PKD, PROD) so the expiry date wins.
 */
object DateParser {

    private data class Candidate(
        val date: LocalDate,
        val score: Int
    )

    private val MONTH_MAP = mapOf(
        "JAN" to 1, "JANUARY" to 1,
        "FEB" to 2, "FEBRUARY" to 2,
        "MAR" to 3, "MARCH" to 3,
        "APR" to 4, "APRIL" to 4,
        "MAY" to 5,
        "JUN" to 6, "JUNE" to 6,
        "JUL" to 7, "JULY" to 7,
        "AUG" to 8, "AUGUST" to 8,
        "SEP" to 9, "SEPT" to 9, "SEPTEMBER" to 9,
        "OCT" to 10, "OCTOBER" to 10,
        "NOV" to 11, "NOVEMBER" to 11,
        "DEC" to 12, "DECEMBER" to 12
    )

    private const val MONTH_NAMES =
        "JANUARY|FEBRUARY|MARCH|APRIL|MAY|JUNE|JULY|AUGUST|SEPTEMBER|OCTOBER|NOVEMBER|DECEMBER|" +
            "JAN|FEB|MAR|APR|JUN|JUL|AUG|SEPT|SEP|OCT|NOV|DEC"

    private val ISO_YMD = Regex("""(?<!\d)(20\d{2})[./\-](\d{1,2})[./\-](\d{1,2})(?!\d)""")
    private val DMY_NUMERIC = Regex("""(?<!\d)(\d{1,2})[./\-\s](\d{1,2})[./\-\s](\d{2,4})(?!\d)""")
    private val DMY_TEXT = Regex("""(?<!\d)(\d{1,2})[\s./\-]*($MONTH_NAMES)[\s./\-,]*(\d{2,4})(?!\d)""")
    private val MDY_TEXT = Regex("""\b($MONTH_NAMES)[\s./\-]+(\d{1,2})[,\s./\-]+(\d{2,4})(?!\d)""")
    private val MY_TEXT = Regex("""\b($MONTH_NAMES)[\s./\-,]*(\d{2,4})(?!\d)""")
    private val MY_NUMERIC = Regex("""(?<!\d)(\d{1,2})[./\-\s](\d{2,4})(?!\d)""")

    private val EXPIRY_KEYWORDS = listOf(
        "BEST BEFORE", "USE BY", "USE-BY", "VALID UNTIL", "VALID TO",
        "EXPIRY", "EXPIRES", "EXP", "BBE", "BB", "ED"
    )
    private val MFG_KEYWORDS = listOf("MFG", "MFD", "PKD", "PROD", "PACKED", "BATCH", "LOT")

    fun parseExpiryDate(rawText: String): LocalDate? {
        if (rawText.isBlank()) return null

        val lines = rawText.uppercase(Locale.US).lines()
        val candidates = mutableListOf<Candidate>()

        for (line in lines) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue

            // Track matched character ranges on this line so shorter month-only regexes
            // do not double-match subsets of already matched full dates.
            val consumedRanges = mutableListOf<IntRange>()

            fun overlapsConsumed(range: IntRange): Boolean {
                return consumedRanges.any { it.first <= range.last && range.first <= it.last }
            }

            // 1. yyyy-MM-dd
            for (m in ISO_YMD.findAll(trimmed)) {
                val y = m.groupValues[1].toIntOrNull() ?: continue
                val mo = m.groupValues[2].toIntOrNull() ?: continue
                val d = m.groupValues[3].toIntOrNull() ?: continue
                buildDayMonthYear(d, mo, y)?.let { date ->
                    consumedRanges.add(m.range)
                    candidates.add(Candidate(date, scoreMatch(trimmed, m.range.first, isFullDate = true, isFourDigitYear = true)))
                }
            }

            // 2. dd/MM/yyyy or dd-MM-yy
            for (m in DMY_NUMERIC.findAll(trimmed)) {
                if (overlapsConsumed(m.range)) continue
                val d = m.groupValues[1].toIntOrNull() ?: continue
                val mo = m.groupValues[2].toIntOrNull() ?: continue
                val rawYear = m.groupValues[3]
                val y = normalizeYear(rawYear) ?: continue
                buildDayMonthYear(d, mo, y)?.let { date ->
                    consumedRanges.add(m.range)
                    candidates.add(Candidate(date, scoreMatch(trimmed, m.range.first, isFullDate = true, isFourDigitYear = rawYear.length == 4)))
                }
            }

            // 3. 12DEC2027 / 05 NOV 2027 / 18-Nov-26
            for (m in DMY_TEXT.findAll(trimmed)) {
                if (overlapsConsumed(m.range)) continue
                val d = m.groupValues[1].toIntOrNull() ?: continue
                val mo = MONTH_MAP[m.groupValues[2]] ?: continue
                val rawYear = m.groupValues[3]
                val y = normalizeYear(rawYear) ?: continue
                buildDayMonthYear(d, mo, y)?.let { date ->
                    consumedRanges.add(m.range)
                    candidates.add(Candidate(date, scoreMatch(trimmed, m.range.first, isFullDate = true, isFourDigitYear = rawYear.length == 4)))
                }
            }

            // 4. NOV 18, 2026
            for (m in MDY_TEXT.findAll(trimmed)) {
                if (overlapsConsumed(m.range)) continue
                val mo = MONTH_MAP[m.groupValues[1]] ?: continue
                val d = m.groupValues[2].toIntOrNull() ?: continue
                val rawYear = m.groupValues[3]
                val y = normalizeYear(rawYear) ?: continue
                buildDayMonthYear(d, mo, y)?.let { date ->
                    consumedRanges.add(m.range)
                    candidates.add(Candidate(date, scoreMatch(trimmed, m.range.first, isFullDate = true, isFourDigitYear = rawYear.length == 4)))
                }
            }

            // 5. FEB 2028 / MAR 27 (month-only -> last day of month)
            for (m in MY_TEXT.findAll(trimmed)) {
                if (overlapsConsumed(m.range)) continue
                val mo = MONTH_MAP[m.groupValues[1]] ?: continue
                val rawYear = m.groupValues[2]
                val y = normalizeYear(rawYear) ?: continue
                buildEndOfMonth(mo, y)?.let { date ->
                    consumedRanges.add(m.range)
                    candidates.add(Candidate(date, scoreMatch(trimmed, m.range.first, isFullDate = false, isFourDigitYear = rawYear.length == 4)))
                }
            }

            // 6. 12/2027 / 12 2027 / BB: 12/27 (month-only -> last day of month)
            for (m in MY_NUMERIC.findAll(trimmed)) {
                if (overlapsConsumed(m.range)) continue
                val mo = m.groupValues[1].toIntOrNull() ?: continue
                val rawYear = m.groupValues[2]
                val y = normalizeYear(rawYear) ?: continue
                buildEndOfMonth(mo, y)?.let { date ->
                    consumedRanges.add(m.range)
                    candidates.add(Candidate(date, scoreMatch(trimmed, m.range.first, isFullDate = false, isFourDigitYear = rawYear.length == 4)))
                }
            }
        }

        return candidates
            .sortedWith(compareByDescending<Candidate> { it.score }.thenByDescending { it.date })
            .firstOrNull()
            ?.date
    }

    private fun normalizeYear(raw: String): Int? {
        val parsed = raw.toIntOrNull() ?: return null
        val full = if (raw.length == 2) 2000 + parsed else parsed
        return if (full in 2000..2099) full else null
    }

    private fun buildDayMonthYear(day: Int, month: Int, year: Int): LocalDate? {
        if (month !in 1..12) return null
        val ym = YearMonth.of(year, month)
        if (!ym.isValidDay(day)) return null
        return LocalDate.of(year, month, day)
    }

    private fun buildEndOfMonth(month: Int, year: Int): LocalDate? {
        if (month !in 1..12) return null
        return YearMonth.of(year, month).atEndOfMonth()
    }

    private fun scoreMatch(
        line: String,
        matchStart: Int,
        isFullDate: Boolean,
        isFourDigitYear: Boolean
    ): Int {
        var score = 0
        if (isFullDate) score += 10
        if (isFourDigitYear) score += 5

        // Inspect text immediately preceding the matched date on the same line
        val prefixStart = (matchStart - 24).coerceAtLeast(0)
        val prefix = line.substring(prefixStart, matchStart)

        val expPos = EXPIRY_KEYWORDS.maxOfOrNull { kw -> prefix.lastIndexOf(kw) } ?: -1
        val mfgPos = MFG_KEYWORDS.maxOfOrNull { kw -> prefix.lastIndexOf(kw) } ?: -1

        when {
            expPos >= 0 && expPos > mfgPos -> score += 100
            mfgPos >= 0 && mfgPos > expPos -> score -= 80
            else -> {
                // Fallback: check anywhere earlier on the line if prefix had neither
                val lineHasExp = EXPIRY_KEYWORDS.any { line.contains(it) }
                val lineHasMfg = MFG_KEYWORDS.any { line.contains(it) }
                if (lineHasExp && !lineHasMfg) score += 50
                if (lineHasMfg && !lineHasExp) score -= 50
            }
        }
        return score
    }
}
