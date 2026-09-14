package com.nsfr.mybalance.ui.format

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Locale

private val rubleFormat = NumberFormat.getCurrencyInstance(Locale.forLanguageTag("ru-RU"))

fun formatRubles(minor: Long): String = synchronized(rubleFormat) {
    rubleFormat.format(BigDecimal.valueOf(minor, 2))
}

fun parseAmountToMinor(value: String): Long {
    val normalized = normalizeAmountInput(value).trim().replace(',', '.')
    require(normalized.isNotEmpty()) { "Введите сумму" }
    return BigDecimal(normalized)
        .setScale(2, RoundingMode.UNNECESSARY)
        .movePointRight(2)
        .longValueExact()
}

fun formatAmountInput(value: String): String {
    val compact = normalizeAmountInput(value)
    val match = AMOUNT_INPUT.matchEntire(compact) ?: return value
    val (sign, integer, separator, fraction) = match.destructured
    val groupedInteger = integer
        .reversed()
        .chunked(3)
        .joinToString(" ")
        .reversed()
    return sign + groupedInteger + separator + fraction
}

fun normalizeAmountInput(value: String): String = value.filterNot(::isGroupingSpace)

fun amountInput(minor: Long): String =
    BigDecimal.valueOf(minor, 2).stripTrailingZeros().toPlainString()

object AmountVisualTransformation : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val formatted = formatAmountInput(text.text)
        return TransformedText(
            text = AnnotatedString(formatted),
            offsetMapping = AmountOffsetMapping(text.text, formatted),
        )
    }
}

object AmountExpressionVisualTransformation : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val formatted = Regex("[0-9]+(?:[,.][0-9]*)?").replace(text.text) { formatAmountInput(it.value) }
        return TransformedText(AnnotatedString(formatted), AmountOffsetMapping(text.text, formatted))
    }
}

private class AmountOffsetMapping(
    original: String,
    transformed: String,
) : OffsetMapping {
    private val originalToTransformed = IntArray(original.length + 1)
    private val transformedToOriginal = IntArray(transformed.length + 1)

    init {
        var originalOffset = 0
        transformed.indices.forEach { transformedIndex ->
            if (!isGroupingSpace(transformed[transformedIndex])) {
                originalOffset = (originalOffset + 1).coerceAtMost(original.length)
                originalToTransformed[originalOffset] = transformedIndex + 1
            }
            transformedToOriginal[transformedIndex + 1] = originalOffset
        }
    }

    override fun originalToTransformed(offset: Int): Int =
        originalToTransformed[offset.coerceIn(originalToTransformed.indices)]

    override fun transformedToOriginal(offset: Int): Int =
        transformedToOriginal[offset.coerceIn(transformedToOriginal.indices)]
}

private val AMOUNT_INPUT = Regex("([+-]?)(\\d*)([,.]?)(\\d*)")

private fun isGroupingSpace(char: Char): Boolean =
    char == ' ' || char == '\u00A0' || char == '\u202F'
