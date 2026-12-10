package org.levimc.launcher.core.rustclient

import org.levimc.launcher.rust.RustCore

/**
 * Sample armor used by the ClickGUI preview card so every visual setting can be
 * inspected without launching Minecraft.
 *
 * The in-game HUD uses the same loadout through the Rust preview mode; this
 * object only exists to keep the settings preview visible when the user has
 * turned the in-game demo data off.
 */
internal object ArmorHudPreview {
    const val DEFAULT_ACCENT = 0xFF8B5CF6.toInt()
    const val DEFAULT_LOW = 0xFFFF5A5A.toInt()
    const val DEFAULT_MID = 0xFFFFC857.toInt()
    const val DEFAULT_EMPTY = 0xFF3A3350.toInt()

    fun settings(): RustCore.ArmorSettings = RustCore.ArmorSettings(
        layout = "vertical",
        showNames = true,
        showBar = true,
        showPercent = true,
        showPoints = true,
        showEmpty = true,
        showBackground = true,
        showBorder = true,
        reverse = false,
        preview = true,
        spacing = 6,
        iconSize = 22,
        barHeight = 4,
        textScale = 100,
        opacity = 85,
        accent = DEFAULT_ACCENT,
        low = DEFAULT_LOW,
        mid = DEFAULT_MID,
        empty = DEFAULT_EMPTY
    )

    fun state(): RustCore.ArmorState = state(settings())

    fun state(settings: RustCore.ArmorSettings): RustCore.ArmorState {
        val pieces = listOf(
            piece("helmet", "Helmet", "Netherite Helmet", 407, 481, 3, 0xFF8A6A9EL.toInt()),
            piece("chestplate", "Chestplate", "Diamond Chestplate", 528, 528, 8, 0xFF6EE7E0L.toInt()),
            piece("leggings", "Leggings", "Iron Leggings", 123, 225, 5, 0xFFD8DEE9L.toInt()),
            piece("boots", "Boots", "Leather Boots", 42, 65, 1, 0xFFB5764AL.toInt())
        )
        val ordered = if (settings.reverse) pieces.reversed() else pieces
        val visible = if (settings.showEmpty) ordered else ordered.filter { it.present }
        val present = visible.filter { it.present }
        val points = present.sumOf { it.protection }
        val durability = if (present.isEmpty()) 0
        else present.sumOf { it.percent } / present.size
        return RustCore.ArmorState(
            source = "preview",
            slots = visible,
            points = points,
            durability = durability,
            settings = settings
        )
    }


    private fun piece(
        slot: String,
        label: String,
        name: String,
        durability: Int,
        maxDurability: Int,
        protection: Int,
        tint: Int
    ) = RustCore.ArmorSlotState(
        slot = slot,
        label = label,
        name = name,
        present = true,
        durability = durability,
        maxDurability = maxDurability,
        percent = if (maxDurability == 0) 0
        else (durability * 100.0 / maxDurability).toInt(),
        protection = protection,
        tint = tint
    )
}