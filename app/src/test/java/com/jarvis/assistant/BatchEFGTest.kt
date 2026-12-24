package com.jarvis.assistant

import com.jarvis.assistant.data.JarvisMemoryStore.MemoryCategory
import com.jarvis.assistant.data.JarvisSkillScheduleStore
import com.jarvis.assistant.tools.OfflineCommandRouter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class BatchEFGTest {

    @Test
    fun memoryCategoryParsesKnownAndDefaultsToGeneral() {
        assertEquals(MemoryCategory.PROJECT, MemoryCategory.fromRaw("Project"))
        assertEquals(MemoryCategory.GOAL, MemoryCategory.fromRaw("goal"))
        assertEquals(MemoryCategory.GENERAL, MemoryCategory.fromRaw("unknown_cat"))
        assertEquals(MemoryCategory.GENERAL, MemoryCategory.fromRaw(null))
    }

    @Test
    fun scheduleDaysMaskParsesAndFormatsCorrectly() {
        assertEquals(JarvisSkillScheduleStore.MASK_DAILY, JarvisSkillScheduleStore.parseDaysMask("daily"))
        assertEquals(JarvisSkillScheduleStore.MASK_WEEKDAYS, JarvisSkillScheduleStore.parseDaysMask("weekdays"))
        assertEquals("Mon–Fri", JarvisSkillScheduleStore.formatDaysMask(JarvisSkillScheduleStore.MASK_WEEKDAYS))
        val mwf = JarvisSkillScheduleStore.parseDaysMask("mon,wed,fri")
        assertEquals("Mon, Wed, Fri", JarvisSkillScheduleStore.formatDaysMask(mwf))
    }

    @Test
    fun nextTriggerAlwaysReturnsFutureMatchingTimestamp() {
        val now = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 24, 10, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val next = JarvisSkillScheduleStore.computeNextTriggerMs(
            hour = 9,
            minute = 0,
            daysMask = JarvisSkillScheduleStore.MASK_DAILY,
            nowMs = now
        )
        assertNotNull(next)
        assertTrue(next!! > now)
    }

    @Test
    fun offlineCommandRouterParsesLocalToolsSafely() {
        assertEquals("set_flashlight", OfflineCommandRouter.parse("flashlight on")?.tool)
        assertEquals(true, OfflineCommandRouter.parse("torch on")?.args?.get("on")?.asBoolean)
        assertEquals(false, OfflineCommandRouter.parse("flashlight off")?.args?.get("on")?.asBoolean)
        assertEquals(40, OfflineCommandRouter.parse("volume to 40")?.args?.get("percent")?.asInt)
        assertEquals(300, OfflineCommandRouter.parse("timer 5 min")?.args?.get("seconds")?.asInt)
        assertEquals("get_device_status", OfflineCommandRouter.parse("battery status")?.tool)
        assertEquals("run_routine", OfflineCommandRouter.parse("study mode")?.tool)
        assertEquals("run_skill", OfflineCommandRouter.parse("run skill college mode")?.tool)
        assertEquals("open_app", OfflineCommandRouter.parse("open youtube")?.tool)
        assertEquals("get_daily_digest", OfflineCommandRouter.parse("daily digest")?.tool)
        // Must never guess or auto-send unknown / messaging text.
        assertNull(OfflineCommandRouter.parse("send whatsapp to mom hi"))
        assertNull(OfflineCommandRouter.parse("tell me a joke about physics"))
    }
}
