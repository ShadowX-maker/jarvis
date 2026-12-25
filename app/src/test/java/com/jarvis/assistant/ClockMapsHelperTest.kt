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

    @Test
    fun getCurrentTime_formatsIstAndUtcFromSameEpoch() {
        // 2026-12-25T08:56:00Z -> 14:26 IST (+05:30)
        val epochMs = 1798188960000L
        val ist = java.util.TimeZone.getTimeZone("Asia/Kolkata")
        val utc = java.util.TimeZone.getTimeZone("UTC")

        val istJson = ClockMapsHelper.getCurrentTime(epochMs, ist)
        assertTrue(istJson.get("ok").asBoolean)
        assertEquals("2:26 PM", istJson.get("time_12h").asString)
        assertEquals("14:26", istJson.get("time_24h").asString)
        assertEquals("IST", istJson.get("timezone_name").asString)
        assertEquals("Asia/Kolkata", istJson.get("timezone_id").asString)
        assertEquals("UTC+05:30", istJson.get("utc_offset").asString)
        assertEquals("Friday", istJson.get("day_of_week").asString)

        val utcJson = ClockMapsHelper.getCurrentTime(epochMs, utc)
        assertEquals("8:56 AM", utcJson.get("time_12h").asString)
        assertEquals("08:56", utcJson.get("time_24h").asString)
        assertEquals("UTC+00:00", utcJson.get("utc_offset").asString)

        val banner = ClockMapsHelper.formatSessionStartTimestamp(epochMs, ist)
        assertTrue(banner.contains("2:26 PM IST"))
        assertTrue(banner.contains("Asia/Kolkata"))
        assertTrue(banner.contains("UTC+05:30"))
    }

    @Test
    fun formatUtcOffset_handlesPositiveZeroAndNegative() {
        assertEquals("UTC+05:30", ClockMapsHelper.formatUtcOffset(330 * 60_000))
        assertEquals("UTC+00:00", ClockMapsHelper.formatUtcOffset(0))
        assertEquals("UTC-05:00", ClockMapsHelper.formatUtcOffset(-300 * 60_000))
    }
}
