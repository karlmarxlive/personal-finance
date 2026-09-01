package com.nsfr.mybalance.ui.format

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
    fun `formatted input parses to minor units`() {
        assertEquals(12_345_678L, parseAmountToMinor(formatAmountInput("123456.78")))
    }
}
