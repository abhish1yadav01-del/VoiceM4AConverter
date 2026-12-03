plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.voicem4aconverter"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.voicem4aconverter"
        minSdk = 23
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }

    dependencies {
        implementation("com.github.reubennguyen224:Lame-Wrapper-Android:1.0.5")
    }
}
