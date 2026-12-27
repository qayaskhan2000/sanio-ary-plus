import java.util.Properties

plugins {
    id("com.android.application")
}
// Signing details stay in keystore.properties, which is never uploaded.
val keyProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "com.saniotv.pk"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }
    defaultConfig {
        applicationId = "com.saniotv.aryplus"
        minSdk = 26
        targetSdk = 35
        versionCode = 5
        versionName = "1.4"
    }
    // tv: works on nearly every TV and most phones. phone64: newest phones that only run 64-bit apps.
    flavorDimensions += "device"
    productFlavors {
        create("tv") { dimension = "device" }
        create("phone64") { dimension = "device" }
    }
    packaging { jniLibs { useLegacyPackaging = true } }
    signingConfigs {
        if (keyProps.containsKey("storeFile")) {
            create("release") {
                storeFile = file(keyProps.getProperty("storeFile"))
                storePassword = keyProps.getProperty("storePassword")
                keyAlias = keyProps.getProperty("keyAlias")
                keyPassword = keyProps.getProperty("keyPassword")
            }
        }
    }
    buildTypes {
        release { signingConfig = signingConfigs.findByName("release") }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
val gecko = "162.0.20261218144139"

dependencies {
    "tvImplementation"("org.mozilla.geckoview:geckoview-armeabi-v7a:$gecko")
    "phone64Implementation"("org.mozilla.geckoview:geckoview-arm64-v8a:$gecko")
    implementation("androidx.activity:activity-ktx:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
}
