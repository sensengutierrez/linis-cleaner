import org.jetbrains.kotlin.gradle.dsl.JvmTarget
plugins { kotlin("jvm") version "1.9.24" }
repositories {
    if (System.getenv("CI") != null) maven("https://maven-central.storage-download.googleapis.com/maven2/")
    mavenCentral()
}
val androidJar = "/usr/lib/android-sdk/platforms/android-23/android.jar"
sourceSets { main { kotlin.srcDir("app/src/main/kotlin"); java.srcDir("build/gen") } }
dependencies {
    compileOnly(files(androidJar))
}
java { sourceCompatibility = JavaVersion.VERSION_1_8; targetCompatibility = JavaVersion.VERSION_1_8 }
kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_1_8); freeCompilerArgs.addAll("-Xlambdas=class", "-Xsam-conversions=class", "-Xstring-concat=inline") } }
tasks.register<Copy>("runtimeLibs") { from(configurations.runtimeClasspath); into("build/libs-rt") }
