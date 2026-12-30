import com.android.build.api.artifact.SingleArtifact
import com.android.build.api.variant.BuildConfigField
import groovy.json.JsonSlurper
import java.net.URI
import java.util.Base64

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

// The version of a release, from its tag (docs/release.md): 1.2.0, or 1.2.0-rc.1 for a candidate, which is the build for testers. Its number follows
// from it, so that both packages have the same, and a run that is repeated has it again: 1.2.0-rc.1 is 1020001, and 1.2.0 comes after all of its candidates.
val version = providers.gradleProperty("petalbook.version").orElse(providers.environmentVariable("PETALBOOK_VERSION")).orNull?.takeIf { it.isNotEmpty() }
val versionNumber = version?.let {
    val parts = Regex("(0|[1-9][0-9]{0,3})\\.(0|[1-9][0-9]?)\\.(0|[1-9][0-9]?)(?:-rc\\.([1-9][0-9]?))?").matchEntire(it)?.groupValues?.drop(1) ?: throw GradleException("petalbook.version is of the form 1.2.0 or 1.2.0-rc.1, the second and third number below 100")
    val (major, minor, patch) = parts.map { part -> part.toIntOrNull() ?: 99 }
    val candidate = parts[3].toIntOrNull() ?: 99
    if (major > 2099 || parts[3] == "99") throw GradleException("petalbook.version is too large for Android's version codes")
    (major * 10_000 + minor * 100 + patch) * 100 + candidate
}
val isCandidate = version != null && "-rc." in version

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

// Where the build of the website finds newer versions of itself, and the keys that sign their list: updates.json, or for a trial an address of
// this computer, which only debug builds take (docs/updates.md). Nothing at run time can name another. No message repeats an address.
class Updates(val address: String, val keys: List<String>)
val trial = providers.gradleProperty("petalbook.updates").orElse(providers.environmentVariable("PETALBOOK_UPDATES")).orNull?.takeIf { it.isNotEmpty() }
fun updates(text: String, isTrial: Boolean): Updates? {
    val name = if (isTrial) "petalbook.updates" else "updates.json"
    val said = try { JsonSlurper().parseText(text) as? Map<*, *> } catch (_: groovy.json.JsonException) { null } ?: throw GradleException("$name is not JSON")
    if (!isTrial && said["address"] == null) return null
    val address = said["address"] as? String
    val url = try { address?.let(::URI) } catch (_: java.net.URISyntaxException) { null }
    if (address == null || url?.scheme != "https" || url.host == null || url.rawUserInfo != null || url.rawQuery != null || url.rawFragment != null || !Regex("https://[A-Za-z0-9.:\\[\\]/_-]+[A-Za-z0-9\\]]").matches(address))
        throw GradleException("$name needs an https address without a slash at its end")
    if ((url.host in listOf("localhost", "127.0.0.1", "[::1]")) != isTrial) throw GradleException(if (isTrial) "$name may name this computer only" else "$name must not name this computer")
    val keys = (said["keys"] as? List<*>).orEmpty().map { key ->
        (key as? String)?.takeIf { try { Base64.getDecoder().decode(it).size == 32 } catch (_: IllegalArgumentException) { false } } ?: throw GradleException("$name: a key is the 32 bytes of an Ed25519 public key, in Base64")
    }
    if (keys.isEmpty()) throw GradleException("$name has no key")
    return Updates(address, keys)
}
val released = updates(providers.fileContents(rootProject.layout.projectDirectory.file("updates.json")).asText.get(), isTrial = false)
val tried = trial?.let { updates(it, isTrial = true) }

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
        if (version != null) {
            versionCode = versionNumber
            versionName = version
        }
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

    // One app, one package name, one version and one signature, for two ways to get it: docs/updates.md.
    flavorDimensions += "from"
    productFlavors {
        // Google Play, which updates it. An app from there may not update itself, nor ask to install anything.
        create("play") { dimension = "from" }
        // The website. It updates itself: src/site has all of that, and no other build has any.
        create("site") { dimension = "from" }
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
            // A candidate leaves the build unsigned, as a release does.
            signingConfig = if (version == null) signingConfigs.getByName("debug") else null
            if (version == null) versionNameSuffix = "-test"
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

// By hand the build for testers is one, the one that Google Play takes. A candidate comes from the website too.
androidComponents.beforeVariants(androidComponents.selector().withBuildType("internal").withFlavor("from" to "site")) { it.enable = isCandidate }

androidComponents.onVariants(androidComponents.selector().withFlavor("from" to "site")) { variant ->
    val local = tried?.takeIf { variant.buildType == "debug" }
    val from = local ?: released
    // A folder for each: a candidate finds the next ones, and the release that they led to. A trial names its own.
    val channel = if ("-rc." in android.defaultConfig.versionName.orEmpty()) "beta" else "stable"
    variant.buildConfigFields?.put("UPDATES_ADDRESS", BuildConfigField("String", "\"${local?.address ?: from?.let { "${it.address}/$channel" }.orEmpty()}\"", null))
    variant.buildConfigFields?.put("UPDATES_CHANNEL", BuildConfigField("String", "\"$channel\"", null))
    variant.buildConfigFields?.put("UPDATES_KEYS", BuildConfigField("String", "\"${from?.keys.orEmpty().joinToString(" ")}\"", null))
    // Google Play packs an app again for the way to the phone, and a website sends the file as it is.
    variant.packaging.dex.useLegacyPackaging.set(true)
}

// What Google Play forbids an app that comes from there, and what the app from the website cannot do without. Asked of each package before it is made.
abstract class CheckUpdater : DefaultTask() {
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE) abstract val manifest: RegularFileProperty
    @get:Input abstract val updatesItself: Property<Boolean>
    /** The libraries that only the updater uses, as far as the package has them. */
    @get:Input abstract val libraries: ListProperty<String>
    @get:OutputFile abstract val done: RegularFileProperty

    @TaskAction fun check() {
        val text = manifest.get().asFile.readText()
        val parts = listOf("android.permission.REQUEST_INSTALL_PACKAGES", "android.permission.UPDATE_PACKAGES_WITHOUT_USER_ACTION", "app.petalbook.android.update.UpdateReceiver", "app.petalbook.android.update.UpdateActivity")
        val found = parts.filter { "\"$it\"" in text } + libraries.get()
        if (updatesItself.get()) {
            if (found.size != parts.size + 1) throw GradleException("The build for the website lacks a part of its updater. It has: $found")
        } else if (found.isNotEmpty() || "INSTALL_PACKAGES" in text || ".update." in text) throw GradleException("The build for Google Play must have nothing of the updater: $found")
        done.get().asFile.writeText("checked\n")
    }
}
androidComponents.onVariants { variant ->
    val name = variant.name.replaceFirstChar(Char::uppercase)
    val check = tasks.register<CheckUpdater>("check${name}Updater") {
        manifest = variant.artifacts.get(SingleArtifact.MERGED_MANIFEST)
        updatesItself = variant.flavorName == "site"
        libraries = variant.runtimeConfiguration.incoming.resolutionResult.rootComponent.map { root ->
            val all = mutableSetOf<String>()
            val open = ArrayDeque(listOf(root))
            val seen = mutableSetOf(root.id)
            while (open.isNotEmpty()) for (one in open.removeFirst().dependencies.filterIsInstance<org.gradle.api.artifacts.result.ResolvedDependencyResult>().map { it.selected }) if (seen.add(one.id)) {
                open += one
                one.moduleVersion?.takeIf { it.group == "com.google.crypto.tink" }?.let { all += it.name }
            }
            all.sorted()
        }
        done = layout.buildDirectory.file("intermediates/check_updater/${variant.name}/done.txt")
    }
    tasks.configureEach { if (this.name == "package$name" || this.name == "package${name}Bundle") dependsOn(check) }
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
    // Checks the signature of the list of updates: Android has Ed25519 from version 13 on, the app begins at 11 (docs/updates.md). What reads keys from JSON is not used.
    "siteImplementation"("com.google.crypto.tink:tink-android:1.24.0") { exclude("com.google.code.gson") }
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
    val isStable = version != null && !isCandidate
    doLast {
        if (isStable) throw GradleException("A release is no build for testers: take the variants with Release")
        if (!isGiven) throw GradleException("The build for testers needs the address of its server: -Ppetalbook.origin=https://… or PETALBOOK_ORIGIN (docs/test-build.md)")
    }
}
// And a release goes to the official one alone, whatever is still set on the computer that makes it.
// Whether the release keeps spaces on the device, as the build for testers does.
val releaseKeeps = objects.property<Boolean>()
androidComponents.onVariants(androidComponents.selector().withBuildType("release").withFlavor("from" to "site")) { variant -> releaseKeeps = variant.buildConfigFields!!.getting("KEEPS_SPACES").map { it.value.toString() == "true" } }
val checkRelease = tasks.register("checkRelease") {
    val isOther = given != null && given != official
    val (isTestersOnly, hasNone) = isCandidate to (version != null && origin.endsWith(".test"))
    val isStable = version != null && !isCandidate
    val keeps = releaseKeeps
    doLast {
        if (isStable && !keeps.get()) throw GradleException("No release yet: its build has no engine (KEEPS_SPACES), and a tester who gets it over a candidate would no longer see the spaces that are only on the device. Until it has one there can be candidates only")
        if (isTestersOnly) throw GradleException("A candidate is the build for testers: take the variants with Internal")
        if (hasNone) throw GradleException("server.json has no official address yet: there can be candidates only")
        if (isOther) throw GradleException("A release goes to the address in server.json: take petalbook.origin or PETALBOOK_ORIGIN away, or make the build for testers (docs/test-build.md)")
    }
}
// One for the website that could not update itself would stay behind for good on every phone that has it. And a bundle is what Google Play takes.
val checkSite = tasks.register("checkSite") {
    val hasUpdates = released != null
    doLast {
        if (!hasUpdates) throw GradleException("A release for the website needs the address of its updates and their keys: updates.json (docs/updates.md)")
    }
}
val checkBundle = tasks.register("checkBundle") {
    doLast { throw GradleException("A bundle is for Google Play, and the build for the website must not go there: take bundlePlayRelease") }
}
tasks.configureEach {
    if (name == "prePlayInternalBuild" || name == "preSiteInternalBuild") dependsOn(checkAddress)
    if (name == "prePlayReleaseBuild" || name == "preSiteReleaseBuild") dependsOn(checkRelease)
    if (name == "packageSiteRelease" || name == "packageSiteInternal") dependsOn(checkSite)
    if (name.startsWith("packageSite") && name.endsWith("Bundle")) dependsOn(checkBundle)
}

// The app's own reader of the list, for the workflow that signs one (docs/release.md): what it refuses is not published. Classes of the release, on an ordinary Java.
val reader = configurations.create("reader") {
    isCanBeConsumed = false
    isTransitive = false
}
dependencies {
    reader("com.google.crypto.tink:tink-android:1.24.0")
    reader("org.json:json:20250517")
    reader("org.jetbrains.kotlin:kotlin-stdlib:2.4.21")
}
interface Zips { @get:Inject val files: ArchiveOperations }
androidComponents.onVariants(androidComponents.selector().withFlavor("from" to "site")) { variant ->
    val zips = objects.newInstance<Zips>().files
    val name = variant.name.replaceFirstChar(Char::uppercase)
    tasks.register<Jar>("read${name}List") {
        archiveFileName = "update-reader.jar"
        destinationDirectory = layout.buildDirectory.dir("reader/${variant.name}")
        from(tasks.named("compile${name}Kotlin").map { it.outputs.files }) { include("app/petalbook/android/Json*.class", "app/petalbook/android/update/UpdateList*.class", "app/petalbook/android/update/Offer*.class", "app/petalbook/android/update/Refused*.class") }
        from(reader.elements.map { all -> all.map { zips.zipTree(it) } }) { exclude("META-INF/**", "**/module-info.class") }
        duplicatesStrategy = DuplicatesStrategy.EXCLUDE
        isPreserveFileTimestamps = false
        isReproducibleFileOrder = true
    }
}
