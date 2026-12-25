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

android {
    namespace = "app.petalbook.android"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.petalbook.android"
        // Core's docs/design/android-web-view.md: before Android 11 the keyboard covers the page.
        minSdk = 30
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
        buildConfigField("String", "ORIGIN", "\"$origin\"")
        buildConfigField("boolean", "OFFICIAL", "${origin == official}")
        // Of the address that a provider's sign-in comes back to.
        manifestPlaceholders["host"] = origin.removePrefix("https://").substringBefore(':')
        manifestPlaceholders["port"] = origin.removePrefix("https://").substringAfter(':', "443")
    }

    buildTypes {
        // For testers (docs/test-build.md): a release in everything but the server, which has to be given, and its looks.
        create("internal") {
            initWith(getByName("release"))
            // So that it can be installed by hand. Google Play takes no such signature: the owner signs what is uploaded.
            signingConfig = signingConfigs.getByName("debug")
            versionNameSuffix = "-test"
            buildConfigField("boolean", "OFFICIAL", "false")
        }
    }

    buildFeatures { buildConfig = true }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    sourceSets {
        // Core's interface, made by scripts/web.sh.
        getByName("main").assets.directories.add("../vendor/assets")
        // The test server of this machine, where scripts/dev-server.sh named one. Never in a release.
        getByName("debug").res.directories.add("../dev/res")
        getByName("internal").kotlin.directories.add("src/release/kotlin")
    }

    androidResources {
        // The interface holds no such files; what begins with "_" or "." is left out by default, and nothing may be.
        ignoreAssetsPattern = "!.DS_Store"
    }

    lint {
        abortOnError = true
        warningsAsErrors = true
        lintConfig = file("lint.xml")
        // That something newer exists is not this build's question.
        disable += setOf("GradleDependency", "AndroidGradlePluginVersion", "OldTargetApi")
    }
}

dependencies {
    implementation("androidx.webkit:webkit:1.18.0")
    // For FileProvider. The version is the one webkit brings along.
    implementation("androidx.core:core:1.1.0")
    testImplementation("junit:junit:4.13.2")
}

// The interface in the package is the one that core.json names, or there is no package.
val checkInterface = tasks.register("checkInterface") {
    val wanted = setting("core.json", "commit")
    val stamp = rootProject.layout.projectDirectory.file("vendor/assets/web/commit.txt").asFile
    doLast {
        val found = if (stamp.isFile) stamp.readText().trim() else "none"
        if (found != wanted) throw GradleException("The interface in vendor/assets/web is of Core $found, core.json names $wanted: run scripts/web.sh")
    }
}
tasks.configureEach {
    if (name.startsWith("merge") && name.endsWith("Assets")) dependsOn(checkInterface)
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
