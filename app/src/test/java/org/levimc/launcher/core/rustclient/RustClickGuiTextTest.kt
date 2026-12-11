package org.levimc.launcher.core.rustclient

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RustClickGuiTextTest {
    @Test
    fun everyCoreModuleHasLocalizedNameAndDescriptionResources() {
        val moduleIds = listOf(
            "fps", "cps", "reach", "ping", "coords", "auto_sprint", "zoom", "snaplook",
            "camera_perspective", "quick_drop", "fps_unlocker", "config_autosave"
        )

        moduleIds.forEach { moduleId ->
            assertNotEquals(0, RustClickGuiText.moduleNameResource(moduleId))
            assertNotEquals(0, RustClickGuiText.moduleDescriptionResource(moduleId))
        }
        assertEquals(0, RustClickGuiText.moduleNameResource("unknown"))
    }

    @Test
    fun searchMatchesLocalizedNamesEnglishFallbackAndModuleIds() {
        assertTrue(RustClickGuiText.matches("koşu", "auto_sprint", "Otomatik Koşu", "İleri giderken koşar", "Auto Sprint", "Sprints automatically"))
        assertTrue(RustClickGuiText.matches("sprints", "auto_sprint", "Otomatik Koşu", "İleri giderken koşar", "Auto Sprint", "Sprints automatically"))
        assertTrue(RustClickGuiText.matches("camera_", "camera_perspective", "Kamera Açısı", "Bakış açısını değiştirir", "Camera Perspective", "Cycles views"))
        assertFalse(RustClickGuiText.matches("not found", "fps", "FPS Sayacı", "Gerçek kare hızını gösterir", "FPS Counter", "Shows frame rate"))
    }

}
