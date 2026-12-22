plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

android {
    namespace = "id.pondok.server"
    compileSdk = 35
    defaultConfig {
        // New package id; changing it installs as a separate app, so Debian and bot sessions
        // from the old id.pondok.server.lite build do not carry over.
        applicationId = "id.hostbox"
        minSdk = 24
        targetSdk = 35
        versionCode = 18
        versionName = "0.6.8"
        buildConfigField("boolean", "TUNNEL", "true")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    signingConfigs {
        // Public test key, so a newer build installs over the old one. For personal testing only.
        getByName("debug") { storeFile = rootProject.file("debug.keystore") }
        // Private key for public releases, supplied by GitHub Secrets (see docs/RELEASING.md).
        val keystore = System.getenv("HOSTBOX_KEYSTORE")
        if (!keystore.isNullOrBlank()) create("release") {
            storeFile = file(keystore)
            storePassword = System.getenv("HOSTBOX_KEYSTORE_PASSWORD")
            keyAlias = System.getenv("HOSTBOX_KEY_ALIAS")
            keyPassword = System.getenv("HOSTBOX_KEY_PASSWORD")
        }
    }
    buildTypes {
        // Release is what you install: not debuggable, so Compose runs compiled code with its baseline
        // profiles and scrolling/tab switching is much smoother than a debug build. Signed with the private
        // release key when it is configured, otherwise with the test key.
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }
    // proot and its loader must be real files in nativeLibraryDir to be executable.
    packaging { jniLibs { useLegacyPackaging = true } }
    buildFeatures { compose = true; buildConfig = true }
    // Lint is not part of the APK build here; keeps the GitHub Actions build from stopping on lint-only findings.
    lint { checkReleaseBuilds = false }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation(project(":core"))
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.documentfile:documentfile:1.0.1")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-service:2.8.7")
    implementation("androidx.navigation:navigation-compose:2.8.5")
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    implementation("io.insert-koin:koin-androidx-compose:4.0.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.github.termux.termux-app:terminal-view:v0.118.0")

    androidTestImplementation(composeBom)
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:rules:1.6.1")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
