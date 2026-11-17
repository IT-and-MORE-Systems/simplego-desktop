// SENTINEL X build logic used by android/build.gradle.kts: plain Java, so that the Kotlin
// Gradle plugin of the root build script is the only one on the build classpath.
plugins {
    java
}

repositories {
    mavenCentral()
}

dependencies {
    implementation(gradleApi())
    testImplementation("junit:junit:4.13.2")
}
