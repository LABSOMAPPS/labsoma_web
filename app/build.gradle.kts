import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Kunci tanda tangan rilis: dibaca dari variabel lingkungan (GitHub Actions) atau berkas keystore.properties.
// Bila tidak ada, APK rilis memakai kunci debug (tetap bisa dipasang, tetapi pembaruan bisa ditolak HP).
val kunci = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun nilaiKunci(nama: String): String? = System.getenv(nama) ?: kunci.getProperty(nama)

android {
    namespace = "com.labsomapps.pps"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.labsomapps.pps"
        minSdk = 24
        targetSdk = 34
        versionCode = (System.getenv("VERSION_CODE") ?: "1").toInt()
        versionName = System.getenv("VERSION_NAME") ?: "1.0.0"
        // Alamat aplikasi web Labsoma (ubah di sini bila alamatnya pindah)
        buildConfigField("String", "WEB_URL", "\"https://labsomapps.github.io/labsoma_web/\"")
    }

    signingConfigs {
        create("rilis") {
            val berkas = nilaiKunci("KEYSTORE_FILE")
            if (berkas != null && rootProject.file(berkas).exists()) {
                storeFile = rootProject.file(berkas)
                storePassword = nilaiKunci("KEYSTORE_PASSWORD")
                keyAlias = nilaiKunci("KEY_ALIAS")
                keyPassword = nilaiKunci("KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            val rilis = signingConfigs.getByName("rilis")
            signingConfig = if (rilis.storeFile != null) rilis else signingConfigs.getByName("debug")
        }
    }
    buildFeatures { buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.activity:activity-ktx:1.9.3")
    implementation("androidx.webkit:webkit:1.12.1")
    implementation("androidx.work:work-runtime-ktx:2.9.1")
    implementation("androidx.core:core-splashscreen:1.0.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
}
