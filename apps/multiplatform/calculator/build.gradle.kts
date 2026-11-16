// GrapheneOS ExactCalculator (Apache-2.0) with the crcalc library, see
// android/THIRD_PARTY_NOTICES.md. Dependencies as in its Android.bp.
plugins {
    id("com.android.library")
}

android {
    namespace = "com.android.calculator2"
    compileSdk = 36

    defaultConfig {
        minSdk = 26
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    implementation("androidx.annotation:annotation:1.9.1")
    implementation("androidx.core:core:1.13.1")
    implementation("androidx.gridlayout:gridlayout:1.1.0")
    implementation("androidx.recyclerview:recyclerview:1.3.0")
    implementation("androidx.viewpager:viewpager:1.0.0")
}
