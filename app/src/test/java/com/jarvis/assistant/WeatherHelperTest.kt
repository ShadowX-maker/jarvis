package com.jarvis.assistant

import com.jarvis.assistant.tools.WeatherHelper
import org.junit.Assert.assertEquals
import org.junit.Test

class WeatherHelperTest {

    @Test
    fun mapsCommonWmoWeatherCodes() {
        assertEquals("Clear sky", WeatherHelper.describeWmoCode(0))
        assertEquals("Partly cloudy", WeatherHelper.describeWmoCode(2))
        assertEquals("Rain", WeatherHelper.describeWmoCode(63))
        assertEquals("Thunderstorm", WeatherHelper.describeWmoCode(95))
        assertEquals("Unknown", WeatherHelper.describeWmoCode(999))
    }
}
