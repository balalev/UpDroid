package com.balalev.updroid

import com.balalev.updroid.ui.navigation.TopLevelBackStack
import org.junit.Assert.assertEquals
import org.junit.Test

class TopLevelBackStackTest {

    @Test
    fun startsAtInitialRoute() {
        val stack = TopLevelBackStack("updates")
        assertEquals("updates", stack.topLevelKey)
        assertEquals(listOf("updates"), stack.backStack.toList())
    }

    @Test
    fun switchesTabsAndMaintainsOrder() {
        val stack = TopLevelBackStack("updates")
        stack.addTopLevel("search")
        stack.addTopLevel("settings")
        assertEquals("settings", stack.topLevelKey)
        assertEquals(listOf("updates", "search", "settings"), stack.backStack.toList())
    }

    @Test
    fun removesLastReturnsToPreviousTab() {
        val stack = TopLevelBackStack("updates")
        stack.addTopLevel("apps")
        stack.add("app_details")
        assertEquals(listOf("updates", "apps", "app_details"), stack.backStack.toList())

        stack.removeLast()
        assertEquals("apps", stack.topLevelKey)
        assertEquals(listOf("updates", "apps"), stack.backStack.toList())

        stack.removeLast()
        assertEquals("updates", stack.topLevelKey)
        assertEquals(listOf("updates"), stack.backStack.toList())
    }

    @Test
    fun reselectingExistingTabMovesItToTop() {
        val stack = TopLevelBackStack("updates")
        stack.addTopLevel("search")
        stack.addTopLevel("updates")
        assertEquals("updates", stack.topLevelKey)
        assertEquals(listOf("search", "updates"), stack.backStack.toList())
    }

    @Test
    fun reselectingCurrentTabReturnsToItsFirstScreen() {
        val stack = TopLevelBackStack("updates")
        stack.addTopLevel("settings")
        stack.add("settings_page")
        stack.addTopLevel("settings")
        assertEquals(listOf("updates", "settings"), stack.backStack.toList())
    }
}
