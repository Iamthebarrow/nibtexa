import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
    `java-test-fixtures` // the stand-in GitHub server, which the app's device tests use too
    alias(libs.plugins.kotlin.serialization)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(project(":core:export"))
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.jgit)

    testImplementation(libs.junit)

    testFixturesImplementation(libs.kotlinx.serialization.json)
}
