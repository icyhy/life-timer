plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

android {
    namespace = "org.lifetimer.app"
    compileSdk = 35
    buildToolsVersion = "35.0.0"
    defaultConfig {
        applicationId = "org.lifetimer.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 19
        versionName = "0.13.2"
        buildConfigField("boolean", "LOCAL_PROBE", "false")
        val sideBySide = providers.gradleProperty("sideBySide").isPresent
        if (sideBySide) applicationIdSuffix = ".trial"
        manifestPlaceholders["appLabel"] = if (sideBySide) "@string/trial_name" else "@string/app_name"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    sourceSets["main"].java.srcDir("../shared/src/main/java")
    if (providers.gradleProperty("localProbe").isPresent) {
        buildTypes.getByName("debug") {
            applicationIdSuffix = ".probe"
            buildConfigField("boolean", "LOCAL_PROBE", "true")
        }
        sourceSets["debug"].res.srcDir("src/localProbe/res")
    }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

ksp { arg("room.schemaLocation", file("schemas").absolutePath) }

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.7")
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
}

// Optional Android JVM tests. The normal unit-test task needs no simulated Android image.
if (providers.gradleProperty("simulateAndroid").isPresent) {
    android.sourceSets["test"].java.srcDir("src/simulation/java")
    android.sourceSets["test"].resources.srcDir("schemas")
    android.testOptions.unitTests.isIncludeAndroidResources = true
    dependencies {
        testImplementation("org.robolectric:robolectric:4.14.1")
    }
    tasks.withType<Test>().configureEach {
        System.getProperty("robolectric.dependency.dir")?.let { systemProperty("robolectric.dependency.dir",it) }
        systemProperty("robolectric.dependency.repo.url","https://repo.maven.apache.org/maven2")
    }
}
