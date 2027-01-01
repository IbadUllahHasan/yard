// Yard in the browser. A build of its own, so that the Android app neither needs nor notices it.
// From the top folder: ./gradlew -p web site
pluginManagement {
    repositories {
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        mavenCentral()
    }
}

rootProject.name = "yard-web"
