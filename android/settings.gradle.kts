// On CI, Maven Central often answers 429 (Too Many Requests) to GitHub runners.
// Google's mirror of Maven Central is tried first there; local builds are unchanged.
pluginManagement {
    repositories {
        if (System.getenv("CI") != null) maven("https://maven-central.storage-download.googleapis.com/maven2/")
        gradlePluginPortal()
    }
}
rootProject.name = "linis"
