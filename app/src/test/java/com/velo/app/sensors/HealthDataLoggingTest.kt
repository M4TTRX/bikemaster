package com.velo.app.sensors

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class HealthDataLoggingTest {

    @Test
    fun testNoHeartRateOrBpmLogsInSource() {
        val projectRoot = File(".").canonicalFile.let {
            if (it.name == "app" || it.name == "wear") it.parentFile else it
        }
        val sourceDirs = listOf(
            File(projectRoot, "app/src/main"),
            File(projectRoot, "wear/src/main")
        )

        // Matches Log.d, Log.e, Log.w, Log.i, Log.v calls mentioning bpm
        val logBpmRegex = Regex("""Log\.[dewiv]\(.*bpm""", RegexOption.IGNORE_CASE)
        val violations = mutableListOf<String>()

        for (dir in sourceDirs) {
            if (dir.exists()) {
                dir.walkTopDown().filter { it.extension == "kt" || it.extension == "java" }.forEach { file ->
                    file.useLines { lines ->
                        lines.forEachIndexed { index, line ->
                            if (logBpmRegex.containsMatchIn(line)) {
                                violations.add("${file.relativeTo(projectRoot).path}:${index + 1}: $line")
                            }
                        }
                    }
                }
            }
        }

        assertEquals(
            "Found log statements leaking heart rate bpm data: \n${violations.joinToString("\n")}",
            emptyList<String>(),
            violations
        )
    }
}
