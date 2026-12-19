plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.compose.compiler) apply false
    alias(libs.plugins.detekt)
    alias(libs.plugins.roborazzi) apply false
}

detekt {
    buildUponDefaultConfig = true
    allRules = false
    config.setFrom(files("$rootDir/config/detekt/detekt.yml"))
    baseline = file("$rootDir/config/detekt/baseline.xml")
    source.setFrom(
        files(
            "shared/src/main/kotlin",
            "shared/src/test/kotlin",
            "app/src/main/java",
            "app/src/test/java",
            "app/src/androidTest/java",
            "wear/src/main/java",
            "wear/src/test/java",
            "wear/src/androidTest/java"
        )
    )
}
