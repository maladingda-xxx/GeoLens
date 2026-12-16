package com.example.geolens.data.location

import com.example.geolens.domain.Coordinates
import org.junit.Assert.*
import org.junit.Test

class FieldDataTest {
    @Test fun coordinatesAndSearch() {
        val p = Park("石林", "Shilin", Coordinates(24.779,103.373), listOf("岩溶"), "")
        assertTrue(p.matches("shi"))
        assertTrue(p.matches("石林"))
        assertTrue(p.matches("岩溶"))
        assertEquals(0.0, p.distanceKm(p.point), .001)
        assertEquals(111.195, p.distanceKm(Coordinates(25.779,103.373)), .01)
    }

    @Test fun nineByNineGridWrapsAndObscuresExactCoordinate() {
        val grid = FieldNetwork.reliefGrid(Coordinates(29.342,179.999))
        assertEquals(81, grid.distinct().size)
        assertEquals(29.34, grid[40].latitude, .0001)
        assertTrue(grid.any { it.longitude < -179 })
        assertTrue(grid.any { it.longitude > 179 })
        val payload = """{"elevation":[""" + (0..80).joinToString(",") + "]}"
        assertEquals(80.0, FieldNetwork.parseRelief(payload).heights.last(), .001)
        assertTrue(runCatching { FieldNetwork.parseRelief("""{"elevation":[null]}""") }.isFailure)
    }

    @Test fun weatherUsesServiceTimestamp() {
        val weather = FieldNetwork.parseWeather("""{"current":{"time":1797231600,"temperature_2m":-0.3,"wind_speed_10m":13.9}}""")
        assertEquals(1797231600000L, weather.observedAt)
        assertEquals(-.3, weather.celsius, .01)
        assertTrue(runCatching { FieldNetwork.parseWeather("{}") }.isFailure)
    }
}
