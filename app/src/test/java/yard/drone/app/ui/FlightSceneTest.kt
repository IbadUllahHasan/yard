package yard.drone.app.ui

import yard.drone.app.sim.AircraftState
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.abs
import kotlin.math.sqrt
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What is handed to the graphics chip. The chip itself is not there in these tests. */
class FlightSceneTest {
    @Test
    fun theVeilClosesFasterThanItOpens() {
        val veil = Veil()
        var nanos = 1_000_000_000L
        fun run(frames: Int, instant: Boolean = false) = repeat(frames) { nanos += 16_000_000L; veil.frame(nanos, instant) }
        run(30)
        assertEquals("dark until there is something to see", 1f, veil.shade, 0f)
        veil.open()
        run(10)
        assertTrue(veil.shade in 0.3f..0.9f)
        run(30)
        assertEquals(0f, veil.shade, 0f)
        val closing = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined).launch { veil.close() }
        run(1, instant = true)
        assertEquals(1f, veil.shade, 0f)
        closing.cancel()
    }

    @Test
    fun the3dPictureAndTheHomeArrowLookTheSameWay() {
        for (yaw in listOf(0f, 40f, 90f, -135f, 180f)) {
            for (gimbal in listOf(0f, -30f, -90f)) {
                val craft = AircraftState.start().copy(x = 3f, y = 9f, z = -4f, yawDeg = yaw, gimbalDeg = gimbal)
                val axes = cameraAxes(craft)
                val seen = cameraPoint(12f, 2f, 7f, craft.x, craft.y, craft.z, yaw, gimbal)!!
                val to = doubleArrayOf(12 - axes.eye[0], 2 - axes.eye[1], -7 - axes.eye[2])
                val right = cross(axes.ahead, axes.up)
                assertEquals("yaw $yaw gimbal $gimbal", seen.x.toDouble(), dot(to, right), 1e-3)
                assertEquals("yaw $yaw gimbal $gimbal", seen.y.toDouble(), dot(to, axes.up), 1e-3)
                assertEquals("yaw $yaw gimbal $gimbal", seen.z.toDouble(), dot(to, axes.ahead), 1e-3)
            }
        }
    }

    @Test
    fun everyMapStaysLightEnoughForAPhone() {
        for (map in FlightMap.entries) {
            val all = meshParts(builtWorld(map))
            assertTrue(all.all { it.vertexCount <= 65_535 })
            for (x in -500..500 step 100) for (z in -500..500 step 100) {
                val parts = all.filter { !it.isSmall || it.isNear(x.toFloat(), z.toFloat()) }
                val triangles = parts.sumOf { it.indexCount } / 3
                assertTrue("$map has $triangles triangles around $x, $z", triangles in 500..160_000)
                // Each part is at most one draw for the picture and one for the shadows.
                assertTrue("$map has ${parts.size} parts around $x, $z", parts.size <= 160)
            }
        }
    }

    @Test
    fun everyTriangleFacesTheWayItsLightSays() {
        for (map in FlightMap.entries) {
            for (part in meshParts(builtWorld(map))) {
                fun at(vertex: Int) = DoubleArray(3) { part.vertices.getFloat(vertex * VERTEX_BYTES + it * 4).toDouble() }
                for (i in 0 until part.indexCount step 3) {
                    val corners = List(3) { part.indices.getShort((i + it) * 2).toInt() and 0xFFFF }
                    val (a, b, c) = corners.map(::at)
                    val front = cross(minus(b, a), minus(c, a))
                    val size = sqrt(dot(front, front))
                    if (size < 1e-6) continue
                    val lit = ahead(DoubleArray(4) { part.vertices.getShort(corners[0] * VERTEX_BYTES + 12 + it * 2) / 32767.0 })
                    assertTrue("$map triangle at ${a.toList()}", dot(front, lit) / size > 0.2)
                }
            }
        }
    }

    @Test
    fun aDirectionSurvivesBeingPacked() {
        for (n in listOf(Vec3(0f, 1f, 0f), Vec3(0f, 0f, 1f), Vec3(0f, 0f, -1f), Vec3(-1f, 0f, 0f), unit(1f, -2f, -3f))) {
            val turn = facing(n.x, n.y, n.z)
            assertTrue(turn[3] > 0f)
            val back = ahead(DoubleArray(4) { turn[it].toDouble() })
            assertEquals(n.x.toDouble(), back[0], 1e-3)
            assertEquals(n.y.toDouble(), back[1], 1e-3)
            assertEquals(n.z.toDouble(), back[2], 1e-3)
        }
    }

    @Test
    fun everyMapKeepsTheHomePad() {
        for (map in FlightMap.entries) assertTrue(builtWorld(map).hasHomePad())
    }

    @Test
    fun theSkyIsBrightAtTheHorizonAndBlueAbove() {
        val size = 16
        val sky = Sky.picture(size, airOf(Daylight.DAY, Weather.CLEAR))
        assertEquals(size * size * 4 * 6, sky.remaining())
        fun red(face: Int, row: Int) = sky.get(((face * size + row) * size + size / 2) * 4).toInt() and 0xFF
        assertTrue(red(face = 4, row = size / 2 - 1) > red(face = 2, row = size / 2) + 60)
        // Seen from high up, the haze goes on below eye level.
        val picture = Sky.picture(size, airOf(Daylight.DAY, Weather.CLEAR))
        val below = picture.get(((4 * size + size - 1) * size + size / 2) * 4).toInt() and 0xFF
        assertEquals(Daylight.DAY.horizon[0] * 255f, below.toFloat(), 12f)
    }

    @Test
    fun aSmoothPictureStaysSharp() {
        val auto = AutoSharpness()
        repeat(3_600) { assertFalse(auto.frame(16.7f)) }
        assertEquals(AutoSharpness.STEPS.first(), auto.now)
    }

    @Test
    fun aSlowPhoneGetsALighterPictureStepByStep() {
        val auto = AutoSharpness()
        val seen = ArrayList<Sharpness>()
        repeat(600) { if (auto.frame(33.4f)) seen += auto.now }
        // Two in a row come late at 60 a second. At an even 30 the same phone is on time, so it stays there.
        val even = AutoSharpness.STEPS.indexOfFirst { it.fps == 30 }
        assertEquals(AutoSharpness.STEPS.subList(1, even + 1), seen)
        repeat(1_200) { if (auto.frame(60f)) seen += auto.now }
        assertEquals(AutoSharpness.STEPS.drop(1), seen)
    }

    @Test
    fun aVerySlowPhoneSoonGetsTheLightestPicture() {
        val light = AutoSharpness.STEPS.indexOfFirst { it.plain }
        // As the Oppo A5s did: many times too slow, and even slower than a picture a second.
        for (gap in listOf(220f, 1_100f)) {
            val auto = AutoSharpness()
            var ms = 0f
            while (!auto.now.plain) {
                auto.frame(gap)
                ms += gap
                assertTrue("$gap", ms < 6_000f)
            }
            assertEquals(light, auto.step)
        }
    }

    @Test
    fun afterOneFailedTryASlowPhoneKeepsTheLightPicture() {
        val auto = AutoSharpness(start = AutoSharpness.STEPS.indexOfFirst { it.plain })
        var tries = 0
        var clock = 0f
        while (clock < 900_000f) {
            val gap = if (auto.now.plain) 33.3f else 100f
            clock += gap
            if (auto.frame(gap) && !auto.now.plain) tries++
        }
        assertEquals(1, tries)
        assertTrue(auto.now.plain)
    }

    @Test
    fun theSpeedTestSkipsWhatIsFarTooSlow() {
        val run = SpeedRun()
        while (!run.done) run.frame(if (run.level == SpeedLevel.LIGHTEST) 40f else 100f, null)
        assertEquals(listOf(SpeedLevel.LIGHTEST, SpeedLevel.LIGHT, SpeedLevel.LIGHTEST, SpeedLevel.LIGHT), run.results.map { it.level })
        assertEquals("This phone is slow for Yard. Auto will use the lightest picture there is.", speedAdvice(run.results))
    }

    @Test
    fun highGivesUpFramesBeforeItGivesUpItsLooks() {
        val high = AutoSharpness(AutoSharpness.HIGH_STEPS)
        repeat(3_000) { high.frame(33.4f) }
        assertEquals(30, high.now.fps)
        assertTrue(high.now.liveShadows && high.now.effects >= Effects.MANY && high.now.scale == 1f)
    }

    @Test
    fun aPhoneStartsWhereItWasTheLastTime() {
        val last = AutoSharpness(start = 5)
        assertEquals(AutoSharpness.STEPS[5], last.now)
        repeat(600) { assertFalse("no new try in the first 20 seconds", last.frame(33.4f)) }
        assertEquals("a number from another version", AutoSharpness.STEPS.last(), AutoSharpness(start = 99).now)
    }

    @Test
    fun loadingAMapIsNotHeldAgainstThePhone() {
        val auto = AutoSharpness()
        repeat(20) {
            auto.frame(3_000f)
            repeat(10) { assertFalse(auto.frame(120f)) }
        }
        assertEquals(AutoSharpness.STEPS.first(), auto.now)
    }

    @Test
    fun aVerySharpScreenIsDrawnWithFewerLines() {
        assertEquals(PictureSize(2340, 1080), drawnSize(2340, 1080))
        assertEquals(PictureSize(2316, 1080), drawnSize(3088, 1440))
        assertEquals("not worth a change", PictureSize(2400, 1176), drawnSize(2400, 1176))
    }

    @Test
    fun aGustSpeedsTheWaterUpAndNeverMovesItAtOnce() {
        val calm = WaterDrift()
        // Ten minutes in a light wind, and then a gust.
        repeat(36_000) { calm.step(1f / 60f, 0.3f, 0f) }
        val before = List(6) { calm.offset(it) }
        assertTrue(before.all { it in 0f..1024f })
        calm.step(1f / 60f, 1.2f, 0.4f)
        for (i in 0..5) {
            val moved = abs(calm.offset(i) - before[i]).let { minOf(it, 1024f - it) }
            assertTrue("ripple $i moved $moved", moved < 0.05f)
        }
        assertTrue("waves take a moment to rise", calm.blow < 0.35f)
        repeat(1_200) { calm.step(1f / 60f, 1.2f, 0f) }
        assertEquals(1.2f, calm.blow, 0.02f)
    }

    @Test
    fun aGustBendsTheRainAndDoesNotMoveIt() {
        val box = doubleArrayOf(26.0, 16.0, 26.0)
        val rain = RainFall(box)
        repeat(36_000) { rain.step(1f / 60f, doubleArrayOf(2.0, -9.0, 0.0)) }
        val eye = doubleArrayOf(3.0, 10.0, -4.0)
        val before = rain.seenFrom(eye)
        rain.step(1f / 60f, doubleArrayOf(12.0, -9.0, 5.0))
        val after = rain.seenFrom(eye)
        for (i in 0..2) assertTrue(abs(after[i] - before[i]).let { minOf(it, box[i].toFloat() - it) } < 0.25f)
    }

    @Test
    fun thePaintedShadowsCoverEachMapFinelyEnough() {
        for (map in FlightMap.entries) for (light in Daylight.entries) {
            val sun = airOf(light, Weather.CLEAR).sun
            val boxes = stillBoxes(meshParts(builtWorld(map)).filter { it.castsShadow }.map { it.center to it.half })
            val frame = SunFrame.around(sun, boxes)
            assertTrue("$map $light ${frame.width} x ${frame.height}", maxOf(frame.width, frame.height) < 1_700.0)
            val matrix = frame.toPicture()
            val camera = frame.camera()
            for ((at, half) in boxes) {
                val p = DoubleArray(3) { at[it].toDouble() + half[it] }
                val seen = DoubleArray(3) { row -> (0..2).sumOf { matrix[it * 4 + row] * p[it] } + matrix[12 + row] }
                assertTrue("$map $light ${seen.toList()}", seen.all { it in 0.0..1.0 })
                // The camera that paints them sees the same place at the same spot.
                val d = DoubleArray(3) { p[it] - camera[12 + it] }
                val local = DoubleArray(3) { c -> (0..2).sumOf { camera[c * 4 + it] * d[it] } }
                assertEquals(local[0] / frame.width + 0.5, seen[0], 1e-3)
                assertEquals(local[1] / frame.height + 0.5, seen[1], 1e-3)
                assertEquals(1.0 + local[2] / frame.depth, seen[2], 1e-3)
            }
        }
    }

    @Test
    fun theSpeedTestTakesAboutAMinuteAndSaysWhatItFound() {
        val run = SpeedRun()
        var ms = 0f
        while (!run.done) {
            val gap = if (run.level == SpeedLevel.FULL) 33.3f else 16.7f
            ms += gap
            run.frame(gap, 9f)
        }
        assertTrue("$ms", ms in 60_000f..80_000f)
        assertEquals(8, run.results.size)
        assertEquals(60f, run.results.first().fps, 1f)
        assertEquals(30f, run.results.last().slowest, 1f)
        assertEquals("Auto suits this phone best. It will look almost like High.", speedAdvice(run.results))
        val report = speedReport(run.results, "3.0", "Maker Model", "14", "2340 x 1080, 60 Hz", "none")
        assertTrue(report, report.contains("City, Full: 30 (30), graphics 9.0 ms"))
    }

    @Test
    fun theSharperPictureIsTriedAgainLessAndLessOften() {
        val auto = AutoSharpness()
        // This phone keeps up at every step but the sharpest.
        val raisedAt = ArrayList<Float>()
        var clock = 0f
        while (clock < 300_000f) {
            val gap = if (auto.now == AutoSharpness.STEPS.first()) 33.4f else 16.7f
            clock += gap
            if (auto.frame(gap) && auto.now == AutoSharpness.STEPS.first()) raisedAt += clock
        }
        val waits = raisedAt.zipWithNext { a, b -> b - a }
        assertTrue("$raisedAt", raisedAt.size in 3..7)
        assertTrue("$waits", waits.zipWithNext().all { (a, b) -> b > a * 1.5f || b > 100_000f })
    }

    @Test
    fun aPauseIsNotHeldAgainstThePhone() {
        val auto = AutoSharpness()
        repeat(50) { assertFalse(auto.frame(4_000f)) }
        assertEquals(1f, auto.now.scale)
    }

    @Test
    fun atSunsetTheSkyGlowsAroundTheSun() {
        val size = 32
        val sky = Sky.picture(size, airOf(Daylight.SUNSET, Weather.CLEAR))
        val sun = Daylight.SUNSET.sun
        // The sun is in the northwest, so it is on the side that looks north, face 5.
        assertTrue(sun[2] < 0f && sun[0] < 0f && sun[1] in 0.05f..0.3f)
        fun part(face: Int, row: Int, column: Int, i: Int) = sky.get(((face * size + row) * size + column) * 4 + i).toInt() and 0xFF
        val row = size / 2 - 3
        // Red against blue: warm on the left, toward the sun, and cool on the far side of the sky.
        val near = part(5, row, size - 1, 0) - part(5, row, size - 1, 2)
        val across = part(4, row, size - 1, 0) - part(4, row, size - 1, 2)
        assertTrue("$near $across", near > across + 60)
    }

    @Test
    fun theMirrorShowsEachPointOfTheWaterAtTheSamePlace() {
        val level = -1.2
        // Any camera will do: it stands at (3, 9, 5), looks down a little and to the side.
        val a = Math.toRadians(-20.0)
        val turn = Math.toRadians(35.0)
        val model = doubleArrayOf(
            cos(turn), 0.0, -sin(turn), 0.0,
            sin(turn) * sin(a), cos(a), cos(turn) * sin(a), 0.0,
            sin(turn) * cos(a), -sin(a), cos(turn) * cos(a), 0.0,
            3.0, 9.0, 5.0, 1.0,
        )
        val lens = WaterMirror.lens(2.0)
        val under = WaterMirror.mirrored(model, level)
        val cut = WaterMirror.cutAt(lens, under, level)
        val toMirror = WaterMirror.seenBy(lens, under)
        fun seen(projection: DoubleArray, camera: DoubleArray, p: DoubleArray): DoubleArray {
            val d = DoubleArray(3) { p[it] - camera[12 + it] }
            val local = DoubleArray(4) { c -> if (c == 3) 1.0 else (0..2).sumOf { camera[c * 4 + it] * d[it] } }
            val clip = DoubleArray(4) { r -> (0..3).sumOf { projection[it * 4 + r] * local[it] } }
            return DoubleArray(3) { clip[it] / clip[3] }
        }
        for ((x, z) in listOf(0.0 to -12.0, -14.0 to -20.0, -30.0 to -60.0)) {
            val real = seen(lens, model, doubleArrayOf(x, level, z))
            val mirrored = seen(cut, under, doubleArrayOf(x, level, z))
            assertEquals(real[0], mirrored[0], 1e-6)
            assertEquals(real[1], mirrored[1], 1e-6)
            // The water finds itself there too.
            val p = doubleArrayOf(x, level, z, 1.0)
            val spot = DoubleArray(4) { row -> (0..3).sumOf { toMirror[it * 4 + row] * p[it] } }
            assertEquals(real[0], spot[0] / spot[3], 1e-4)
            assertEquals(real[1], spot[1] / spot[3], 1e-4)
            // What is above the water is drawn, and what is below is cut off.
            assertTrue(seen(cut, under, doubleArrayOf(x, level + 2.0, z))[2] > -1.0)
            assertTrue(seen(cut, under, doubleArrayOf(x, level - 0.5, z))[2] < -1.0)
        }
    }

    private fun dot(a: DoubleArray, b: DoubleArray) = a[0] * b[0] + a[1] * b[1] + a[2] * b[2]

    private fun minus(a: DoubleArray, b: DoubleArray) = DoubleArray(3) { a[it] - b[it] }

    private fun cross(a: DoubleArray, b: DoubleArray) = doubleArrayOf(
        a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0],
    )

    /** Straight ahead (0, 0, 1) turned by a packed turn. */
    private fun ahead(q: DoubleArray): DoubleArray {
        val size = q.sumOf { it * it }
        assertTrue(abs(size - 1.0) < 1e-3)
        return doubleArrayOf(
            2 * (q[0] * q[2] + q[3] * q[1]), 2 * (q[1] * q[2] - q[3] * q[0]), 1 - 2 * (q[0] * q[0] + q[1] * q[1]),
        )
    }
}
