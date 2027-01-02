import java.net.URI
import java.security.MessageDigest
import java.util.Base64

plugins {
    kotlin("multiplatform") version "2.0.21"
}

val appCode = file("../app/src/main/java/yard/drone/app")

/** The app's own files that the website flies with, as they are. */
val shared = listOf(
    "physics/*.kt", "sim/*.kt", "protocol/*.kt", "audio/FlightSound.kt",
    "input/Controls.kt", "input/Gamepad.kt", "input/RemoteKeys.kt", "input/ControllerDesk.kt",
) + listOf(
    "City", "Coast", "Lakeside", "Neighbourhood", "OuterCity", "Courses", "Crowd", "Daily", "Daylight", "Drift", "Drone",
    "FlightWorld", "Graphics", "Life", "Moon", "Plain", "Props", "RemoteGuide", "ScenePainter", "Scenery", "School", "ScreenStay", "Sky",
    "StillShadows", "WaterMirror", "Weather", "WorldBuilder", "WorldMesh", "YardViewModel",
).map { "ui/$it.kt" }

/** What it needs from files that are mostly about Android's screens: these and nothing else from them. */
val excerpts = mapOf(
    "ui/BigMap.kt" to listOf("fun reachOf", "fun viewFromAbove", "fun onMap"),
    "ui/CameraRoll.kt" to listOf("class PictureSize", "fun photoSize", "fun filmSize"),
    "ui/FlightExtras.kt" to listOf(
        "fun percent", "fun summaryTitle", "fun longestLine", "fun clock", "fun raceClock", "fun startLine", "fun starReasons", "fun dailyLine", "fun streakLine",
        "fun bestLine", "YardViewModel.goal", "YardViewModel.goals", "fun splitLine", "fun stepLine",
    ),
    "ui/FlightScene.kt" to listOf("class CameraAxes", "fun cameraAxes", "fun placeOnCraft", "fun goalParts", "fun stepFaces", "fun lostAt", "fun ringFaces"),
    "ui/FlightSettings.kt" to listOf("enum class Units", "enum class StickSize"),
    "ui/MapPicture.kt" to listOf("fun seenFromAbove", "class Overhead", "fun pack"),
    "ui/Progress.kt" to listOf("object Progress"),
    "ui/Remark.kt" to listOf("class RemarkPlace", "fun remarkPlace"),
    "ui/SettingsMenu.kt" to listOf("enum class SideTab"),
    "ui/SmallMap.kt" to listOf("class MapWindow", "fun mapAround", "class MapGlyph", "fun mapPoint", "class HeadingArrow", "fun headingArrow"),
    "ui/SpeedTest.kt" to listOf("enum class SpeedLevel", "class SpeedResult", "class SpeedRun"),
    "ui/StartScreens.kt" to listOf("fun tourView", "val TOUR_MS", "fun mapLine"),
    "ui/Vibration.kt" to listOf("enum class Buzz"),
    "ui/YardApp.kt" to listOf(
        "val CAMERA_FOV_H_DEGREES", "fun fovAt", "fun crashMessage", "fun returnBlockedMessage", "fun distanceFromPad", "fun modeName",
        "class CameraPoint", "class HomeArrow", "fun cameraPoint", "fun homeArrow",
    ),
    "usb/RcLink.kt" to listOf("interface LinkPhase"),
)

val sharedCode = layout.buildDirectory.dir("shared")

val shareCode by tasks.registering(Sync::class) {
    from(appCode) { include(shared) }
    into(sharedCode.map { it.dir("yard/drone/app") })
}

val excerptCode = layout.buildDirectory.dir("excerpts")

/** Cuts a file where a new declaration starts at the left edge after an empty line, and keeps the ones it was asked for. */
val cutExcerpts by tasks.registering {
    inputs.files(excerpts.keys.map { appCode.resolve(it) })
    inputs.property("excerpts", excerpts)
    outputs.dir(excerptCode)
    val from = appCode
    val wanted = excerpts
    val into = excerptCode
    doLast {
        for ((name, names) in wanted) {
            val text = from.resolve(name).readText()
            val parts = text.split(Regex("\n\n(?=[^\\s}])"))
            val kept = names.map { what ->
                val found = parts.filter { Regex("^(?!import)[^\\s*/].*\\b${Regex.escape(what)}\\b", RegexOption.MULTILINE).containsMatchIn(it) }
                check(found.size == 1) { "$name has ${found.size} times \"$what\" in it. Is it gone, or does it have another name?" }
                found.single().trimEnd()
            }.distinct()
            val from = text.lineSequence().first { it.startsWith("package ") }
            val imports = listOf(
                "androidx.compose.runtime.*", "androidx.compose.ui.geometry.*", "androidx.compose.ui.unit.*", "kotlin.math.*",
                "yard.drone.app.physics.ObstacleKind", "yard.drone.app.sim.*",
            ).joinToString("\n") { "import $it" }
            into.get().file(name).asFile.apply { parentFile.mkdirs() }.writeText("$from\n\n$imports\n\n${kept.joinToString("\n\n")}\n")
        }
    }
}

/** The app's lessons speak of sticks. Words.kt says the same for the keyboard, and has to notice when the app's words change. */
val checkWords by tasks.registering {
    val words = file("src/jsMain/kotlin/yard/Words.kt")
    val code = fileTree(appCode) { include("ui/School.kt", "ui/YardViewModel.kt", "sim/Lesson.kt") }
    inputs.file(words)
    inputs.files(code)
    doLast {
        val app = code.files.joinToString("\n") { it.readText() }
        for (known in Regex("(?m)^ +\"(.+)\" to$").findAll(words.readText()).map { it.groupValues[1] }) {
            check(known in app) { "Words.kt has words for \"$known\", which the app no longer says." }
        }
    }
}

kotlin {
    js(IR) {
        browser()
        binaries.executable()
        compilerOptions {
            freeCompilerArgs.addAll("-Xallow-kotlin-package", "-nowarn")
        }
    }
    sourceSets {
        jsMain {
            kotlin.srcDir(shareCode.map { sharedCode.get() })
            kotlin.srcDir(cutExcerpts.map { excerptCode.get() })
        }
    }
}

/** The same version as the app has, in the build that Filament itself makes for browsers. */
val filamentVersion = "1.75.1"
val filamentSum = "03d01aaa9830657a4eccec7c8b814298bad27485abadf4c0b230fbd760935fef"
val filamentPack = layout.buildDirectory.file("filament/filament-v$filamentVersion-web.tgz")

val fetchFilament by tasks.registering {
    val from = "https://github.com/google/filament/releases/download/v$filamentVersion/filament-v$filamentVersion-web.tgz"
    val into = filamentPack
    val sum = filamentSum
    inputs.property("sum", sum)
    outputs.file(into)
    doLast {
        val bytes = URI(from).toURL().openStream().use { it.readBytes() }
        val found = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        check(found == sum) { "$from is not the file it was: $found" }
        into.get().asFile.writeBytes(bytes)
    }
}

/** The whole website, ready to be put on any server: build/site. */
val site by tasks.registering(Sync::class) {
    group = "build"
    val code = tasks.named("compileProductionExecutableKotlinJs")
    dependsOn(code, checkWords)
    from("src/page")
    from(layout.buildDirectory.dir("compileSync/js/main/productionExecutable/kotlin")) {
        include("yard-web.js")
        rename { "yard.js" }
    }
    from(fetchFilament.map { tarTree(resources.gzip(filamentPack)) }) {
        include("**/filament.js", "**/filament.wasm")
        eachFile { path = name }
        includeEmptyDirs = false
    }
    // What each map looks like, for the cards to choose from.
    from("../docs/pictures") { include("homes.webp", "lake.webp", "city.webp", "coast.webp") }
    from("../app/src/main/assets") { include("*.filamat", "drone.mesh", "NOTICES.txt") }
    into(layout.buildDirectory.dir("site"))
    doLast {
        // Some hosts refuse files of a kind they don't know, so these go in as text.
        val own = destinationDir.listFiles()!!.filter { it.extension in setOf("filamat", "mesh") }.sortedBy { it.name }
        val pack = destinationDir.resolve("materials.json")
        pack.writeText(own.joinToString(",\n", "{\n", "\n}\n") { "\"${it.name}\":\"${Base64.getEncoder().encodeToString(it.readBytes())}\"" })
        own.forEach { it.delete() }
        // The page shows how far it is, so it has to know how much there is to load.
        val needed = listOf(destinationDir.resolve("filament.wasm"), pack)
        val sizes = needed.joinToString(",", "{", "}") { "\"${it.name}\":${it.length()}" }
        destinationDir.resolve("index.html").apply { writeText(readText().replace("data-files='{}'", "data-files='$sizes'")) }
    }
}
