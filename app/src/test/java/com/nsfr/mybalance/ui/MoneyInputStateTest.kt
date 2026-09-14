package com.nsfr.mybalance.ui

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.*
import org.junit.Test

class MoneyInputStateTest {
    @Test fun insertDeleteAndReplaceSelection() {
        val state = MoneyInputState("1234")
        state.value = state.value.copy(selection = TextRange(2))
        state.key("+")
        assertEquals("12+34", state.value.text)
        state.key("⌫")
        assertEquals("1234", state.value.text)
        state.value = state.value.copy(selection = TextRange(3, 1))
        state.key("9")
        assertEquals("194", state.value.text)
        state.value = state.value.copy(selection = TextRange(0, 3))
        state.key("⌫")
        state.key("⌫")
        assertEquals("", state.value.text)
    }
    @Test fun equalsThenCheckAndContinueCalculation() {
        val state = MoneyInputState("2+3×4")
        var closed = false
        state.confirm(true) { closed = true }
        assertEquals("14", state.value.text)
        assertFalse(closed)
        state.key("÷"); state.key("2")
        state.confirm(true) { closed = true }
        assertEquals("7", state.value.text)
        assertFalse(closed)
        state.confirm(true) { closed = true }
        assertTrue(closed)
    }
    @Test fun failurePreservesInputAndNegativeAccountBalanceIsAllowed() {
        val state = MoneyInputState("1÷0")
        state.confirm(false) { fail("Must not close") }
        assertEquals("1÷0", state.value.text)
        assertNotNull(state.error)
        state.value = TextFieldValue("−2")
        state.confirm(true) { fail("Negative transaction") }
        assertNotNull(state.error)
        state.confirm(false) {}
        assertNull(state.error)
        assertEquals(-200L, state.result(false))
    }
}
