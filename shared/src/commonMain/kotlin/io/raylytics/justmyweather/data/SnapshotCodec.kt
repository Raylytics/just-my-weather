package io.raylytics.justmyweather.data

import io.raylytics.justmyweather.view.WeatherField
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.time.Instant

/**
 * Pure JSON (de)serialisation for the remembered reading. Split from the
 * DataStore store so it tests on the JVM, exactly like [PointCacheCodec].
 *
 * Corrupt or half-written data decodes to null: a bad entry just means the
 * first paint falls back to the placeholder, never a crash on launch. Instants
 * travel as epoch millis rather than through a custom serialiser — one fewer
 * moving part in a file whose only job is to be boring.
 */
object SnapshotCodec {
    @Serializable
    private data class StoredSnapshot(
        val latitude: Double,
        val longitude: Double,
        val savedAtEpochMillis: Long,
        val locationLabel: String,
        val temperatureF: Double? = null,
        val conditions: String? = null,
        val windMph: Double? = null,
        val precipitationIn: Double? = null,
        val pressureInHg: Double? = null,
        val observedAtEpochMillis: Long? = null,
        val relativeHumidityPercent: Double? = null,
        val windDirectionDegrees: Double? = null,
        val feelsLikeF: Double? = null,
        val fromForecast: Boolean = false,
        val dewpointF: Double? = null,
        val visibilityMi: Double? = null,
        // Null is the default and so is never written: a reading with no
        // station encodes exactly as it did before these fields existed.
        val stationId: String? = null,
        val stationName: String? = null,
        // The nearest station a stand-in reading replaced (StaleStation);
        // all null, and so unwritten, for an ordinary reading.
        val staleStationId: String? = null,
        val staleStationName: String? = null,
        val staleStationLastReportEpochMillis: Long? = null,
        // The stable keys of the values lent by the forecast
        // (WeatherSnapshot.forecastFields); empty, and so unwritten, for an
        // ordinary reading.
        val forecastFields: List<String> = emptyList(),
    )

    private val json = Json { ignoreUnknownKeys = true }

    fun encode(entry: CachedSnapshot): String {
        val s = entry.snapshot
        return json.encodeToString(
            StoredSnapshot(
                latitude = entry.latitude,
                longitude = entry.longitude,
                savedAtEpochMillis = entry.savedAt.toEpochMilliseconds(),
                locationLabel = s.locationLabel,
                temperatureF = s.temperatureF,
                conditions = s.conditions,
                windMph = s.windMph,
                precipitationIn = s.precipitationIn,
                pressureInHg = s.pressureInHg,
                observedAtEpochMillis = s.observedAt?.toEpochMilliseconds(),
                relativeHumidityPercent = s.relativeHumidityPercent,
                windDirectionDegrees = s.windDirectionDegrees,
                feelsLikeF = s.feelsLikeF,
                fromForecast = s.fromForecast,
                dewpointF = s.dewpointF,
                visibilityMi = s.visibilityMi,
                stationId = s.stationId,
                stationName = s.stationName,
                staleStationId = s.staleStation?.id,
                staleStationName = s.staleStation?.name,
                staleStationLastReportEpochMillis = s.staleStation?.lastReportAt?.toEpochMilliseconds(),
                forecastFields = WeatherField.entries.filter { it in s.forecastFields }.map { it.key },
            ),
        )
    }

    fun decode(raw: String?): CachedSnapshot? {
        if (raw.isNullOrBlank()) return null
        val stored = runCatching { json.decodeFromString<StoredSnapshot>(raw) }.getOrNull() ?: return null
        return CachedSnapshot(
            snapshot =
                WeatherSnapshot(
                    locationLabel = stored.locationLabel,
                    temperatureF = stored.temperatureF,
                    conditions = stored.conditions,
                    windMph = stored.windMph,
                    precipitationIn = stored.precipitationIn,
                    pressureInHg = stored.pressureInHg,
                    observedAt = stored.observedAtEpochMillis?.let(Instant::fromEpochMilliseconds),
                    relativeHumidityPercent = stored.relativeHumidityPercent,
                    windDirectionDegrees = stored.windDirectionDegrees,
                    feelsLikeF = stored.feelsLikeF,
                    fromForecast = stored.fromForecast,
                    // A key this build does not know is dropped, not fatal.
                    forecastFields = WeatherField.entries.filter { it.key in stored.forecastFields }.toSet(),
                    dewpointF = stored.dewpointF,
                    visibilityMi = stored.visibilityMi,
                    stationId = stored.stationId,
                    stationName = stored.stationName,
                    staleStation =
                        stored.staleStationId?.let { id ->
                            StaleStation(
                                id = id,
                                name = stored.staleStationName,
                                lastReportAt =
                                    stored.staleStationLastReportEpochMillis?.let(Instant::fromEpochMilliseconds),
                            )
                        },
                ),
            latitude = stored.latitude,
            longitude = stored.longitude,
            savedAt = Instant.fromEpochMilliseconds(stored.savedAtEpochMillis),
        )
    }
}
