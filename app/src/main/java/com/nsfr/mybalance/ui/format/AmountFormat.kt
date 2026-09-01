package com.nsfr.mybalance.ui.format

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Locale

private val rubleFormat = NumberFormat.getCurrencyInstance(Locale.forLanguageTag("ru-RU"))

fun formatRubles(minor: Long): String = synchronized(rubleFormat) {
    rubleFormat.format(BigDecimal.valueOf(minor, 2))
}

fun parseAmountToMinor(value: String): Long {
    val normalized = value.trim().replace(" ", "").replace(',', '.')
    require(normalized.isNotEmpty()) { "Введите сумму" }
    return BigDecimal(normalized)
        .setScale(2, RoundingMode.UNNECESSARY)
        .movePointRight(2)
        .longValueExact()
}

fun formatAmountInput(value: String): String {
    val compact = value.replace(" ", "")
    val match = AMOUNT_INPUT.matchEntire(compact) ?: return value
    val (sign, integer, separator, fraction) = match.destructured
    val groupedInteger = integer
        .reversed()
        .chunked(3)
        .joinToString(" ")
        .reversed()
    return sign + groupedInteger + separator + fraction
}

fun amountInput(minor: Long): String = formatAmountInput(
    BigDecimal.valueOf(minor, 2).stripTrailingZeros().toPlainString(),
)

private val AMOUNT_INPUT = Regex("([+-]?)(\\d*)([,.]?)(\\d*)")
