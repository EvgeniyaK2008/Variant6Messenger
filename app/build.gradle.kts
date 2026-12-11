plugins {
    id("com.android.application") version "9.0.1"
}

android {
    namespace = "ru.practice.variant6"
    compileSdk {
        version = release(36) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "ru.practice.variant6"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
    }

    flavorDimensions += "backend"
    productFlavors {
        create("online") {
            dimension = "backend"
            isDefault = true
        }
        create("demo") {
            dimension = "backend"
            applicationIdSuffix = ".demo"
        }
    }
}

dependencies {
    "onlineImplementation"("com.google.firebase:firebase-auth:23.2.1")
    "onlineImplementation"("com.google.firebase:firebase-database:21.0.0")
}
