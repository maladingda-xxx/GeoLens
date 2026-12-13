package com.example.geolens.navigation

import com.example.geolens.domain.newId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class NavStateTest {
    @Test fun discoveryFromMapReturnsToMapAfterRestoring() {
        val discovery = Route.Discovery(newId())
        val opened = NavState.start().select(Tab.MAP).open(discovery)
        val restored = NavState.restore(opened.encode())
        assertEquals(discovery, restored.active)
        assertEquals(Tab.MAP, restored.selectedTab)
        assertEquals(Route.Root(Tab.MAP), restored.back().active)
        assertSame(restored, restored.open(discovery))
    }

    @Test fun malformedSavedArgumentDoesNotCrashOrLeaveAnInvalidRoute() {
        assertNull(Route.decode("session-time/not-an-id"))
        assertNull(Route.decode("sample-time/../unexpected"))
        val restored = NavState.restore(listOf("root/museum", "discovery/bad", "achievements"))
        assertEquals(Route.Root(Tab.MUSEUM), restored.active)
        assertFalse(restored.canGoBack)
    }

    @Test fun switchingMainTabsDoesNotLeaveOldDetailsOnBackStack() {
        val state = NavState.start().open(Route.Mission(newId())).select(Tab.LENS)
        assertEquals(Route.Root(Tab.LENS), state.active)
        assertFalse(state.canGoBack)
    }
}
