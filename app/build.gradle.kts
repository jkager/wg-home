plugins {
    id("com.android.application") version "9.5.3"
}

android {
    namespace = "io.github.jkager.wghome"
    compileSdk = 37
    buildToolsVersion = "37.0.0"

    defaultConfig {
        applicationId = "io.github.jkager.wghome"
        minSdk = 37
        targetSdk = 37
        versionCode = 2
        versionName = "0.1.0"
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}
