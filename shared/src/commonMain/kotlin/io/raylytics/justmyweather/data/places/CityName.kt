package io.raylytics.justmyweather.data.places

/**
 * The city's everyday name, from the legal one the Census gives a city that
 * merged with its county: "Louisville/Jefferson County metro government
 * (balance)" is Louisville. NWS names a point with those legal names as they
 * stand, and nobody calls the place they live in that.
 *
 * Every other name comes back unchanged. A hyphen alone proves nothing
 * (Winston-Salem, Wilkes-Barre), so a name is cut at one only when a county
 * follows it. scripts/build-gazetteer.sh has the same rule for the bundled
 * places.
 */
internal fun everydayCityName(legalName: String): String {
    val name =
        legalName
            .replace(BALANCE, "")
            .replace(GOVERNMENT, "")
            // Lower case is the legal type ("Indianapolis city"); a capital is
            // part of the name ("Kansas City").
            .removeSuffix(" city")
            .trim()
    return NO_COUNTY_IN_NAME[name] ?: CITY_AND_COUNTY.find(name)?.groupValues?.get(1) ?: name
}

private val BALANCE = Regex("\\s*\\(balance\\)$")
private val GOVERNMENT = Regex("\\s+(metro|metropolitan|unified|consolidated|urban county)(\\s+government)?$")
private val CITY_AND_COUNTY = Regex("^(.+?)(?:/|-|, ).+ County$")

/** Merged cities whose names do not say "County", so no rule can tell them
 * from a name that really has a hyphen, and the Census's name for Honolulu. */
private val NO_COUNTY_IN_NAME =
    mapOf(
        "Butte-Silver Bow" to "Butte",
        "Lexington-Fayette" to "Lexington",
        "Nashville-Davidson" to "Nashville",
        "Urban Honolulu" to "Honolulu",
    )
