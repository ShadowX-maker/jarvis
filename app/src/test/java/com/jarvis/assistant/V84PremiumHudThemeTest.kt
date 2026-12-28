package com.jarvis.assistant

import com.jarvis.assistant.ui.theme.FridayThemeId
import com.jarvis.assistant.ui.theme.fridayColorsFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class V84PremiumHudThemeTest {

    @Test
    fun allSixThemes_produceValidDistinctPalettesForGlassHud() {
        val ids = FridayThemeId.values()
        assertEquals(6, ids.size)

        val backgrounds = mutableSetOf<Long>()
        ids.forEach { id ->
            val ext = fridayColorsFor(id)
            val pal = ext.toJarvisPalette()
            assertNotEquals("Background and surfaceVariant should differ for $id", pal.background, pal.surfaceVariant)
            assertNotEquals("Primary text and background should contrast for $id", pal.primary, pal.background)
            backgrounds.add(pal.background.value.toLong())
        }
        assertTrue("Expected distinct theme backgrounds, got ${backgrounds.size}", backgrounds.size >= 5)
    }

    @Test
    fun lightAndDarkFlags_matchExpectedCuratedThemes() {
        assertTrue(fridayColorsFor(FridayThemeId.ARCTIC_LIGHT).isLight)
        assertFalse(fridayColorsFor(FridayThemeId.OBSIDIAN_CRIMSON).isLight)
        assertFalse(fridayColorsFor(FridayThemeId.MIDNIGHT_BLUE).isLight)
        assertFalse(fridayColorsFor(FridayThemeId.AMOLED_PURE).isLight)
        assertFalse(fridayColorsFor(FridayThemeId.EMERALD_CYBER).isLight)
        assertFalse(fridayColorsFor(FridayThemeId.ROYAL_SLATE).isLight)
    }
}
