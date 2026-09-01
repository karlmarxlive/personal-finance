package com.nsfr.mybalance.ui.format

import androidx.compose.ui.text.AnnotatedString
import org.junit.Assert.assertEquals
import org.junit.Test

class AmountFormatTest {
    @Test
    fun `groups thousands while preserving decimal input`() {
        assertEquals("", formatAmountInput(""))
        assertEquals("123", formatAmountInput("123"))
        assertEquals("1 234", formatAmountInput("1234"))
        assertEquals("123 456,78", formatAmountInput("123456,78"))
        assertEquals("-1 234 567.8", formatAmountInput("-1234567.8"))
    }

    @Test
    fun `visual grouping keeps raw input and cursor at the end`() {
        val transformed = AmountVisualTransformation.filter(AnnotatedString("123456"))

        assertEquals("123 456", transformed.text.text)
        assertEquals(7, transformed.offsetMapping.originalToTransformed(6))
        assertEquals(6, transformed.offsetMapping.transformedToOriginal(7))
        assertEquals("123456", normalizeAmountInput("123 456"))
    }

    @Test
    fun `raw input parses to minor units`() {
        assertEquals(12_345_678L, parseAmountToMinor("123456.78"))
    }
}
