package com.example.geolens

import com.example.geolens.feature.explore.*
import com.example.geolens.feature.map.MapProjection
import com.example.geolens.feature.map.routeSummary
import com.example.geolens.domain.track.TrackSegment
import com.example.geolens.domain.track.TrackPoint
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

    @Test fun walkingSummarySkipsPausesAndDoesNotBridgeSegments() {
        fun point(lon: Double, t: Long) = TrackPoint(0.0, lon, 1L, t * 1_000_000_000L, 1f)
        val (metres, seconds) = routeSummary(listOf(
            TrackSegment(0, listOf(point(179.999, 0), point(-179.999, 60))),
            TrackSegment(1, listOf(point(15.0, 610), point(15.001, 640))),
        ))
        assertEquals(333.59, metres, .1)
        assertEquals(90L, seconds)
        assertEquals(0.0 to 0L, routeSummary(emptyList()))
    }

    @Test fun panMaintainsMercatorScaleAndWrapsAtTheDateLine() {
        val start = MapProjection(0.0, 179.0, .001f)
        val moved = start.shifted(-start.east(-179.0), start.north(60.0))
        assertEquals(0f, moved.east(-179.0), .01f)
        assertEquals(0f, moved.north(60.0), .01f)
        assertEquals(.002f, moved.scale, .000001f)
        assertEquals(start.world, moved.world, .01)
    }

    @Test fun projectionUsesSameScaleForMarkerAndRuler() {
        val projection = MapProjection(0.0, 0.0, 2f)
        assertEquals(222.64f, projection.east(.001), .01f)
        assertEquals(222.64f, projection.north(.001), .01f)
        assertEquals(222.64f, MapProjection(0.0, 179.999, 1f).east(-179.999), .01f)
        assertTrue(projection.north(90.0).isFinite())
        assertEquals(0f, projection.east(0.0), 0f)
    }
}
