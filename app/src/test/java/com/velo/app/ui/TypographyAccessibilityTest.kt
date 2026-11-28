package com.velo.app.ui

import com.velo.app.ui.theme.veloExpressiveTypography
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class TypographyAccessibilityTest {

    @Test
    fun allUiFilesRespectMinimum14SpFontSizeFloor() {
        val uiRoot = listOf(
            File("src/main/java/com/velo/app/ui"),
            File("app/src/main/java/com/velo/app/ui")
        ).firstOrNull { it.isDirectory }
            ?: error("Could not locate app/src/main/java/com/velo/app/ui directory")

        val fontSizeRegex = Regex("""fontSize\s*=\s*([0-9]+(?:\.[0-9]+)?)\.sp""")
        val violations = mutableListOf<String>()

        uiRoot.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .sortedBy { it.path }
            .forEach { file ->
                file.readLines().forEachIndexed { index, line ->
                    fontSizeRegex.findAll(line).forEach { match ->
                        val size = match.groupValues[1].toDouble()
                        if (size < MIN_ACCESSIBLE_FONT_SIZE_SP) {
                            violations += "${file.path}:${index + 1} -> ${size}.sp"
                        }
                    }
                }
            }

        assertTrue(
            "Found fontSize values below ${MIN_ACCESSIBLE_FONT_SIZE_SP}.sp:\n${violations.joinToString("\n")}",
            violations.isEmpty()
        )
    }

    @Test
    fun expressiveTypographyScaleMeets14SpMinimumFloor() {
        val typography = veloExpressiveTypography()
        val configuredStyles = listOf(
            "displayLarge" to typography.displayLarge,
            "headlineLarge" to typography.headlineLarge,
            "headlineMedium" to typography.headlineMedium,
            "titleLarge" to typography.titleLarge,
            "titleMedium" to typography.titleMedium,
            "bodyLarge" to typography.bodyLarge,
            "bodyMedium" to typography.bodyMedium,
            "bodySmall" to typography.bodySmall,
            "labelLarge" to typography.labelLarge,
            "labelMedium" to typography.labelMedium,
            "labelSmall" to typography.labelSmall
        )

        configuredStyles.forEach { (name, style) ->
            assertTrue(
                "Typography style $name must be >= ${MIN_ACCESSIBLE_FONT_SIZE_SP}.sp, " +
                    "was ${style.fontSize.value}.sp",
                style.fontSize.value >= MIN_ACCESSIBLE_FONT_SIZE_SP.toFloat()
            )
        }
    }

    private companion object {
        const val MIN_ACCESSIBLE_FONT_SIZE_SP = 14.0
    }
}
