package com.velo.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class BuildConfigInvariantTest {

    private fun getProjectRoot(): File {
        return File(".").canonicalFile.let {
            if (it.name == "app" || it.name == "wear") it.parentFile else it
        }
    }

    @Test
    fun appAndWearShareIdenticalApplicationId() {
        val root = getProjectRoot()
        val appGradle = File(root, "app/build.gradle.kts")
        val wearGradle = File(root, "wear/build.gradle.kts")
        assertTrue("app/build.gradle.kts must exist", appGradle.exists())
        assertTrue("wear/build.gradle.kts must exist", wearGradle.exists())

        val appIdRegex = Regex("""applicationId\s*=\s*"([^"]+)"""")
        val appId = appIdRegex.find(appGradle.readText())?.groupValues?.get(1)
        val wearId = appIdRegex.find(wearGradle.readText())?.groupValues?.get(1)

        assertEquals("com.velo.app", appId)
        assertEquals(
            ":wear applicationId must match :app for Wearable Data Layer API routing",
            appId,
            wearId
        )
    }
}
