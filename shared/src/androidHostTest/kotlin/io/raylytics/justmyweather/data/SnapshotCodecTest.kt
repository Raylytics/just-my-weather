package io.raylytics.justmyweather.data

import io.raylytics.justmyweather.view.WeatherField
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.time.Instant

/**
 * Round-trip and robustness for the remembered reading's JSON. The failure this
 * guards is a launch-path crash: whatever is on disk, decoding must produce a
 * reading or a null, never an exception.
 */
class SnapshotCodecTest {
    private val entry =
        CachedSnapshot(
            snapshot =
                WeatherSnapshot(
                    locationLabel = "Louisville, KY",
                    temperatureF = 78.4,
                    conditions = "Mostly Cloudy",
                    windMph = 7.5,
                    precipitationIn = 0.02,
                    pressureInHg = 30.11,
                    observedAt = Instant.parse("2026-08-06T14:40:00Z"),
                    relativeHumidityPercent = 61.0,
                    windDirectionDegrees = 220.0,
                    dewpointF = 64.2,
                    visibilityMi = 10.0,
                ),
            latitude = 38.2527,
            longitude = -85.7585,
            savedAt = Instant.parse("2026-08-06T14:52:00Z"),
        )

    @Test
    fun `a full entry survives the round trip`() {
        assertEquals(entry, SnapshotCodec.decode(SnapshotCodec.encode(entry)))
    }

    @Test
    fun `the station survives the round trip, and a reading without one encodes as before`() {
        val named = entry.copy(snapshot = entry.snapshot.copy(stationId = "KNUQ", stationName = "Moffett Field"))
        val decoded = SnapshotCodec.decode(SnapshotCodec.encode(named))!!.snapshot
        assertEquals("KNUQ", decoded.stationId)
        assertEquals("Moffett Field", decoded.stationName)
        val plain = SnapshotCodec.encode(entry.copy(snapshot = entry.snapshot.copy(stationId = null)))
        assertFalse("station" in plain, plain)
    }

    @Test
    fun `a stand-in keeps the station it stands in for, and an ordinary reading encodes as before`() {
        val lastReport = Instant.parse("2026-12-07T05:30:00Z")
        val stale = StaleStation("KLOU", "Louisville, Bowman Field", lastReport)
        val stoodIn = entry.copy(snapshot = entry.snapshot.copy(fromForecast = true, staleStation = stale))
        val decoded = SnapshotCodec.decode(SnapshotCodec.encode(stoodIn))!!.snapshot
        assertEquals(stale, decoded.staleStation)
        assertEquals("NWS", decoded.forecastSource, "still NWS's forecast, not MET's, after a cold start")
        // Unreadable station: an id alone.
        val bare = entry.copy(snapshot = entry.snapshot.copy(staleStation = StaleStation("KLOU")))
        assertEquals(StaleStation("KLOU"), SnapshotCodec.decode(SnapshotCodec.encode(bare))!!.snapshot.staleStation)
        assertFalse("staleStation" in SnapshotCodec.encode(entry), "nothing new is written for an ordinary reading")
        assertNull(SnapshotCodec.decode(SnapshotCodec.encode(entry))!!.snapshot.staleStation)
    }

    @Test
    fun `the values lent by the forecast survive the round trip, and an ordinary reading encodes as before`() {
        val lent = setOf(WeatherField.CONDITIONS, WeatherField.DEW_POINT)
        val filled = entry.copy(snapshot = entry.snapshot.copy(forecastFields = lent))
        val raw = SnapshotCodec.encode(filled)
        assertTrue(""""forecastFields":["conditions","dew_point"]""" in raw, raw)
        assertEquals(lent, SnapshotCodec.decode(raw)!!.snapshot.forecastFields)
        assertFalse("forecastFields" in SnapshotCodec.encode(entry), "nothing new is written for an ordinary reading")
        // A key from a build that knows more fields is dropped, and costs nothing else.
        val newer = raw.replace(""""dew_point"""", """"uv_index"""")
        assertEquals(setOf(WeatherField.CONDITIONS), SnapshotCodec.decode(newer)!!.snapshot.forecastFields)
        assertEquals(78.4, SnapshotCodec.decode(newer)!!.snapshot.temperatureF)
    }

    @Test
    fun `feels-like survives the round trip and an older entry reads as absent`() {
        val hot = entry.copy(snapshot = entry.snapshot.copy(feelsLikeF = 101.5))
        assertEquals(101.5, SnapshotCodec.decode(SnapshotCodec.encode(hot))!!.snapshot.feelsLikeF)
        val older = SnapshotCodec.encode(hot).replace(",\"feelsLikeF\":101.5", "")
        assertNull(SnapshotCodec.decode(older)!!.snapshot.feelsLikeF)
        // Likewise the 0.4.1 fields: an entry from 0.4.0 reads with neither.
        val before041 = SnapshotCodec.encode(hot).replace(",\"dewpointF\":64.2,\"visibilityMi\":10.0", "")
        assertNull(SnapshotCodec.decode(before041)!!.snapshot.dewpointF)
        assertNull(SnapshotCodec.decode(before041)!!.snapshot.visibilityMi)
    }

    @Test
    fun `a forecast reading stays one across a cold start, and an older entry is an observation`() {
        val abroad = entry.copy(snapshot = entry.snapshot.copy(fromForecast = true))
        assertTrue(SnapshotCodec.decode(SnapshotCodec.encode(abroad))!!.snapshot.fromForecast)
        assertFalse(SnapshotCodec.decode(SnapshotCodec.encode(entry))!!.snapshot.fromForecast)
    }

    @Test
    fun `the fields a station omitted stay omitted`() {
        // A station that reports only a temperature must not come back with
        // zeroes standing in for wind, humidity or an observation time.
        val sparse =
            entry.copy(
                snapshot =
                    entry.snapshot.copy(
                        conditions = null,
                        windMph = null,
                        precipitationIn = null,
                        pressureInHg = null,
                        observedAt = null,
                        relativeHumidityPercent = null,
                        windDirectionDegrees = null,
                    ),
            )
        assertEquals(sparse, SnapshotCodec.decode(SnapshotCodec.encode(sparse)))
    }

    @Test
    fun `nothing, junk, and a half-written blob all decode to null`() {
        assertNull(SnapshotCodec.decode(null))
        assertNull(SnapshotCodec.decode(""))
        assertNull(SnapshotCodec.decode("not json"))
        assertNull(SnapshotCodec.decode("""{"latitude":38.25,"""))
        // Well-formed JSON missing a required field is still not a reading.
        assertNull(SnapshotCodec.decode("""{"latitude":38.25,"longitude":-85.75}"""))
    }
}
