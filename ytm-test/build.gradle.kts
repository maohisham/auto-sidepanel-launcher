buildscript {
    repositories { google(); maven("https://maven-central.storage-download.googleapis.com/maven2/"); mavenCentral() }
    // the D8 inside AGP 8.10.1 cannot read the metadata of the newer Kotlin that InnerTubeX is built with
    dependencies { classpath("com.android.tools:r8:8.13.23") }
}
plugins {
    id("com.android.application") version "8.10.1" apply false
    id("org.jetbrains.kotlin.android") version "2.4.21" apply false
}
