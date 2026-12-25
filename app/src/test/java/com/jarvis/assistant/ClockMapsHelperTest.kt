package com.jarvis.assistant

import com.jarvis.assistant.tools.ClockMapsHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class ClockMapsHelperTest {

    @Test
    fun parseAlarmDays_mapsAndDeduplicatesWeekdays() {
        val parsed = ClockMapsHelper.parseAlarmDays(
            listOf("mon", "Tuesday", "FRI", "mon", "invalid", "Sunday")
        )
        assertEquals(
            arrayListOf(Calendar.MONDAY, Calendar.TUESDAY, Calendar.FRIDAY, Calendar.SUNDAY),
            parsed
        )
    }

    @Test
    fun normalizeDayLabels_returnsUppercaseThreeLetterTokens() {
        val labels = ClockMapsHelper.normalizeDayLabels(listOf("monday", "Wed", "fri", "WED", "xyz"))
        assertEquals(listOf("MON", "WED", "FRI"), labels)
    }

    @Test
    fun normalizeTravelMode_supportsTwoWheelerAndAliases() {
        assertEquals("two_wheeler", ClockMapsHelper.normalizeTravelMode("two-wheeler"))
        assertEquals("two_wheeler", ClockMapsHelper.normalizeTravelMode("scooter"))
        assertEquals("walking", ClockMapsHelper.normalizeTravelMode("walk"))
        assertEquals("transit", ClockMapsHelper.normalizeTravelMode("metro"))
        assertEquals("driving", ClockMapsHelper.normalizeTravelMode(null))
        assertEquals("driving", ClockMapsHelper.normalizeTravelMode("rocket"))
    }

    @Test
    fun buildNavigationUri_includesModeAndAvoidFlags() {
        val uri = ClockMapsHelper.buildNavigationUri(
            destination = "Ahmedabad Railway Station",
            travelMode = "two_wheeler",
            avoidTolls = true,
            avoidHighways = true
        )
        assertEquals(
            "google.navigation:q=Ahmedabad%20Railway%20Station&mode=l&avoid=th",
            uri
        )
    }

    @Test
    fun buildDirectionsUrl_omitsCurrentLocationOriginAndKeepsExplicitOrigin() {
        val currentOriginUrl = ClockMapsHelper.buildDirectionsUrl(
            origin = "current_location",
            destination = "Sabarmati Ashram",
            travelMode = "driving",
            avoidTolls = true,
            avoidHighways = false,
            startNavigation = true
        )
        assertFalse(currentOriginUrl.contains("&origin="))
        assertTrue(currentOriginUrl.contains("destination=Sabarmati%20Ashram"))
        assertTrue(currentOriginUrl.contains("travelmode=driving"))
        assertTrue(currentOriginUrl.contains("avoid=tolls"))
        assertTrue(currentOriginUrl.contains("dir_action=navigate"))

        val explicitOriginUrl = ClockMapsHelper.buildDirectionsUrl(
            origin = "Navrangpura",
            destination = "Sardar Patel Airport",
            travelMode = "transit",
            avoidTolls = false,
            avoidHighways = false,
            startNavigation = false
        )
        assertTrue(explicitOriginUrl.contains("&origin=Navrangpura"))
        assertTrue(explicitOriginUrl.contains("&travelmode=transit"))
        assertFalse(explicitOriginUrl.contains("dir_action=navigate"))
    }

    @Test
    fun searchUris_encodeSpacesCleanly() {
        assertEquals(
            "geo:0,0?q=petrol%20pump%20near%20me",
            ClockMapsHelper.buildGeoSearchUri("petrol pump near me")
        )
        assertEquals(
            "https://www.google.com/maps/search/?api=1&query=24%20hour%20pharmacy",
            ClockMapsHelper.buildSearchPlaceUrl("24 hour pharmacy")
        )
    }

    @Test
    fun formatAreaSummary_deduplicatesAndSkipsBlanks() {
        val summary = ClockMapsHelper.formatAreaSummary("Navrangpura", "Ahmedabad", "Gujarat", "India")
        assertEquals("Navrangpura, Ahmedabad, Gujarat, India", summary)

        val deduped = ClockMapsHelper.formatAreaSummary("Surat", "Surat", " ", "India")
        assertEquals("Surat, India", deduped)
    }
}
