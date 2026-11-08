// Pure Kotlin game engine: rules, dictionary, move generation and AI. No Android dependency.
plugins {
    id("org.jetbrains.kotlin.jvm")
}

java {
    sourceCompatibility = JavaVersion.VERSION_1_8
    targetCompatibility = JavaVersion.VERSION_1_8
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_1_8)
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}

tasks.test {
    // Tests load the real dictionary from the app assets.
    systemProperty("dawg.path", rootProject.file("app/src/main/assets/ods8.dawg").absolutePath)
    maxHeapSize = "1g"
}
