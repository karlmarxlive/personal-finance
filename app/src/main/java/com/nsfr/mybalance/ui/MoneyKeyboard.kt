package com.nsfr.mybalance.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.nsfr.mybalance.ui.format.AmountExpressionVisualTransformation
import com.nsfr.mybalance.ui.format.amountInput
import com.nsfr.mybalance.ui.format.evaluateAmountToMinor
import com.nsfr.mybalance.ui.format.hasAmountCalculation
import com.nsfr.mybalance.ui.format.normalizeAmountInput
import kotlinx.coroutines.awaitCancellation

@Stable
internal class MoneyInputState(initial: String) {
    var value by mutableStateOf(TextFieldValue(initial, TextRange(initial.length)))
    var visible by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    var focusManager: FocusManager? = null

    fun hideKeyboard() {
        visible = false
        focusManager?.clearFocus()
    }

    fun key(key: String) {
        val start = value.selection.min
        val end = value.selection.max
        val deleteStart = if (start == end) (start - 1).coerceAtLeast(0) else start
        val next = if (key == "⌫") {
            TextFieldValue(value.text.removeRange(deleteStart, end), TextRange(deleteStart))
        } else {
            TextFieldValue(value.text.replaceRange(start, end, key), TextRange(start + key.length))
        }
        if (next.text.length <= 256) { value = next; error = null }
    }

    fun result(requirePositive: Boolean): Long {
        val result = evaluateAmountToMinor(value.text)
        require(!requirePositive || result > 0) { "Сумма должна быть больше нуля" }
        return result
    }

    fun confirm(requirePositive: Boolean, close: () -> Unit) {
        runCatching {
            val calculation = hasAmountCalculation(value.text)
            val result = result(requirePositive && !calculation)
            val text = amountInput(result).replace('.', ',')
            value = TextFieldValue(text, TextRange(text.length))
            error = null
            if (!calculation) close()
        }.onFailure { error = it.message }
    }
}

@Composable
internal fun rememberMoneyInputState(key: Any?, initial: String): MoneyInputState =
    rememberSaveable(key, saver = listSaver(
        save = { listOf(it.value.text, it.value.selection.start, it.value.selection.end, it.visible) },
        restore = {
            MoneyInputState(it[0] as String).apply {
                value = TextFieldValue(it[0] as String, TextRange(it[1] as Int, it[2] as Int))
                visible = it[3] as Boolean
            }
        },
    )) { MoneyInputState(initial.replace('.', ',')) }

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun MoneyAmountField(state: MoneyInputState, label: String, modifier: Modifier = Modifier) {
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    DisposableEffect(state, focus) {
        state.focusManager = focus
        onDispose { state.focusManager = null }
    }
    val focusRequester = remember { FocusRequester() }
    val restoreFocus = remember { state.visible }
    LaunchedEffect(Unit) { if (restoreFocus) focusRequester.requestFocus() }
    // Preserve native cursor/selection, but never start an IME session for this field.
    InterceptPlatformTextInput(interceptor = { _, _ -> awaitCancellation() }) {
        OutlinedTextField(
            value = state.value,
            onValueChange = {
                if (it.text.length <= 256 && it.text.all { char -> char in "0123456789,.+-−×÷*/ \u00A0\u202F" }) {
                    val normalized = normalizeAmountInput(it.text)
                    state.value = TextFieldValue(normalized, TextRange(
                        normalizeAmountInput(it.text.take(it.selection.start)).length,
                        normalizeAmountInput(it.text.take(it.selection.end)).length,
                    ))
                    state.error = null
                }
            },
            modifier = modifier.fillMaxWidth().testTag("moneyAmount").focusRequester(focusRequester).onFocusChanged {
                if (it.isFocused) { keyboard?.hide(); state.visible = true }
                else state.visible = false
            },
            label = { Text(label) }, suffix = { Text("₽") }, singleLine = true,
            isError = state.error != null,
            visualTransformation = AmountExpressionVisualTransformation,
        )
    }
}

@Composable
internal fun MoneyKeyboard(state: MoneyInputState, requirePositive: Boolean = false) {
    if (!state.visible) return
    Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth().testTag("moneyKeyboard")) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            listOf(listOf("7", "8", "9", "÷"), listOf("4", "5", "6", "×"),
                listOf("1", "2", "3", "−"), listOf(",", "0", "⌫", "+")).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEach { key ->
                        FilledTonalButton(
                            onClick = { state.key(key) },
                            modifier = Modifier.weight(1f).height(48.dp).testTag("key_$key"),
                            shape = RoundedCornerShape(6.dp), contentPadding = PaddingValues(0.dp),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                contentColor = MaterialTheme.colorScheme.onSurface,
                            ),
                        ) {
                            if (key == "⌫") Icon(Icons.AutoMirrored.Rounded.Backspace, "Удалить символ")
                            else Text(key, style = MaterialTheme.typography.headlineSmall)
                        }
                    }
                }
            }
            val calculation = hasAmountCalculation(state.value.text)
            Button(
                onClick = { state.confirm(requirePositive, state::hideKeyboard) },
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("moneyConfirm")
                    .semantics { contentDescription = if (calculation) "Вычислить" else "Подтвердить сумму" },
                shape = RoundedCornerShape(6.dp),
            ) {
                if (calculation) Text("=", style = MaterialTheme.typography.headlineSmall)
                else Icon(Icons.Rounded.Check, null)
            }
        }
    }
}
