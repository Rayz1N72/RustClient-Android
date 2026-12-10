package org.levimc.launcher.core.rustclient

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.levimc.launcher.rust.RustCore

class RustArmorHudTest {
    private fun slot(slot: Int, itemId: Int, damage: Int, max: Int) =
        RustCore.ArmorSlotValue(slot, itemId, damage, max)

    @Test
    fun materialAndSlotMappingCoversEveryArmorFamily() {
        assertEquals(0, RustArmorHudLogic.materialOf(298))
        assertEquals(4, RustArmorHudLogic.materialOf(311))
        assertEquals(5, RustArmorHudLogic.materialOf(750))
        assertEquals(6, RustArmorHudLogic.materialOf(469))
        assertEquals(7, RustArmorHudLogic.materialOf(444))
        assertEquals(-1, RustArmorHudLogic.materialOf(1))
        assertEquals(0, RustArmorHudLogic.slotOf(310))
        assertEquals(1, RustArmorHudLogic.slotOf(444))
        assertEquals(2, RustArmorHudLogic.slotOf(750))
        assertEquals(3, RustArmorHudLogic.slotOf(317))
    }

    @Test
    fun armorPointsMatchVanillaDefenseValues() {
        assertEquals(20, RustArmorHudLogic.totalPoints(listOf(
            slot(0, 310, 0, 363), slot(1, 311, 0, 528), slot(2, 312, 0, 495), slot(3, 313, 0, 429)
        )))
        assertEquals(20, RustArmorHudLogic.totalPoints(listOf(
            slot(0, 748, 0, 407), slot(1, 749, 0, 592), slot(2, 750, 0, 555), slot(3, 751, 0, 480)
        )))
        assertEquals(15, RustArmorHudLogic.totalPoints(listOf(
            slot(0, 306, 0, 165), slot(1, 307, 0, 240), slot(2, 308, 0, 225), slot(3, 309, 0, 195)
        )))
        assertEquals(2, RustArmorHudLogic.armorPoints(469))
        assertEquals(0, RustArmorHudLogic.armorPoints(444))
        assertEquals(0, RustArmorHudLogic.armorPoints(0))
    }

    @Test
    fun durabilityMathIsClampedAndFormatted() {
        assertEquals(312, RustArmorHudLogic.remaining(95, 407))
        assertEquals(0, RustArmorHudLogic.remaining(500, 407))
        assertEquals(77, RustArmorHudLogic.percent(95, 407))
        assertEquals(0, RustArmorHudLogic.percent(0, 0))
        assertEquals("312/407", RustArmorHudLogic.formatDurability("number", 95, 407))
        assertEquals("77%", RustArmorHudLogic.formatDurability("percent", 95, 407))
        assertEquals("312/407 · 77%", RustArmorHudLogic.formatDurability("both", 95, 407))
        assertEquals("", RustArmorHudLogic.formatDurability("bar", 95, 407))
        assertEquals("", RustArmorHudLogic.formatDurability("none", 95, 407))
        assertEquals("", RustArmorHudLogic.formatDurability("number", 0, 0))
    }

    @Test
    fun lowDurabilityWarningUsesThreshold() {
        assertTrue(RustArmorHudLogic.isLow(380, 407, 20))
        assertFalse(RustArmorHudLogic.isLow(100, 407, 20))
        assertFalse(RustArmorHudLogic.isLow(0, 0, 20))
    }

    @Test
    fun slotOrderingAndEmptyFiltering() {
        val slots = listOf(slot(0, 310, 0, 363), slot(1, 0, 0, 0), slot(2, 312, 0, 495), slot(3, 0, 0, 0))
        val helmetFirst = RustArmorHudLogic.orderedSlots(slots, "helmet_first", false)
        assertEquals(listOf(0, 1, 2, 3), helmetFirst.map { it.slot })
        val bootsFirst = RustArmorHudLogic.orderedSlots(slots, "boots_first", false)
        assertEquals(listOf(3, 2, 1, 0), bootsFirst.map { it.slot })
        val onlyEquipped = RustArmorHudLogic.orderedSlots(slots, "helmet_first", true)
        assertEquals(listOf(0, 2), onlyEquipped.map { it.slot })
    }
}
