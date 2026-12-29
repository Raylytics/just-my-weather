package io.raylytics.justmyweather.data.places

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** The legal names are as api.weather.gov sent them on 2026-12-29. */
class CityNameTest {
    @Test
    fun `a city merged with its county goes by the city's name`() {
        val everyday =
            mapOf(
                "Louisville/Jefferson County metro government (balance)" to "Louisville",
                "Nashville-Davidson metropolitan government (balance)" to "Nashville",
                "Athens-Clarke County unified government (balance)" to "Athens",
                "Augusta-Richmond County consolidated government (balance)" to "Augusta",
                "Indianapolis city (balance)" to "Indianapolis",
                "Hartsville/Trousdale County" to "Hartsville",
                "Lynchburg, Moore County" to "Lynchburg",
                "Macon-Bibb County" to "Macon",
                "Anaconda-Deer Lodge County" to "Anaconda",
                "Lexington-Fayette" to "Lexington",
                "Urban Honolulu" to "Honolulu",
            )
        for ((legal, city) in everyday) assertEquals(city, everydayCityName(legal))
    }

    @Test
    fun `an ordinary name is left alone`() {
        val names =
            listOf(
                "Louisville", "New York", "Kansas City", "Winston-Salem", "Wilkes-Barre", "Helena-West Helena",
                "Government Camp", "County Line", "Echols County", "Islamorada, Village of Islands",
            )
        for (name in names) assertEquals(name, everydayCityName(name))
    }
}
