package com.finanstakip.app.notifications

import java.math.BigDecimal

internal fun amountReadings(number: String, digits: Int): Set<Long> {
    val value = number.map { character ->
        when (character) {
            '\u066B' -> '.'
            '\u066C' -> ','
            '\u00A0', '\u202F' -> ' '
            else -> character.digitToIntOrNull()?.digitToChar() ?: character
        }
    }.joinToString("")

    // A separator followed by three digits may mean a thousands group or a fractional part.
    // Retain both readings when the currency supports them so the form leaves the amount blank.
    val readings = mutableSetOf<Long>()
    parseReading(value, null, digits)?.let(readings::add)
    parseReading(value, '.', digits)?.let(readings::add)
    parseReading(value, ',', digits)?.let(readings::add)
    return readings
}

private fun parseReading(value: String, decimal: Char?, digits: Int): Long? {
    val parts = if (decimal == null) listOf(value) else value.split(decimal)
    if (decimal != null && parts.size != 2) return null
    val fraction = parts.getOrNull(1).orEmpty()
    if (parts.size == 2 && (fraction.isEmpty() || fraction.length > digits || !fraction.all(Char::isDigit))) {
        return null
    }

    val whole = parts[0]
    val groupMarks = whole.filterNot(Char::isDigit).toSet()
    if (groupMarks.size > 1) return null
    val groups = groupMarks.singleOrNull()?.let { whole.split(it) } ?: listOf(whole)
    if (groups.any { it.isEmpty() || !it.all(Char::isDigit) }) return null
    if (groups.size > 1 && (groups[0].length !in 1..3 || groups.drop(1).any { it.length != 3 })) return null

    val normalized = groups.joinToString("") + if (fraction.isEmpty()) "" else ".$fraction"
    return runCatching { BigDecimal(normalized).movePointRight(digits).longValueExact() }
        .getOrNull()?.takeIf { it > 0L }
}
