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
        minSdk = 37
        targetSdk = 37
        versionCode = 5
        versionName = "0.2.2"
        val builtAt = Instant.now().truncatedTo(ChronoUnit.SECONDS)
        buildConfigField("String", "BUILT_AT", "\"$builtAt\"")
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}
