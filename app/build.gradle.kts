import java.util.Properties


val secretsFile = rootProject.file("secret.properties")
val secretsProps = Properties().apply {
    if (secretsFile.exists()) {
        load(secretsFile.inputStream())
    }
}

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.juanjomc.r40player"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.juanjomc.r40player"
        minSdk = 24
        targetSdk = 36
        versionCode = 10
        versionName = "0.2.20"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        buildConfigField("String", "STREAM_URL", "\"${secretsProps.getProperty("STREAM_URL", "")}\"")
        buildConfigField("String", "JSON_URL", "\"${secretsProps.getProperty("JSON_URL", "")}\"")
        buildConfigField("String", "ADMOB", "\"${secretsProps.getProperty("ADMOB", "")}\"")
        buildConfigField("String", "ADMOB_APP", "\"${secretsProps.getProperty("ADMOB_APPID", "")}\"")

        // <-- Aquí agregas el resValue para XML
        resValue ("string", "admob_id", secretsProps.getProperty("ADMOB", "ca-app-pub-8881468354499379/7061952582"))
        resValue ("string", "admob_appid", secretsProps.getProperty("ADMOB_APP", "ca-app-pub-8881468354499379~9931658509"))
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    kotlinOptions {
        jvmTarget = "11"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    // Core
    implementation(libs.androidx.core.ktx.v1120)
    implementation(libs.androidx.appcompat)
    implementation(libs.material)

    // Lifecycle
    implementation(libs.androidx.lifecycle.runtime.ktx.v262)

    // Compose
    implementation(libs.androidx.activity.compose.v190)
    implementation(platform(libs.androidx.compose.bom.v20251200))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    debugImplementation(libs.androidx.ui.tooling)
    debugImplementation(libs.androidx.ui.test.manifest)

    // Testing
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit.v116)
    androidTestImplementation(libs.androidx.espresso.core.v360)
    androidTestImplementation(libs.androidx.ui.test.junit4)

    // WorkManager
    implementation(libs.androidx.work.runtime.ktx.v281)

    // OkHttp
    implementation(libs.okhttp.v4110)

    // Play Services Ads
    implementation(libs.play.services.ads.v2240)
    implementation(libs.coil.v240)
    implementation(libs.androidx.swiperefreshlayout)

}
