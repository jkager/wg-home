import java.time.Instant
import java.time.temporal.ChronoUnit

plugins {
    id("com.android.application") version "9.5.3"
}

android {
    namespace = "io.github.jkager.wghome"
    compileSdk = 37
    buildToolsVersion = "37.0.0"
    buildFeatures { buildConfig = true }

    defaultConfig {
        applicationId = "io.github.jkager.wghome"
        minSdk = 33
        targetSdk = 37
        val releaseVersion = "0.2.4"
        val parts = releaseVersion.split('.').map { it.toInt() }
        require(parts.size == 3 && parts.all { it in 0..999 }) {
            "Expected major.minor.patch with each component in 0..999"
        }
        val (major, minor, patch) = parts
        versionName = releaseVersion
        versionCode = major * 1_000_000 + minor * 1_000 + patch
        val builtAt = Instant.now().truncatedTo(ChronoUnit.SECONDS)
        buildConfigField("String", "BUILT_AT", "\"$builtAt\"")
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}
