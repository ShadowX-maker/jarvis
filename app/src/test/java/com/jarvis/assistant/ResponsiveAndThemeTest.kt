package com.jarvis.assistant

import com.jarvis.assistant.ui.responsive.FridayWindowClass
import com.jarvis.assistant.ui.responsive.computeFridayDimens
import com.jarvis.assistant.ui.theme.FridayThemeId
import com.jarvis.assistant.ui.theme.fridayColorsFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ResponsiveAndThemeTest {

    @Test
    fun computeFridayDimens_adaptsAcrossCompactMediumAndExpanded() {
        val compact = computeFridayDimens(320, 640)
        assertEquals(FridayWindowClass.COMPACT, compact.windowClass)
        assertTrue(compact.orbSize.value in 170f..220f)
        assertTrue(compact.horizontalPadding.value == 12f)

        val medium = computeFridayDimens(412, 915)
        assertEquals(FridayWindowClass.MEDIUM, medium.windowClass)
        assertTrue(medium.orbSize.value in 180f..300f)

        val expanded = computeFridayDimens(800, 1280)
        assertEquals(FridayWindowClass.EXPANDED, expanded.windowClass)
        assertEquals(300f, expanded.orbSize.value, 0.5f)
        assertEquals(28f, expanded.horizontalPadding.value, 0.1f)
    }

    @Test
    fun allSixThemes_produceValidPalettesAndLightFlag() {
        assertEquals(6, FridayThemeId.entries.size)
        FridayThemeId.entries.forEach { id ->
            val ext = fridayColorsFor(id)
            val mat = ext.toMaterialColorScheme()
            val legacy = ext.toJarvisPalette()
            assertEquals(ext.isLight, !legacy.isDark)
            assertEquals(ext.primary, mat.primary)
            assertEquals(ext.background, legacy.background)
        }
        assertTrue(fridayColorsFor(FridayThemeId.ARCTIC_LIGHT).isLight)
        assertFalse(fridayColorsFor(FridayThemeId.OBSIDIAN_CRIMSON).isLight)
        assertFalse(fridayColorsFor(FridayThemeId.AMOLED_PURE).isLight)
        assertEquals(FridayThemeId.OBSIDIAN_CRIMSON, FridayThemeId.fromName("unknown_theme"))
    }
}
