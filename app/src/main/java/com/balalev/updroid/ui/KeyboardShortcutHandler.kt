package com.balalev.updroid.ui

import androidx.compose.ui.input.key.Key

enum class ShortcutAction {
    REFRESH,
    SEARCH
}

object KeyboardShortcutHandler {
    fun resolve(isCtrlPressed: Boolean, key: Key): ShortcutAction? {
        if (!isCtrlPressed) return null
        return when (key) {
            Key.R -> ShortcutAction.REFRESH
            Key.F -> ShortcutAction.SEARCH
            else -> null
        }
    }
}
