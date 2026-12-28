package com.velo.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ColdBootInvariantsTest {

    private fun getProjectRoot(): File {
        return File(".").canonicalFile.let {
            if (it.name == "app" || it.name == "wear") it.parentFile else it
        }
    }

    @Test
    fun applicationDoesNotInitializeMapLibreOnColdBoot() {
        val appFile = File(getProjectRoot(), "app/src/main/java/com/velo/app/VeloApplication.kt")
        val content = appFile.readText()
        assertFalse(
            "VeloApplication must not eagerly call MapLibre.getInstance during cold boot",
            content.contains("MapLibre.getInstance")
        )
    }

    @Test
    fun mapCanvasLazilyInitializesMapLibre() {
        val canvasFile = File(getProjectRoot(), "app/src/main/java/com/velo/app/ui/map/VeloMapLibreCanvas.kt")
        val content = canvasFile.readText()
        assertTrue(
            "VeloMapLibreCanvas must lazily call MapLibre.getInstance before creating MapView",
            content.contains("MapLibre.getInstance")
        )
    }

    @Test
    fun viewModelDoesNotQueryHealthConnectAvailabilitySynchronously() {
        val vmFile = File(getProjectRoot(), "app/src/main/java/com/velo/app/viewmodel/RideViewModel.kt")
        val content = vmFile.readText()
        assertFalse(
            "RideViewModel must not call healthConnectManager.getAvailability() in property initializer",
            content.contains("MutableStateFlow(healthConnectManager.getAvailability())")
        )
    }

    @Test
    fun themeCachesTypographySingleton() {
        val themeFile = File(getProjectRoot(), "app/src/main/java/com/velo/app/ui/theme/Theme.kt")
        val content = themeFile.readText()
        assertTrue(
            "Theme.kt must cache VeloExpressiveTypography as a lazy singleton",
            content.contains("CachedVeloExpressiveTypography")
        )
    }
}
