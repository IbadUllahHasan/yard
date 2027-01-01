package yard.drone.app.ui

import java.io.File
import java.nio.ByteBuffer
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * `drone.mesh` is what [droneShape] draws, worked out ahead because the soft shadows take too long on a phone.
 * After a change to the shape, write it again: `YARD_WRITE_DRONE=1 ./gradlew :app:testDebugUnitTest --tests '*DroneMeshTest' --rerun`
 */
class DroneMeshTest {
    private val file = File("src/main/assets/drone.mesh")
    private val drawn = droneShape().pack()

    init {
        if (System.getenv("YARD_WRITE_DRONE") != null) file.writeBytes(drawn)
    }

    private val shipped = DroneModel.unpack(ByteBuffer.wrap(file.readBytes()))
    private fun DroneModel.parts() = listOf(body, right, left, hub)

    @Test
    fun theFileIsWhatTheShapeDraws() {
        // Not byte by byte, because another computer may round the last digit differently.
        for ((a, b) in shipped.parts().zip(DroneModel.unpack(ByteBuffer.wrap(drawn)).parts())) {
            assertEquals(b.size, a.size)
            for ((f, g) in a.zip(b)) {
                assertEquals(g.pts.size, f.pts.size)
                assertEquals(g.color, f.color)
                assertEquals(g.finish, f.finish)
                for ((p, q) in f.pts.zip(g.pts)) assertTrue(abs(p.x - q.x) + abs(p.y - q.y) + abs(p.z - q.z) < 0.0001f)
            }
        }
    }

    @Test
    fun itStandsOnTheGroundAndIsAsLargeAsItFlies() {
        val all = shipped.body.flatMap { it.pts }
        assertEquals(0f, all.minOf { it.y }, 0.001f)
        // The same on both sides, and about as wide as the drone that the maps' gates were made for.
        assertEquals(0f, all.minOf { it.x } + all.maxOf { it.x }, 0.002f)
        assertTrue(all.maxOf { it.x } in 0.13f..0.17f)
        // The propellers clear the body and each other.
        for (m in Motors) assertTrue(all.none { it.y > m.y + 0.002f && kotlin.math.hypot(it.x - m.x, it.z - m.z) < PROP_REACH })
        assertTrue(Motors[1].x - Motors[0].x > 2 * PROP_REACH)
        assertTrue(Motors[0].z - Motors[2].z > 2 * PROP_REACH)
    }

    @Test
    fun itStaysLightEnoughForSlowPhones() {
        val triangles = shipped.body.sumOf { it.pts.size - 2 } + 4 * (shipped.right + shipped.hub).sumOf { it.pts.size - 2 }
        assertTrue("$triangles triangles", triangles < 10_500)
    }

    @Test
    fun whateverIsSeenLooksAtWhoeverSeesIt() {
        // From each of six sides, the first thing in the way has to face that side. Turned around, it would be black.
        val ways = listOf<(Vec3) -> Vec3>({ it }, { Vec3(it.y, it.z, it.x) }, { Vec3(it.z, it.x, it.y) })
        for (way in ways) for (side in listOf(1f, -1f)) {
            val nearest = HashMap<Pair<Int, Int>, Pair<Float, Float>>()
            for (face in shipped.body) for (i in 1 until face.pts.size - 1) {
                val (a, b, c) = listOf(0, i, i + 1).map { way(face.pts[it]) }
                val area = (b.x - a.x) * (c.y - a.y) - (c.x - a.x) * (b.y - a.y)
                if (abs(area) < 1e-9f) continue
                fun steps(of: (Vec3) -> Float) = listOf(a, b, c).map(of).let { (it.min() / STEP).toInt() - 1..(it.max() / STEP).toInt() + 1 }
                for (u in steps { it.x }) for (v in steps { it.y }) {
                    val x = (u + 0.37f) * STEP
                    val y = (v + 0.41f) * STEP
                    val s = ((x - a.x) * (c.y - a.y) - (c.x - a.x) * (y - a.y)) / area
                    val t = ((b.x - a.x) * (y - a.y) - (x - a.x) * (b.y - a.y)) / area
                    if (s < 0f || t < 0f || s + t > 1f) continue
                    val far = (a.z + s * (b.z - a.z) + t * (c.z - a.z)) * side
                    if (far > (nearest[u to v]?.first ?: -1f)) nearest[u to v] = far to way(face.normal).z * side
                }
            }
            val wrong = nearest.values.count { it.second < -0.3f }
            assertTrue("$wrong of ${nearest.size}", nearest.size > 1_000 && wrong * 200 < nearest.size)
        }
    }

    private companion object {
        const val STEP = 0.0015f
    }
}
