package com.example.geolens

import com.example.geolens.feature.explore.*
import com.example.geolens.feature.map.MapProjection
import com.example.geolens.feature.timeline.nearestStage
import com.example.geolens.navigation.*
import org.junit.Assert.*
import org.junit.Test

class FieldUiTest {
    @Test fun secondaryDestinationsRestoreTheirParent() {
        for (route in listOf(Route.Tasks, Route.Settings, Route.Achievements)) {
            val state = NavState.restore(NavState.start(Tab.PROFILE).open(route).encode())
            assertEquals(route, state.active)
            assertEquals(Route.Root(Tab.PROFILE), state.back().active)
        }
    }

    @Test fun emptyNotebookAndLocalTime() {
        assertEquals(NotebookStats(0, 0, 0), ExploreUiState().stats())
        assertNotEquals(greeting(8), greeting(20))
        assertTrue((0..23).all { greeting(it).isNotBlank() })
    }

    @Test fun dragSnapsToNearestStage() {
        assertEquals(1, nearestStage(1.49f))
        assertEquals(2, nearestStage(1.51f))
    }

    @Test fun projectionUsesSameScaleForMarkerAndRuler() {
        val projection = MapProjection(0.0, 0.0, 2f)
        assertEquals(222.64f, projection.east(.001), .01f)
        assertEquals(221.08f, projection.north(.001), .01f)
        assertEquals(0f, projection.east(0.0), 0f)
    }
}
