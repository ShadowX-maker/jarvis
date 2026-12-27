package com.jarvis.assistant.ui.theme

/**
 * Curated multi-theme registry for F.R.I.D.A.Y. supporting dark HUD, clean daylight,
 * true OLED battery-saver, cyber terminal, and minimal slate palettes.
 */
enum class FridayThemeId(
    val displayName: String,
    val subtitle: String,
    val isLight: Boolean
) {
    OBSIDIAN_CRIMSON("Obsidian Crimson", "Stark F.R.I.D.A.Y. HUD", isLight = false),
    ARCTIC_LIGHT("Arctic Light", "Clean White · Daylight", isLight = true),
    MIDNIGHT_BLUE("Midnight Blue", "J.A.R.V.I.S. Arc Reactor", isLight = false),
    AMOLED_PURE("AMOLED Pure", "Battery-Saver True Black", isLight = false),
    EMERALD_CYBER("Emerald Cyber", "Hacker / Terminal", isLight = false),
    ROYAL_SLATE("Royal Slate", "Minimal Premium Purple", isLight = false);

    companion object {
        fun fromName(raw: String?): FridayThemeId =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: OBSIDIAN_CRIMSON
    }
}
