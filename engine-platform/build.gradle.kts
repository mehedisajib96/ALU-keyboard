import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Android uses the JVM implementation. No macOS, Windows or Linux native targets are configured.
plugins {
    alias(libs.plugins.kotlin.multiplatform)
}

kotlin {
    compilerOptions { freeCompilerArgs.add("-Xexpect-actual-classes") }
    jvm { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }
    sourceSets {
        jvmTest.dependencies { implementation(libs.junit) }
    }
}

// CI runs ./gradlew test; on this multiplatform module the JVM tests are jvmTest.
if (tasks.findByName("test") == null) tasks.register("test") { dependsOn("jvmTest") }
