import java.util.Properties

plugins {
    alias(libs.plugins.android)
    alias(libs.plugins.kotlin)
    alias(libs.plugins.compose)
    alias(libs.plugins.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.roborazzi)
}

// Release signing reads signing/keystore.properties, which is never committed.
// Without it, release builds fall back to the debug key.
val signingFile = rootProject.file("signing/keystore.properties")
val signing = Properties().apply { if (signingFile.exists()) signingFile.inputStream().use(::load) }

android {
    namespace = "app.backlit"
    compileSdk = 36
    defaultConfig {
        applicationId = "app.backlit"
        minSdk = 26
        targetSdk = 36
        versionCode = 27
        versionName = "3.3"
        // The page that tells Bluesky about this app, such as https://name.github.io/backlit/oauth-client-metadata.json.
        // Set it in gradle.properties as backlit.page. Without it Bluesky signs people in as it does for apps being tried out.
        val page = providers.gradleProperty("backlit.page").getOrElse("").trim()
        buildConfigField("String", "SIGN_IN_PAGE", "\"$page\"")
        // Where the app looks for newer versions of itself: a GitHub repository, set in gradle.properties as backlit.releases. Without it the app never looks.
        buildConfigField("String", "RELEASES", "\"${providers.gradleProperty("backlit.releases").getOrElse("").trim()}\"")
        manifestPlaceholders["signInScheme"] = if (page.isEmpty()) "app.backlit" else page.removePrefix("https://").substringBefore("/").split(".").reversed().joinToString(".")
        // Where links to posts and people lead: the folder that page is in.
        manifestPlaceholders["linked"] = "${page.isNotEmpty()}"
        manifestPlaceholders["linkHost"] = page.removePrefix("https://").substringBefore("/").ifEmpty { "backlit.invalid" }
        manifestPlaceholders["linkPath"] = "/" + page.removePrefix("https://").substringAfter("/", "").substringBeforeLast("/", "").let { if (it.isEmpty()) "" else "$it/" }
    }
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
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true; buildConfig = true }
    testOptions { unitTests.isIncludeAndroidResources = true }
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
    implementation(libs.zxing)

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
