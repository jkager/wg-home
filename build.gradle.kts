tasks.register<Exec>("goTest") {
    group = "verification"
    description = "Run the rootless WireGuard endpoint tests with race detection."
    workingDir("e2e")
    commandLine("go", "test", "-count=1", "-race", "./...")
}

fun androidSession(name: String, purpose: String) = tasks.register<Exec>(name) {
    group = if (name == "preview") "application" else "verification"
    description = purpose
    dependsOn(":app:assembleDebug")
    environment("WG_HOME_PREVIEW", if (name == "preview") "1" else "0")
    commandLine("./e2e/run-android.sh", "--prebuilt")
}

androidSession("preview", "Open WG Home and WireGuard with a temporary HomeTest peer.")
androidSession("e2e", "Verify automatic VPN switching on a disposable Android 17 emulator.")
