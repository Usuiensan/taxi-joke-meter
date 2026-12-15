plugins {
    id("com.android.application")
    id("com.google.devtools.ksp")
    id("org.jetbrains.kotlin.plugin.compose")
}

android { namespace = "jp.usuiensan.taxijokemeter"; compileSdk = 37
    buildFeatures { compose = true; buildConfig = true }
    defaultConfig {
        applicationId = "jp.usuiensan.taxijokemeter"; minSdk = 26; targetSdk = 37; versionCode = providers.gradleProperty("versionCode").orNull?.toIntOrNull() ?: 1; versionName = providers.gradleProperty("versionName").orElse("0.1").get(); testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        val googleMapsApiKey = providers.gradleProperty("googleMapsApiKey").orElse(providers.gradleProperty("googleApiKey")).orElse("").get()
        buildConfigField("String", "GOOGLE_MAPS_API_KEY", "\"$googleMapsApiKey\"")
        val orsApiKey = providers.gradleProperty("orsApiKey").orElse("").get()
        buildConfigField("String", "ORS_API_KEY", "\"$orsApiKey\"")
    }
    buildTypes { release { isMinifyEnabled = false } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}

dependencies {
    implementation("androidx.core:core-ktx:1.17.0")
    implementation(platform("androidx.compose:compose-bom:2025.05.00"))
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("com.google.android.libraries.places:places:5.1.1")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.room:room-runtime:2.7.2")
    implementation("androidx.room:room-ktx:2.7.2")
    ksp("androidx.room:room-compiler:2.7.2")
    debugImplementation("androidx.compose.ui:ui-tooling")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:core:1.6.1")
}
