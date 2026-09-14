package com.nsfr.mybalance.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/** A full-height editor whose back action can close the keypad without hiding the form. */
@Composable
internal fun MoneyEditorSheet(state: MoneyInputState, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    Dialog(
        onDismissRequest = { if (state.visible) state.hideKeyboard() else onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Surface(
            modifier = Modifier.fillMaxSize().systemBarsPadding().imePadding(),
            color = MaterialTheme.colorScheme.surface,
        ) { content() }
    }
}
