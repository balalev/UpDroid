package com.balalev.updroid.ui.navigation

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList

/**
 * Multi-backstack manager for Navigation 3 following the official Android Navigation 3 Common UI pattern.
 */
class TopLevelBackStack<T : Any>(startKey: T) {

    private val topLevelStacks: LinkedHashMap<T, SnapshotStateList<T>> = linkedMapOf(
        startKey to mutableStateListOf(startKey)
    )

    var topLevelKey by mutableStateOf(startKey)
        private set

    val backStack: SnapshotStateList<T> = mutableStateListOf(startKey)

    private fun updateBackStack() {
        backStack.clear()
        backStack.addAll(topLevelStacks.values.flatten())
    }

    /** Switches to a tab. Selecting the current tab again returns to its first screen. */
    fun addTopLevel(key: T) {
        if (key == topLevelKey) {
            topLevelStacks[key]?.let { it.removeRange(1, it.size) }
        }
        if (topLevelStacks[key] == null) {
            topLevelStacks[key] = mutableStateListOf(key)
        } else {
            val existing = topLevelStacks.remove(key)
            if (existing != null) {
                topLevelStacks[key] = existing
            }
        }
        topLevelKey = key
        updateBackStack()
    }

    fun add(key: T) {
        topLevelStacks[topLevelKey]?.add(key)
        updateBackStack()
    }

    fun removeLast() {
        val currentStack = topLevelStacks[topLevelKey] ?: return
        val removed = currentStack.removeLastOrNull()
        if (currentStack.isEmpty()) {
            topLevelStacks.remove(removed)
        }
        topLevelStacks.keys.lastOrNull()?.let { topLevelKey = it }
        updateBackStack()
    }
}
