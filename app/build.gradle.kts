import com.android.build.gradle.internal.api.BaseVariantOutputImpl

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

android {
    namespace = "com.turboload.manager"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.turboload.manager"
        minSdk = 26
        targetSdk = 35
        // Rilis lewat tombol Actions mengirim -PappVersionName/-PappVersionCode; selain itu nilai bawaan di bawah.
        versionCode = (findProperty("appVersionCode") as String?)?.toInt() ?: 2
        versionName = (findProperty("appVersionName") as String?) ?: "1.0.0"
    }

    // Kunci rilis datang dari environment (GitHub Actions Secrets), tidak pernah dari source code.
    // Tanpa KEYSTORE_PATH (build lokal/CI pengembangan) dipakai kunci debug; APK seperti itu bukan untuk distribusi,
    // dan release.yml menolak APK bertanda tangan debug.
    val releaseKeystore = System.getenv("KEYSTORE_PATH")
    signingConfigs {
        if (releaseKeystore != null) create("release") {
            storeFile = file(releaseKeystore)
            storePassword = System.getenv("KEYSTORE_PASSWORD")
            keyAlias = System.getenv("KEY_ALIAS")
            keyPassword = System.getenv("KEY_PASSWORD")
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }

    applicationVariants.all {
        outputs.all { (this as BaseVariantOutputImpl).outputFileName = "TurboLoad.apk" }
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.icons)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    implementation(libs.okhttp)
    implementation(libs.coroutines)
    implementation(libs.work)
    implementation(libs.core.ktx)
    implementation(libs.documentfile)
}
