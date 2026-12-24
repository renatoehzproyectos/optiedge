plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
    namespace = "com.optiedge"; compileSdk = 35
    defaultConfig { applicationId = "com.optiedge"; minSdk = 30; targetSdk = 35; versionCode = 32; versionName = "1.31" }
    buildTypes {
        release {
            isMinifyEnabled = true; isShrinkResources = true
            signingConfig = signingConfigs.getByName("debug")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")
}
