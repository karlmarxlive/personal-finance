package com.nsfr.mybalance.ui.format

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

/** Decimal arithmetic; only the final monetary result is rounded to kopecks. */
fun evaluateAmountToMinor(expression: String): Long {
    val text = normalizeAmountInput(expression).replace(',', '.')
        .replace('−', '-').replace('×', '*').replace('÷', '/')
    require(text.isNotEmpty()) { "Введите сумму" }
    require(text.length <= 256) { "Слишком длинное выражение" }
    try {
        return AmountParser(text).evaluate().setScale(2, RoundingMode.HALF_UP)
            .movePointRight(2).longValueExact()
    } catch (_: ArithmeticException) {
        throw IllegalArgumentException("Сумма слишком велика")
    }
}

fun hasAmountCalculation(text: String): Boolean =
    normalizeAmountInput(text).drop(1).any { it in "+-−×÷*/" }

private class AmountParser(private val text: String) {
    private var position = 0

    fun evaluate(): BigDecimal {
        var result = term()
        while (position < text.length && text[position] in "+-") {
            val operator = text[position++]
            val next = term()
            result = if (operator == '+') result.add(next) else result.subtract(next)
        }
        require(position == text.length) { "Проверьте выражение" }
        return result
    }

    private fun term(): BigDecimal {
        var result = number()
        while (position < text.length && text[position] in "*/") {
            val operator = text[position++]
            val next = number()
            if (operator == '/') require(next.signum() != 0) { "Нельзя делить на ноль" }
            result = if (operator == '*') result.multiply(next) else result.divide(next, MathContext.DECIMAL128)
        }
        return result
    }

    private fun number(): BigDecimal {
        val start = position
        if (position < text.length && text[position] in "+-") position++
        var digits = 0
        while (position < text.length && text[position] in '0'..'9') { position++; digits++ }
        if (position < text.length && text[position] == '.') {
            position++
            while (position < text.length && text[position] in '0'..'9') { position++; digits++ }
        }
        require(digits > 0) { "Завершите выражение" }
        return BigDecimal(text.substring(start, position))
    }
}
