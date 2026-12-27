plugins {
    alias(libs.plugins.android)
    alias(libs.plugins.kotlin)
    alias(libs.plugins.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

android {
    namespace = "com.enoky.threedplayer"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.enoky.threedplayer"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    val keystore = providers.environmentVariable("PLAYER_KEYSTORE").orNull
    if (keystore != null) {
        val production =
            signingConfigs.create("production") {
                storeFile = file(keystore)
                storePassword = providers.environmentVariable("PLAYER_STORE_PASSWORD").get()
                keyAlias = providers.environmentVariable("PLAYER_KEY_ALIAS").get()
                keyPassword = providers.environmentVariable("PLAYER_KEY_PASSWORD").get()
            }
        buildTypes.getByName("release") { signingConfig = production }
    }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies {
    implementation(libs.exoplayer)
    implementation(libs.effect)
    implementation(libs.session)
    implementation(libs.ui)
    implementation(libs.room)
    ksp(libs.roomCompiler)
    implementation(libs.hilt)
    ksp(libs.hiltCompiler)
    implementation(platform("androidx.compose:compose-bom:2025.06.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core:1.7.8")
    implementation("androidx.compose.material3.adaptive:adaptive:1.1.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.1")
    implementation("androidx.datastore:datastore-preferences:1.1.7")
    implementation("androidx.documentfile:documentfile:1.0.1")
    implementation("io.coil-kt.coil3:coil-compose:3.2.0")
    implementation("io.coil-kt.coil3:coil-video:3.2.0")
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation(platform("androidx.compose:compose-bom:2025.06.01"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
