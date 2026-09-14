package com.nsfr.mybalance.ui.format

import androidx.compose.ui.text.AnnotatedString
import org.junit.Assert.*
import org.junit.Test

class AmountExpressionTest {
    @Test fun precedenceAndAssociativity() {
        assertEquals(1400L, evaluateAmountToMinor("2+3×4"))
        assertEquals(800L, evaluateAmountToMinor("20÷5×2"))
        assertEquals(1300L, evaluateAmountToMinor("20−5−2"))
        assertEquals(100L, evaluateAmountToMinor("8÷4÷2"))
        assertEquals(1200L, evaluateAmountToMinor("2+30/3"))
    }
    @Test fun decimalsAndFinalRounding() {
        assertEquals(30L, evaluateAmountToMinor("0,1+0,2"))
        assertEquals(33L, evaluateAmountToMinor("1÷3"))
        assertEquals(100L, evaluateAmountToMinor("1÷3×3"))
        assertEquals(101L, evaluateAmountToMinor("1,005"))
        assertEquals(-101L, evaluateAmountToMinor("-1.005"))
        assertEquals(1L, evaluateAmountToMinor("0.004+0.004"))
        assertEquals(123456L, evaluateAmountToMinor("1 234,56"))
    }
    @Test fun signedNumbers() {
        assertEquals(-200L, evaluateAmountToMinor("−2"))
        assertEquals(-100L, evaluateAmountToMinor("2−3"))
        assertEquals(-600L, evaluateAmountToMinor("2×−3"))
        assertEquals(500L, evaluateAmountToMinor("2−−3"))
        assertEquals(0L, evaluateAmountToMinor("0"))
    }
    @Test fun invalidExpressionsAndOverflow() {
        listOf("", "1+", "−", "1÷0", "1÷0,00", "1..2", "2××3", "(1+2)", "abc", "1e3", "92233720368547758.08", "-92233720368547758.09").forEach {
            assertThrows("Expression: $it", IllegalArgumentException::class.java) { evaluateAmountToMinor(it) }
        }
        assertEquals(Long.MAX_VALUE, evaluateAmountToMinor("92233720368547758.07"))
        assertEquals(Long.MIN_VALUE, evaluateAmountToMinor("-92233720368547758.08"))
    }
    @Test fun confirmModeDistinguishesNegativeLiteral() {
        assertFalse(hasAmountCalculation("-25"))
        assertFalse(hasAmountCalculation("−25,5"))
        assertTrue(hasAmountCalculation("25−"))
        assertTrue(hasAmountCalculation("−25+3"))
        assertTrue(hasAmountCalculation("1÷2"))
    }
    @Test fun expressionGroupingPreservesCursorOffsets() {
        val input = "1234,5+6789×−1000"
        val result = AmountExpressionVisualTransformation.filter(AnnotatedString(input))
        assertEquals("1 234,5+6 789×−1 000", result.text.text)
        (0..input.length).forEach {
            assertEquals(it, result.offsetMapping.transformedToOriginal(result.offsetMapping.originalToTransformed(it)))
        }
    }
}
