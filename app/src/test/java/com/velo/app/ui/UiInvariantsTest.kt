package com.velo.app.ui

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class UiInvariantsTest {

    private fun getProjectRoot(): File {
        return File(".").canonicalFile.let {
            if (it.name == "app" || it.name == "wear") it.parentFile else it
        }
    }

    private fun kotlinFilesUnder(relativePath: String): List<File> {
        val dir = File(getProjectRoot(), relativePath)
        if (!dir.isDirectory) return emptyList()
        return dir.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .sortedBy { it.path }
            .toList()
    }

    @Test
    fun zeroBorderPolicyInHandheldUi() {
        val borderCallRegex = Regex("""\.border\s*\(""")
        val violations = mutableListOf<String>()

        kotlinFilesUnder("app/src/main/java/com/velo/app/ui").forEach { file ->
            file.readLines().forEachIndexed { index, line ->
                if (!line.trimStart().startsWith("//") && borderCallRegex.containsMatchIn(line)) {
                    violations += "${file.name}:${index + 1}: ${line.trim()}"
                }
            }
        }

        assertTrue(
            "Zero-Border Policy violated (use tonal surface contrast instead of Modifier.border):\n" +
                violations.joinToString("\n"),
            violations.isEmpty()
        )
    }

    @Test
    fun lifecycleAwareStateCollectionOnly() {
        val collectAsStateRegex = Regex("""\.collectAsState\s*\(""")
        val violations = mutableListOf<String>()

        val files = kotlinFilesUnder("app/src/main/java") + kotlinFilesUnder("wear/src/main/java")
        files.forEach { file ->
            file.readLines().forEachIndexed { index, line ->
                if (!line.trimStart().startsWith("//") && collectAsStateRegex.containsMatchIn(line)) {
                    violations += "${file.name}:${index + 1}: " +
                        "use collectAsStateWithLifecycle() instead of collectAsState()"
                }
            }
        }

        assertTrue(
            "Found non-lifecycle-aware collectAsState() calls:\n${violations.joinToString("\n")}",
            violations.isEmpty()
        )
    }

    @Test
    fun variableFontsUseThreadSafeCache() {
        val root = getProjectRoot()
        val appTheme = File(root, "app/src/main/java/com/velo/app/ui/theme/Theme.kt")
        val wearType = File(root, "wear/src/main/java/com/velo/wear/theme/Type.kt")

        assertTrue(
            "Theme.kt must use ConcurrentHashMap for fontCache",
            appTheme.readText().contains("ConcurrentHashMap")
        )
        assertTrue(
            "wear Type.kt must use ConcurrentHashMap for fontCache",
            wearType.readText().contains("ConcurrentHashMap")
        )

        val directRobotoFlexRegex = Regex("""Font\s*\(\s*R\.font\.roboto_flex""")
        val allowedFiles = setOf("Theme.kt", "Type.kt")
        val violations = mutableListOf<String>()

        (kotlinFilesUnder("app/src/main/java") + kotlinFilesUnder("wear/src/main/java"))
            .filter { it.name !in allowedFiles }
            .forEach { file ->
                file.readLines().forEachIndexed { index, line ->
                    if (!line.trimStart().startsWith("//") && directRobotoFlexRegex.containsMatchIn(line)) {
                        violations += "${file.name}:${index + 1}: " +
                            "call getRobotoFlexFont() instead of Font(R.font.roboto_flex)"
                    }
                }
            }

        assertTrue(
            "Found uncached Roboto Flex Font() instantiations:\n${violations.joinToString("\n")}",
            violations.isEmpty()
        )
    }

    @Test
    fun unitConversionConstantsLiveInRideConstants() {
        val hardcodedConversionRegex = Regex("""\b(0\.621371|3\.28084)f?\b""")
        val violations = mutableListOf<String>()

        kotlinFilesUnder("app/src/main/java")
            .filter { it.name != "RideConstants.kt" }
            .forEach { file ->
                file.readLines().forEachIndexed { index, line ->
                    if (hardcodedConversionRegex.containsMatchIn(line)) {
                        violations += "${file.name}:${index + 1}: " +
                            "use RideConstants helpers instead of hardcoded conversion literal"
                    }
                }
            }

        assertTrue(
            "Found duplicated unit conversion constants outside RideConstants.kt:\n${violations.joinToString("\n")}",
            violations.isEmpty()
        )
    }

    @Test
    fun saveScreenAndInviteDialogUseThemeColorsWithoutCloudIcons() {
        val root = getProjectRoot()
        val summaryScreen = File(root, "app/src/main/java/com/velo/app/ui/summary/RideSummaryScreen.kt")
        val inviteDialog = File(root, "app/src/main/java/com/velo/app/ui/summary/HealthConnectInviteDialog.kt")
        val dynamicTopRow = File(root, "app/src/main/java/com/velo/app/ui/components/DynamicRouteTopRow.kt")

        val summaryText = summaryScreen.readText()
        assertTrue("RideSummaryScreen must render Discard Trip button", summaryText.contains("\"Discard Trip\""))
        assertTrue("RideSummaryScreen must render Save Trip button", summaryText.contains("\"Save Trip\""))
        assertTrue("RideSummaryScreen must not retain New Trip label", !summaryText.contains("\"New Trip\""))

        val cloudUploadUsages = kotlinFilesUnder("app/src/main/java/com/velo/app/ui")
            .filter { it.readText().contains("CloudUpload") }
            .map { it.name }
        assertTrue(
            "Found unexpected CloudUpload icons in UI: $cloudUploadUsages",
            cloudUploadUsages.isEmpty()
        )

        val hardcodedColorRegex = Regex("""Color\s*\(\s*0xFF|Color\.(White|Black)\b""")
        val colorViolations = listOf(summaryScreen, inviteDialog, dynamicTopRow).flatMap { file ->
            file.readLines().mapIndexedNotNull { index, line ->
                if (!line.trimStart().startsWith("//") && hardcodedColorRegex.containsMatchIn(line)) {
                    "${file.name}:${index + 1}: ${line.trim()}"
                } else {
                    null
                }
            }
        }
        assertTrue(
            "Found hardcoded color literals in themed UI files:\n${colorViolations.joinToString("\n")}",
            colorViolations.isEmpty()
        )
    }
}
