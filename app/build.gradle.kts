import groovy.json.JsonSlurper

plugins {
    id("com.android.application")
}

fun setting(file: String, name: String) =
    (JsonSlurper().parseText(providers.fileContents(rootProject.layout.projectDirectory.file(file)).asText.get()) as Map<*, *>)[name] as String

// The one server the app talks to, built in: nothing at run time can name another. Another one is named only from outside, as
// the app is built (docs/packaged-web.md). It is never written down here, nor in what the build says.
val given = providers.gradleProperty("petalbook.origin").orElse(providers.environmentVariable("PETALBOOK_ORIGIN")).orNull
val official = setting("server.json", "origin")
val origin = given ?: official
fun isOrigin(text: String): Boolean {
    val label = "[a-z0-9]([a-z0-9-]*[a-z0-9])?"
    val port = Regex("https://$label(\\.$label)*(?::([1-9][0-9]{0,4}))?").matchEntire(text)?.groupValues?.last() ?: return false
    // 443 goes without saying: a web view leaves it out, and the two are compared as they are written.
    return port.isEmpty() || port.toInt() <= 65535 && port != "443"
}
require(isOrigin(origin)) { "${if (given == null) "server.json" else "The address given to the build"}: https, a host in small letters, a port if it is not 443, and nothing more" }

// Whether the system's sheets offer the app. The page of the Core that core.json names takes what arrives (its
// docs/design/apps.md §7.11): with another Core, whose page did not, it would have to be off.
val takesShared = true

// The public ids of the Firebase project that brings notices to a closed app: Google's own file, which stays outside the repository
// (docs/test-build.md). Without it the app says that they are not possible.
val firebase = providers.gradleProperty("petalbook.firebase").orElse(providers.environmentVariable("PETALBOOK_FIREBASE")).orNull?.takeIf { it.isNotEmpty() }?.let { path ->
    fun Any?.of(name: String) = (this as? Map<*, *>)?.get(name)
    val all = JsonSlurper().parseText(providers.fileContents(rootProject.layout.projectDirectory.file(path)).asText.orNull ?: throw GradleException("petalbook.firebase names no file that can be read"))
    val app = (all.of("client") as? List<*>)?.firstOrNull { it.of("client_info").of("android_client_info").of("package_name") == "app.petalbook.android" }
    mapOf(
        "APP" to app.of("client_info").of("mobilesdk_app_id"), "KEY" to (app.of("api_key") as? List<*>)?.firstOrNull().of("current_key"),
        "PROJECT" to all.of("project_info").of("project_id"), "SENDER" to all.of("project_info").of("project_number"),
    ).mapValues { (name, value) -> (value as? String)?.takeIf { Regex("[A-Za-z0-9:._-]+").matches(it) } ?: throw GradleException("The file that petalbook.firebase names lacks $name for this app") }
}

android {
    namespace = "app.petalbook.android"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.petalbook.android"
        // Core's docs/design/android-web-view.md: before Android 11 the keyboard covers the page.
        minSdk = 30
        targetSdk = 36
        versionCode = 2
        versionName = "0.1.0"
        buildConfigField("String", "ORIGIN", "\"$origin\"")
        buildConfigField("boolean", "OFFICIAL", "${origin == official}")
        // Core's engine, by its commit, and whether this build keeps spaces on the device with it: no release does yet.
        buildConfigField("String", "ENGINE", "\"${setting("core.json", "commit").take(12)}\"")
        buildConfigField("boolean", "KEEPS_SPACES", "false")
        buildConfigField("boolean", "TAKES_SHARED", "$takesShared")
        for (name in listOf("APP", "KEY", "PROJECT", "SENDER")) buildConfigField("String", "FIREBASE_$name", "\"${firebase?.get(name).orEmpty()}\"")
        manifestPlaceholders["takesShared"] = "$takesShared"
        // Of the address that a provider's sign-in comes back to.
        manifestPlaceholders["host"] = origin.removePrefix("https://").substringBefore(':')
    }

    buildTypes {
        getByName("debug") {
            buildConfigField("boolean", "KEEPS_SPACES", "true")
            // An emulator on a PC is x86_64.
            ndk { abiFilters += listOf("arm64-v8a", "x86_64") }
        }
        // For testers (docs/test-build.md): a release in everything but the server, which has to be given, and its looks.
        create("internal") {
            initWith(getByName("release"))
            // So that it can be installed by hand. Google Play takes no such signature: the owner signs what is uploaded.
            signingConfig = signingConfigs.getByName("debug")
            versionNameSuffix = "-test"
            buildConfigField("boolean", "OFFICIAL", "false")
            buildConfigField("boolean", "KEEPS_SPACES", "true")
            ndk { abiFilters += "arm64-v8a" }
        }
    }

    buildFeatures { buildConfig = true }

    // Every language goes with the app: the one of the page can be another than the device's.
    bundle { language { enableSplit = false } }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    sourceSets {
        // Core's interface, made by scripts/web.sh.
        getByName("main").assets.directories.add("../vendor/assets")
        // Core's engine, made by scripts/engine.sh. The library itself is only where it is used.
        getByName("main").java.directories.add("../vendor/engine/java")
        for (type in listOf("debug", "internal")) {
            getByName(type).jniLibs.directories.add("../vendor/engine/jni")
            getByName(type).assets.directories.add("../vendor/engine/assets")
        }
        // The test server of this machine, where scripts/dev-server.sh named one. Never in a release.
        getByName("debug").res.directories.add("../dev/res")
        getByName("internal").kotlin.directories.add("src/release/kotlin")
    }

    androidResources {
        // The interface holds no such files; what begins with "_" or "." is left out by default, and nothing may be.
        ignoreAssetsPattern = "!.DS_Store"
    }

    // Of a library that Google's part of the notices brings along, for files that several processes write: this app is one, and a release has no code of a machine's own.
    packaging { jniLibs.excludes += "**/libdatastore_shared_counter.so" }

    lint {
        abortOnError = true
        warningsAsErrors = true
        lintConfig = file("lint.xml")
        // That something newer exists is not this build's question.
        disable += setOf("GradleDependency", "AndroidGradlePluginVersion", "OldTargetApi")
        // Testers have phones. What a release is made for is decided when one has the engine.
        disable += "ChromeOsAbiSupport"
    }
}

// What a server compares with the lowest one that it talks to, which any other form is below: Core's docs/design/apps.md §7.1.
androidComponents.onVariants { variant ->
    for (output in variant.outputs) require(Regex("[0-9]+(\\.[0-9]+){0,3}(-[0-9A-Za-z-]+(\\.[0-9A-Za-z-]+)*)?").matches(output.versionName.get()) && output.versionName.get().length <= 32) {
        "The version of ${variant.name}: one to four numbers, \"-\" and a word after them if it is no release, and 32 characters at most"
    }
}

// Reminders of to-dos, with their permissions: only in the builds that keep spaces on the device.
androidComponents.onVariants { if (it.buildType != "release") it.sources.manifests.addStaticManifestFile("src/keeps/AndroidManifest.xml") }

dependencies {
    implementation("androidx.webkit:webkit:1.18.0")
    // For FileProvider. The version is the one webkit brings along.
    implementation("androidx.core:core:1.1.0")
    // Google's part of the notices for a closed app, without what measures and reports: the classes for that are never asked for.
    implementation("com.google.firebase:firebase-messaging:26.0.3") {
        exclude("com.google.android.datatransport", "transport-runtime")
        exclude("com.google.android.datatransport", "transport-backend-cct")
    }
    testImplementation("junit:junit:4.13.2")
    // The same as Android has: its own is empty in a test without a device.
    testImplementation("org.json:json:20250517")
}

// The interface and the engine in the package are the ones that core.json names, or there is no package.
fun checkMade(name: String, what: String, folder: String, script: String) = tasks.register(name) {
    val wanted = setting("core.json", "commit")
    val stamp = rootProject.layout.projectDirectory.file("$folder/commit.txt").asFile
    doLast {
        val found = if (stamp.isFile) stamp.readText().trim() else "none"
        if (found != wanted) throw GradleException("The $what in $folder is of Core $found, core.json names $wanted: run $script")
    }
}
val checkInterface = checkMade("checkInterface", "interface", "vendor/assets/web", "scripts/web.sh")
val checkEngine = checkMade("checkEngine", "engine", "vendor/engine", "scripts/engine.sh")
tasks.configureEach {
    if (name.startsWith("merge") && name.endsWith("Assets")) dependsOn(checkInterface)
    // Before anything is compiled with it.
    if (name.startsWith("pre") && name.endsWith("Build") && name != "preBuild") dependsOn(checkEngine)
}

// Testers get a build for the server that was meant, or none: never one that goes to the built-in address unnoticed.
val checkAddress = tasks.register("checkAddress") {
    val isGiven = given != null
    doLast {
        if (!isGiven) throw GradleException("The build for testers needs the address of its server: -Ppetalbook.origin=https://… or PETALBOOK_ORIGIN (docs/test-build.md)")
    }
}
// And a release goes to the official one alone, whatever is still set on the computer that makes it.
val checkRelease = tasks.register("checkRelease") {
    val isOther = given != null && given != official
    doLast {
        if (isOther) throw GradleException("A release goes to the address in server.json: take petalbook.origin or PETALBOOK_ORIGIN away, or make the build for testers (docs/test-build.md)")
    }
}
tasks.configureEach {
    if (name == "preInternalBuild") dependsOn(checkAddress)
    if (name == "preReleaseBuild") dependsOn(checkRelease)
}
