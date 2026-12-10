package com.workmate.app.core.rules

/**
 * Finds the bill total in text read from a receipt photo (on-device OCR). Receipts are messy, so it
 * looks for a "total"-like label first and falls back to the largest plausible money amount.
 */
object ReceiptParser {
    private val amount = Regex("""(?:₹|rs\.?|inr)?\s*((?:\d{1,3}(?:,\d{2,3})+|\d+)(?:\.\d{1,2})?)""", RegexOption.IGNORE_CASE)

    // Strongest label first. "Sub total" is deliberately weaker than "total".
    private val labels = listOf(
        Regex("""grand\s*total|net\s*(?:amount|payable|total)|amount\s*payable|total\s*(?:amount|due|payable)|bill\s*amount""", RegexOption.IGNORE_CASE),
        Regex("""(?<!sub[\s-]?)\btotal\b""", RegexOption.IGNORE_CASE),
        Regex("""\bamount\b|\bamt\b""", RegexOption.IGNORE_CASE)
    )

    fun extractTotalPaise(text: String): Long? {
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        for (label in labels) {
            // A later match wins: totals are printed at the bottom
            val hit = lines.withIndex().lastOrNull { (_, l) -> label.containsMatchIn(l) && amountsIn(l).isNotEmpty() }
            if (hit != null) return amountsIn(hit.value).last()
            // Label on one line, number on the next (common on thermal receipts)
            val split = lines.withIndex().lastOrNull { (i, l) -> label.containsMatchIn(l) && i + 1 < lines.size && amountsIn(lines[i + 1]).isNotEmpty() }
            if (split != null) return amountsIn(lines[split.index + 1]).last()
        }
        return lines.flatMap { line -> amountsIn(line).filter { looksLikeMoney(line, it) } }.maxOrNull()
    }

    private fun amountsIn(line: String): List<Long> {
        if (looksLikeDateOrPhone(line)) return emptyList()
        return amount.findAll(line).mapNotNull { Money.parse(it.groupValues[1]) }.filter { it > 0 }.toList()
    }

    private fun looksLikeMoney(line: String, paise: Long): Boolean =
        line.contains('₹') || Regex("""(?i)\brs\.?|\binr\b""").containsMatchIn(line) || paise % 100 != 0L

    private fun looksLikeDateOrPhone(line: String) =
        Regex("""\b\d{1,2}[/-]\d{1,2}[/-]\d{2,4}\b""").containsMatchIn(line) ||
            Regex("""(?i)\b(ph|phone|tel|mob|gstin|invoice|bill\s*no|no\.)\b""").containsMatchIn(line) ||
            Regex("""\d{8,}""").containsMatchIn(line.replace(" ", ""))
}
