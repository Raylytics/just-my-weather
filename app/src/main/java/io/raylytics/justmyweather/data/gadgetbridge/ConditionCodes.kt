package io.raylytics.justmyweather.data.gadgetbridge

/*
 * NWS plain-language conditions → OpenWeatherMap condition codes.
 *
 * Gadgetbridge's WeatherSpec.currentConditionCode is an OpenWeatherMap code,
 * not anything NWS produces: watches and watch faces switch icons on it. NWS
 * gives us `textDescription` ("Mostly Cloudy", "Light Rain"), so something has
 * to translate, and that translation is the least certain part of this feature
 * — hence its own file and its own tests.
 *
 * Codes verified against openweathermap.org/weather-conditions (2026-08-02):
 * 800 clear, 801/802/803/804 increasing cloud cover, 5xx rain, 3xx drizzle,
 * 2xx thunderstorm, 6xx snow, 7xx atmosphere (mist/fog/haze/smoke).
 *
 * Two deliberate choices:
 *
 * 1. Matching is on lowercased substrings, most specific first, because NWS
 *    composes descriptions ("Light Rain Fog/Mist", "Thunderstorm in Vicinity")
 *    rather than drawing from a closed vocabulary. A first-match-wins ordered
 *    list is legible and debuggable; a regex soup would not be.
 * 2. Unmapped text returns null from [openWeatherMapCodeFor], which stays
 *    honest about what the table covers, but the payload never goes out
 *    without a code ([conditionCodeFor]). It cannot: Gadgetbridge has no
 *    "unknown" either. Its receiver reads a missing code as 0, and its
 *    Bangle.js link (BangleJSDeviceSupport.conditionCodeMapping, read
 *    2026-12-03) looks 0 up in the thunderstorm list, does not find it and
 *    writes byte 255. The watch's weather library decodes that byte as
 *    group 7 of a seven-group table (0 to 6) and fails on the lookup, which
 *    loses the whole reply: one unmapped hour and the watch shows no
 *    forecast at all. A plausible middle code is the lesser error.
 */

/**
 * Ordered most-specific-first: "freezing rain" must be tested before "rain",
 * and "thunderstorm" before either, or a compound description resolves to the
 * blander code. Order is the correctness property here, not an accident.
 */
private val CONDITION_CODES: List<Pair<String, Int>> =
    listOf(
        // Severe first — these outrank any precipitation word they contain.
        "tornado" to 781,
        "squall" to 771,
        "funnel cloud" to 781,
        // Thunderstorms outrank the rain/drizzle they usually mention.
        "thunderstorm" to 211,
        "thunder" to 211,
        // Freezing/frozen precipitation before plain rain.
        "freezing rain" to 511,
        "freezing drizzle" to 511,
        "ice pellets" to 611,
        "sleet" to 611,
        "hail" to 611,
        // Mixed precipitation BEFORE the snow block. "Rain and Snow" contains
        // "snow", so with these below it the bare entry won and 616 was
        // unreachable — the exact compound-description collapse this file's
        // header warns about, missed because the tests covered ordering for
        // cloud cover and thunderstorms but not for mixes.
        "rain and snow" to 616,
        "snow and rain" to 616,
        "wintry mix" to 616,
        "blizzard" to 602,
        "heavy snow" to 602,
        "light snow" to 600,
        "flurries" to 600,
        "snow" to 601,
        // Showers before steady rain: NWS says "Rain Showers" for convective.
        "heavy rain" to 502,
        "light rain" to 500,
        "rain shower" to 521,
        "showers" to 521,
        "rain" to 501,
        "drizzle" to 301,
        // Obscurations. "fog/mist" is a single NWS token, so fog wins.
        "fog" to 741,
        "mist" to 701,
        "haze" to 721,
        "smoke" to 711,
        "volcanic ash" to 762,
        "dust" to 761,
        "sand" to 751,
        // Cloud cover, densest first so "mostly cloudy" can't match "cloudy"
        // and lose the distinction between 803 and 804.
        "overcast" to 804,
        "mostly cloudy" to 803,
        "partly cloudy" to 802,
        "partly sunny" to 802,
        "mostly sunny" to 801,
        "mostly clear" to 801,
        "few clouds" to 801,
        "scattered clouds" to 802,
        "broken clouds" to 803,
        "cloudy" to 804,
        // "Increasing Clouds", "Decreasing Clouds": a sky in between.
        "clouds" to 802,
        "clear" to 800,
        "sunny" to 800,
        "fair" to 800,
        // Last, because frost says nothing about the sky: any phrase above
        // that does ("Mostly Cloudy then Patchy Frost") has already won.
        // Alone it is a clear, still night, which is when frost forms.
        "frost" to 800,
    )

/** Every code the table can answer with, for the test that holds each one
 * to what Gadgetbridge's Bangle.js link can encode. */
internal val MAPPED_CONDITION_CODES: Set<Int> = CONDITION_CODES.map { it.second }.toSet()

/**
 * What a slot carries when its text maps to nothing: scattered clouds, the
 * middle of the sky codes and the least likely to read as a claim. See
 * choice 2 in the file comment for why there must be one.
 */
const val UNKNOWN_CONDITION_CODE = 802

/** The code a payload slot sends for [conditions]: the table's answer, or
 * [UNKNOWN_CONDITION_CODE]. Never absent. */
fun conditionCodeFor(conditions: String?): Int = openWeatherMapCodeFor(conditions) ?: UNKNOWN_CONDITION_CODE

/**
 * The OpenWeatherMap condition code for an NWS description, or null when
 * nothing matches. Null is a real answer about the table; what the payload
 * does with it is [conditionCodeFor]'s business.
 */
fun openWeatherMapCodeFor(conditions: String?): Int? {
    val text = conditions?.trim()?.lowercase().orEmpty()
    if (text.isEmpty()) return null
    return CONDITION_CODES.firstOrNull { (needle, _) -> text.contains(needle) }?.second
}
