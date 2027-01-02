import java.util.Properties

plugins {
    alias(libs.plugins.android)
    alias(libs.plugins.compose)
    alias(libs.plugins.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.roborazzi)
}

// Release signing reads signing/keystore.properties, which is never committed.
// Without it, release builds fall back to the debug key, or with -Pbacklit.unsigned to none, for someone else to sign.
val signingFile = rootProject.file("signing/keystore.properties")
val signing = Properties().apply { if (signingFile.exists()) signingFile.inputStream().use(::load) }

android {
    namespace = "app.backlit"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig {
        applicationId = "app.backlit"
        minSdk = 26
        targetSdk = 36
        versionCode = 48
        versionName = "4.9.1"
        // The page that tells Bluesky about this app, such as https://name.github.io/backlit/oauth-client-metadata.json.
        // Set it in gradle.properties as backlit.page. Without it Bluesky signs people in as it does for apps being tried out.
        val page = providers.gradleProperty("backlit.page").getOrElse("").trim()
        buildConfigField("String", "SIGN_IN_PAGE", "\"$page\"")
        // Where the app looks for newer versions of itself: a GitHub repository, set in gradle.properties as backlit.releases. Without it the app never looks.
        buildConfigField("String", "RELEASES", "\"${providers.gradleProperty("backlit.releases").getOrElse("").trim()}\"")
        // What the card on Home says after an update: the part of CHANGELOG.md for this version, a line for each paragraph.
        val changes = providers.fileContents(rootProject.layout.projectDirectory.file("CHANGELOG.md")).asText.get()
        val news = changes.substringAfter("\n## $versionName\n", "").substringBefore("\n## ").split("\n\n").map { it.trim().replace("\n", " ") }.filter { it.isNotEmpty() }
        check(news.isNotEmpty()) { "CHANGELOG.md says nothing about version $versionName" }
        buildConfigField("String", "NEWS", "\"${news.joinToString("\\n") { it.replace("\\", "\\\\").replace("\"", "\\\"") }}\"")
        manifestPlaceholders["signInScheme"] = if (page.isEmpty()) "app.backlit" else page.removePrefix("https://").substringBefore("/").split(".").reversed().joinToString(".")
        // Where links to posts and people lead: the folder that page is in.
        manifestPlaceholders["linked"] = "${page.isNotEmpty()}"
        manifestPlaceholders["linkHost"] = page.removePrefix("https://").substringBefore("/").ifEmpty { "backlit.invalid" }
        manifestPlaceholders["linkPath"] = "/" + page.removePrefix("https://").substringAfter("/", "").substringBeforeLast("/", "").let { if (it.isEmpty()) "" else "$it/" }
    }
    // The libraries bring their words in some 85 languages. The app speaks one. Add others here when it does.
    androidResources { localeFilters += "en" }
    signingConfigs {
        if (signingFile.exists()) create("release") {
            storeFile = rootProject.file("signing/" + signing.getProperty("storeFile"))
            storePassword = signing.getProperty("storePassword")
            keyAlias = signing.getProperty("keyAlias")
            keyPassword = signing.getProperty("keyPassword")
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = if (providers.gradleProperty("backlit.unsigned").isPresent) null else signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true; buildConfig = true }
    testOptions { unitTests.isIncludeAndroidResources = true }
}

/** Puts the files in languages/ into the app, with the few texts Android itself shows, such as the names of the widgets, and the list for the phone's settings. */
abstract class Languages : DefaultTask() {
    @get:InputFiles @get:PathSensitive(PathSensitivity.NAME_ONLY) abstract val files: ConfigurableFileCollection
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE) abstract val english: RegularFileProperty
    @get:OutputDirectory abstract val texts: DirectoryProperty
    @get:OutputDirectory abstract val resources: DirectoryProperty

    @TaskAction fun write() {
        listOf(texts, resources).forEach { it.get().asFile.deleteRecursively() }
        val names = Regex("<string name=\"(\\w+)\">(.*?)</string>").findAll(english.get().asFile.readText()).map { it.groupValues[1] to it.groupValues[2] }.toList()
        texts.dir("languages").get().asFile.mkdirs()
        for (file in files.files) {
            file.copyTo(texts.file("languages/${file.name}").get().asFile)
            val said = file.readText().replace("\r", "").replace("\"\n\"", "").split("\n\n").filter { "#, fuzzy" !in it }.associate { it.substringAfter("\nmsgid \"", "").substringBefore("\"\n") to it.substringAfter("\nmsgstr \"", "").substringBeforeLast("\"") }
            val known = names.mapNotNull { (name, text) -> said[text]?.takeIf { it.isNotEmpty() }?.let { "<string name=\"$name\">${it.replace("&", "&amp;").replace("<", "&lt;").replace("'", "\\'")}</string>" } }
            resources.file("values-${when (val name = file.nameWithoutExtension) { "id" -> "in"; "he" -> "iw"; else -> name.replace("_", "-r") }}/strings.xml").get().asFile.apply { parentFile.mkdirs() }.writeText("<resources>${known.joinToString("")}</resources>")
        }
        resources.file("xml/languages.xml").get().asFile.apply { parentFile.mkdirs() }.writeText(
            "<locale-config xmlns:android=\"http://schemas.android.com/apk/res/android\">" + (listOf("en") + files.files.map { it.nameWithoutExtension.replace("_", "-") }.sorted()).joinToString("") { "<locale android:name=\"$it\"/>" } + "</locale-config>",
        )
    }
}

val languages = tasks.register<Languages>("languages") {
    files.from(rootProject.fileTree("languages") { include("*.po") })
    english.set(layout.projectDirectory.file("src/main/res/values/strings.xml"))
}
androidComponents.onVariants { variant ->
    variant.sources.assets?.addGeneratedSourceDirectory(languages, Languages::texts)
    variant.sources.res?.addGeneratedSourceDirectory(languages, Languages::resources)
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

ksp { arg("room.schemaLocation", "$projectDir/schemas") }

tasks.withType<Test>().configureEach {
    maxParallelForks = 4
    maxHeapSize = "2g"
    // Lets the test JVM fetch Robolectric's Android images from behind a proxy.
    listOf("https.proxyHost", "https.proxyPort", "javax.net.ssl.trustStore", "javax.net.ssl.trustStoreType")
        .forEach { key -> System.getProperty(key)?.let { systemProperty(key, it) } }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.compose.animation)
    implementation(libs.activity.compose)
    implementation(libs.navigation.compose)
    implementation(libs.lifecycle.viewmodel)
    implementation(libs.lifecycle.runtime)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    implementation(libs.datastore)
    implementation(libs.coil.compose)
    implementation(libs.coil.network)
    implementation(libs.haze)
    implementation(libs.serialization.json)

    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.junit)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.androidx.test.ext)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.compose.ui.test)
    debugImplementation(libs.compose.ui.test.manifest)
}
