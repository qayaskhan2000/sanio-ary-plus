buildscript {
    repositories {
        google()
        mavenCentral()
    }
    dependencies {
        // The web engine is built with this Kotlin version.
        classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.4.21")
    }
}

plugins {
    id("com.android.application") version "9.5.3" apply false
}
