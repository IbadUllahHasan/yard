package yard.drone.app.ui

import androidx.compose.ui.graphics.Color
import yard.drone.app.physics.Obstacle
import yard.drone.app.physics.ObstacleKind
import yard.drone.app.sim.Activity
import yard.drone.app.sim.OnRoute
import yard.drone.app.sim.Route
import yard.drone.app.sim.Spot
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

/*
 * Whatever moves on a map by itself: cars, buses, people, boats and birds. Each follows a route by the clock.
 * Nothing here looks where it is going, because the routes are laid so that they never cross.
 */

/** What it is and how far off it is still worth drawing. [halfLength], [halfWidth] and [height] are what can be hit. */
internal enum class Being(val seen: Float, val hit: ObstacleKind?, val halfLength: Float = 0f, val halfWidth: Float = 0f, val height: Float = 0f) {
    CAR(420f, ObstacleKind.CAR, 2.15f, 0.88f, 1.45f),
    VAN(420f, ObstacleKind.CAR, 2.6f, 0.98f, 2.25f),
    BUS(520f, ObstacleKind.BUS, 4.6f, 1.2f, 3f),
    WALKER(130f, null),
    MOTORBOAT(700f, ObstacleKind.BOAT, 2.9f, 1.05f, 1.6f),
    TOUR_BOAT(900f, ObstacleKind.BOAT, 9f, 2.3f, 2.5f),
    FISHING_BOAT(900f, ObstacleKind.BOAT, 4.6f, 1.6f, 3f),
    BIRD(260f, null),
}

/** One of them. [start] is how many seconds ahead of the clock it is, and [look] picks its color. */
internal class Mover(
    val being: Being,
    val route: Route,
    val start: Float,
    val look: Int,
    /** The height of its feet, wheels or keel at a spot. */
    val floor: (Float, Float) -> Float,
) {
    /** Where it is. Both ends of a long one follow the street, so that its tail does not swing out in a corner. */
    fun at(time: Float): OnRoute {
        val now = time + start
        if (being != Being.BUS && being != Being.VAN) return route.at(now)
        val front = route.at(now + AXLE_S)
        val back = route.at(now - AXLE_S)
        val yaw = Math.toDegrees(kotlin.math.atan2((front.x - back.x).toDouble(), (front.z - back.z).toDouble())).toFloat()
        return OnRoute((front.x + back.x) / 2f, (front.z + back.z) / 2f, yaw)
    }

    private companion object {
        const val AXLE_S = 0.5f
    }
}

/** A part of the picture and where it is now. [model] is its place in [LifeModels.all]. */
internal class Pose(val model: Int) {
    var x = 0f
    var y = 0f
    var z = 0f
    var yawDeg = 0f
    var pitchDeg = 0f
    var rollDeg = 0f

    /** Has headlights. */
    var shines = false
}

/**
 * The drone touched somebody. [who] is their place in [Life.movers], and [at] when it was. The drone was [east]
 * and [north] of them, or [over] their head. They lean to their [side]: 1 is right.
 */
internal class Bump(val who: Int, val at: Float, val east: Float, val north: Float, val over: Boolean, val side: Float)

/** What people say to a pilot who bumps into them. Nobody is ever hurt. */
internal val BumpLines = listOf(
    "Hey! I'm walking here!",
    "Is that thing insured?",
    "My hair took an hour!",
    "Do I look like a landing pad?",
    "Personal space, please!",
    "I only went out for bread!",
    "Was that a hug?",
    "Did you get my good side?",
    "Biggest mosquito I ever saw!",
    "Ten points for aim. Zero for manners.",
    "Shoo! Go play with the birds!",
    "Tell your pilot to look up!",
)

/** For somebody who gets it twice in a row. */
internal val AgainLines = listOf("You again?", "Okay, now it's personal.", "Do we know each other?", "I'm telling the birds about you.")

internal class Life(val movers: List<Mover>) {
    /** The parts of everything close enough to [eye] to be seen, at a moment. Birds keep clear of the [drone]. */
    fun poses(time: Float, eye: Spot, drone: Spot?, zoom: Float = 1f, startled: Bump? = null): List<Pose> {
        val out = ArrayList<Pose>()
        for ((number, mover) in movers.withIndex()) {
            val at = mover.at(time)
            val away = hypot(at.x - eye.x, at.z - eye.z)
            if (away > mover.being.seen * zoom) continue
            when (mover.being) {
                Being.WALKER -> walk(out, mover, at.x, at.z, at.yawDeg, time, startled?.takeIf { it.who == number })
                Being.BIRD -> fly(out, mover, at.x, at.z, at.yawDeg, time, number, drone)
                else -> out += Pose(LifeModels.of(mover.being, mover.look)).also {
                    it.x = at.x
                    it.y = mover.floor(at.x, at.z)
                    it.z = at.z
                    it.yawDeg = at.yawDeg
                    it.shines = mover.being.hit != ObstacleKind.BOAT
                    if (mover.being.hit == ObstacleKind.BOAT) {
                        it.y += 0.05f * sin(time * 0.9f + number)
                        it.rollDeg = 1.4f * sin(time * 0.7f + number * 1.7f)
                    }
                }
            }
        }
        return out
    }

    private fun walk(out: MutableList<Pose>, mover: Mover, x: Float, z: Float, yawDeg: Float, time: Float, startled: Bump?) {
        // Whoever was bumped into hops, and leans away for a moment.
        val shock = if (startled == null) 0f else 1f - ((time - startled.at) / SHOCK_S).coerceIn(0f, 1f)
        val floor = mover.floor(x, z) + HOP * sin(((1f - shock) * 3f).coerceAtMost(1f) * PI.toFloat())
        // One step of each leg every second or so, which is what the speed of the routes needs.
        val stride = sin((time + mover.start) * 2f * PI.toFloat() * 0.95f)
        out += Pose(LifeModels.of(Being.WALKER, mover.look)).also {
            it.x = x
            it.y = floor + 0.02f * abs(stride)
            it.z = z
            it.yawDeg = yawDeg
            it.rollDeg = LEAN_DEG * shock * (startled?.side ?: 0f)
        }
        val side = Math.toRadians(yawDeg.toDouble())
        for (way in listOf(-1f, 1f)) out += Pose(LifeModels.LEG).also {
            it.x = x + way * 0.09f * kotlin.math.cos(side).toFloat()
            it.y = floor + HIP
            it.z = z - way * 0.09f * sin(side).toFloat()
            it.yawDeg = yawDeg
            it.pitchDeg = way * 27f * stride
        }
    }

    private fun fly(out: MutableList<Pose>, mover: Mover, x: Float, z: Float, yawDeg: Float, time: Float, number: Int, drone: Spot?) {
        // Each bird of a flock has a place of its own in it.
        var px = x + 5f * sin(number * 12.9f + time * 0.13f)
        var pz = z + 5f * sin(number * 78.2f + time * 0.11f)
        var py = mover.floor(x, z) + 3f * sin(number * 37.7f + time * 0.21f)
        if (drone != null) {
            val dx = px - drone.x
            val dy = py - drone.y
            val dz = pz - drone.z
            val near = kotlin.math.sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(0.1f)
            if (near < SHY) {
                val push = (SHY - near) / near
                px += dx * push
                py += dy * push * 0.5f + (SHY - near) * 0.4f
                pz += dz * push
            }
        }
        // A few beats, then a glide.
        val beat = sin(time * 0.6f + number * 2.1f)
        val wing = if (beat > -0.2f) 32f * sin(time * 15f + number) else 7f
        out += Pose(LifeModels.of(Being.BIRD, 0)).also { it.put(px, py, pz, yawDeg, 0f) }
        // The left wing is the right one turned around, so it flaps the other way.
        out += Pose(LifeModels.WING).also { it.put(px, py + 0.04f, pz, yawDeg, -wing) }
        out += Pose(LifeModels.WING).also { it.put(px, py + 0.04f, pz, yawDeg + 180f, -wing) }
    }

    private fun Pose.put(px: Float, py: Float, pz: Float, yaw: Float, roll: Float) {
        x = px
        y = py
        z = pz
        yawDeg = yaw
        rollDeg = roll
    }

    /** What the drone at a spot could hit in the next moment. */
    fun solids(time: Float, x: Float, z: Float): List<Obstacle> = movers.mapNotNull { mover ->
        val kind = mover.being.hit ?: return@mapNotNull null
        val at = mover.at(time)
        if (abs(at.x - x) > NEAR || abs(at.z - z) > NEAR) return@mapNotNull null
        val floor = mover.floor(at.x, at.z).toDouble()
        Obstacle.Turned(
            kind, at.x.toDouble(), at.z.toDouble(), at.yawDeg.toDouble(), mover.being.halfLength.toDouble(), mover.being.halfWidth.toDouble(),
            floor, floor + mover.being.height,
        )
    }

    /** Whether someone on foot is closer to the drone than a pilot may ever fly. */
    fun isTooCloseToPeople(time: Float, drone: Spot): Boolean = movers.any { mover ->
        if (mover.being != Being.WALKER) return@any false
        val at = mover.route.at(time + mover.start)
        if (abs(at.x - drone.x) > KEEP_AWAY || abs(at.z - drone.z) > KEEP_AWAY) return@any false
        Spot(at.x, mover.floor(at.x, at.z) + 1.2f, at.z).distance(drone.x, drone.y, drone.z) < KEEP_AWAY
    }

    /** Whom the [drone] touches now, or null. */
    fun bumped(time: Float, drone: Spot): Bump? {
        for ((number, mover) in movers.withIndex()) {
            if (mover.being != Being.WALKER) continue
            val at = mover.at(time)
            val east = drone.x - at.x
            val north = drone.z - at.z
            if (abs(east) > REACH || abs(north) > REACH || hypot(east, north) > REACH) continue
            val floor = mover.floor(at.x, at.z)
            if (drone.y < floor - 0.2f || drone.y > floor + TALL + 0.15f) continue
            val yaw = Math.toRadians(at.yawDeg.toDouble())
            val right = east * kotlin.math.cos(yaw).toFloat() - north * sin(yaw).toFloat()
            return Bump(number, time, east, north, over = drone.y > floor + 1.5f, side = if (right > 0f) -1f else 1f)
        }
        return null
    }

    /** Over the head of someone on foot, for what they say. */
    fun overHead(who: Int, time: Float): Spot {
        val mover = movers[who]
        val at = mover.at(time)
        return Spot(at.x, mover.floor(at.x, at.z) + TALL + 0.1f, at.z)
    }

    companion object {
        /** How close the middle of the drone comes to the middle of a person before they touch. */
        const val REACH = 0.55f
        private const val TALL = 1.78f
        private const val SHOCK_S = 1.1f
        private const val HOP = 0.16f
        private const val LEAN_DEG = 7f
        const val HIP = 0.86f
        const val KEEP_AWAY = 3f
        private const val SHY = 9f
        private const val NEAR = 16f

        /** Nobody drives over a landing target. */
        fun of(map: FlightMap, activity: Activity): Life {
            val all = lives.getValue(map).value
            if (activity != Activity.LANDING) return all
            val targets = courseOf(map).targets
            return Life(all.movers.filter { mover -> targets.none { mover.route.passes(it.x, it.z, 5f) && it.y < 3f } })
        }

        private val lives = FlightMap.entries.associateWith { map ->
            lazy {
                Life(
                    when (map) {
                        FlightMap.NEIGHBOURHOOD -> homesLife()
                        FlightMap.LAKESIDE -> lakeLife()
                        FlightMap.CITY -> cityLife()
                        FlightMap.COAST -> coastLife()
                    },
                )
            }
        }
    }
}

private const val WALK_SPEED = 1.3f
private const val LANE = 1.6f

private fun MutableList<Mover>.spread(route: Route, count: Int, random: Random, floor: (Float, Float) -> Float, being: () -> Being) {
    val first = random.nextFloat() * route.seconds
    // Not quite evenly, but never closer than half the even distance.
    repeat(count) { i ->
        val early = 0.25f * (random.nextFloat() - 0.5f)
        add(Mover(being(), route, first + (i + early) * route.seconds / count, random.nextInt(100), floor))
    }
}

private fun MutableList<Mover>.birds(x: Float, z: Float, wide: Float, height: Float, count: Int, random: Random) {
    val circle = List(8) { i ->
        val a = i * PI.toFloat() / 4f
        x + wide * sin(a) to z + wide * kotlin.math.cos(a)
    }
    val route = Route.loop(if (random.nextBoolean()) circle else circle.reversed(), wide * 0.8f, 8.5f)
    val first = random.nextFloat() * route.seconds
    repeat(count) { i -> add(Mover(Being.BIRD, route, first + i * 0.45f, 0) { _, _ -> height }) }
}

private fun homesLife(): List<Mover> = buildList {
    val random = Random(5)
    fun ring(out: Float) = floatArrayOf(-80f - out, -50f - out, 80f + out, 50f + out)
    fun drive(out: Float, clockwise: Boolean) {
        val (x0, z0, x1, z1) = ring(out)
        val route = Route.loop(Route.around(x0, z0, x1, z1, clockwise), 5.5f, 8f, 3.6f)
        spread(route, 4, random, { _, _ -> ROAD_Y }) { if (random.nextFloat() < 0.2f) Being.VAN else Being.CAR }
    }
    // On its own side of the street, traffic goes around the block one way, and across the street the other way.
    drive(-1.1f, clockwise = true)
    drive(1.1f, clockwise = false)
    val (x0, z0, x1, z1) = ring(-4.45f)
    spread(Route.loop(Route.around(x0, z0, x1, z1), 0.8f, WALK_SPEED), 11, random, { _, _ -> WALK_Y }) { Being.WALKER }
    birds(-20f, 60f, 32f, 24f, 7, random)
    birds(60f, -40f, 26f, 19f, 5, random)
}

/** A stretch of blocks that cars drive around, from block to block, both ends included. */
private class Stretch(val west: Int, val south: Int, val east: Int, val north: Int)

private fun cityLife(): List<Mover> = buildList {
    val random = Random(9)
    val taken = HashSet<Pair<Int, Int>>()
    val stretches = ArrayList<Stretch>()
    fun take(s: Stretch) {
        for (i in s.west..s.east) for (j in s.south..s.north) taken += i to j
        stretches += s
    }
    // The ones that cross the river, over two bridges each.
    for ((west, east) in listOf(-5 to -3, -2 to -1, 0 to 1, 2 to 4)) take(Stretch(west, 2, east, 4))
    for (j in -6..6) for (i in -6..6) {
        if (j == 3 || i to j in taken) continue
        val wide = 1 + random.nextInt(3)
        val tall = 1 + random.nextInt(2)
        fun free(w: Int, t: Int) = (i until i + w).all { a -> (j until j + t).all { c -> a <= 6 && c <= 6 && c != 3 && a to c !in taken } }
        val (w, t) = listOf(wide to tall, wide to 1, 1 to 1).first { (w, t) -> free(w, t) }
        take(Stretch(i, j, i + w - 1, j + t - 1))
    }
    val bus = Random(31)
    for (s in stretches) {
        val x0 = (s.west - 0.5f) * BLOCK + LANE
        val z0 = (s.south - 0.5f) * BLOCK + LANE
        val x1 = (s.east + 0.5f) * BLOCK - LANE
        val z1 = (s.north + 0.5f) * BLOCK - LANE
        // Always turning right, on the lane next to its own blocks, a car never crosses another's way.
        val route = Route.loop(Route.around(x0, z0, x1, z1), 7f, 10f, 4.2f)
        val length = 2f * (x1 - x0 + z1 - z0)
        spread(route, (length / 95f).toInt().coerceAtLeast(2), random, { _, _ -> ROAD_Y }) {
            when {
                bus.nextFloat() < 0.08f && length > 600f -> Being.BUS
                bus.nextFloat() < 0.18f -> Being.VAN
                else -> Being.CAR
            }
        }
    }
    for (i in -3..3) for (j in -3..2) {
        val x = i * BLOCK
        val z = j * BLOCK
        val out = when {
            i == 0 && j == 0 -> 32.4f
            // The houses further out come closer to the street.
            maxOf(abs(i), abs(j)) > 2 -> 31.6f
            else -> 30.6f
        }
        val clockwise = random.nextBoolean()
        val route = Route.loop(Route.around(x - out, z - out, x + out, z + out, clockwise), 1f, WALK_SPEED)
        spread(route, if (abs(i) < 2 && abs(j) < 2) 7 else 3, random, { _, _ -> WALK_Y }) { Being.WALKER }
    }
    for (z in listOf(RIVER_SOUTH - 1.15f, RIVER_NORTH + 1.15f)) {
        val route = Route.loop(Route.around(-505f, z - 0.2f, 505f, z + 0.2f), 0.15f, WALK_SPEED)
        spread(route, 26, random, { _, _ -> WALK_Y }) { Being.WALKER }
    }
    val river = Route.loop(Route.around(-560f, 219f, 560f, 261f), 20f, 4.5f, 2.5f)
    spread(river, 12, random, { _, _ -> RIVER_LEVEL }) { if (random.nextFloat() < 0.4f) Being.TOUR_BOAT else Being.MOTORBOAT }
    birds(10f, 25f, 30f, 27f, 8, random)
    birds(-30f, 235f, 40f, 16f, 9, random)
    birds(-160f, -90f, 34f, 48f, 6, random)
    birds(240f, 236f, 36f, 14f, 7, random)
}

private fun lakeLife(): List<Mover> = buildList {
    val random = Random(13)
    val world = builtWorld(FlightMap.LAKESIDE)
    val level = world.waterLevel
    val around = Route.loop(listOf(70f to 98f, 66f to 140f, 0f to 160f, -60f to 146f, -90f to 112f, -72f to 86f, 4f to 92f), 9f, 3.6f)
    spread(around, 3, random, { _, _ -> level }) { Being.MOTORBOAT }
    val floor = { x: Float, z: Float -> world.terrain.height(x.toDouble(), z.toDouble()).toFloat() }
    spread(Route.loop(listOf(8f to 18f, 14f to 34f, 30f to 36f, 36f to 24f), 3f, WALK_SPEED), 4, random, floor) { Being.WALKER }
    birds(0f, 100f, 42f, 13f, 9, random)
    birds(120f, 20f, 30f, 20f, 5, random)
    birds(-90f, 30f, 34f, 34f, 5, random)
}

private fun coastLife(): List<Mover> = buildList {
    val random = Random(17)
    val world = builtWorld(FlightMap.COAST)
    val level = world.waterLevel
    spread(Route.loop(Route.around(-230f, 226f, 230f, 262f), 14f, 4f, 2.6f), 6, random, { _, _ -> level }) {
        if (random.nextFloat() < 0.5f) Being.FISHING_BOAT else Being.MOTORBOAT
    }
    spread(Route.loop(Route.around(-420f, 330f, 420f, 420f), 40f, 5f), 3, random, { _, _ -> level }) { Being.TOUR_BOAT }
    val floor = { x: Float, z: Float -> world.terrain.height(x.toDouble(), z.toDouble()).toFloat() }
    spread(Route.loop(listOf(-158f to 34.2f, -140f to 38f, -122f to 36.6f, -122f to 34f, -140f to 35.2f, -158f to 31.6f), 0.6f, WALK_SPEED), 5, random, floor) { Being.WALKER }
    birds(-20f, 120f, 38f, 6f, 9, random)
    birds(105f, 80f, 34f, 27f, 8, random)
    birds(-130f, 50f, 30f, 10f, 6, random)
}

/** What each of them looks like, facing north with its feet, wheels or water line at height 0. */
internal object LifeModels {
    // Above [all], which is built from them: further down they would still be black by then.
    private val DARK = Color(0xFF1B1D20)
    private val WINDOWS = Color(0xFF26323B)
    private val HEAD = Color(0xFFF1EFD9)
    private val TAIL = Color(0xFF9C2A22)
    private val SKIN = Color(0xFFD9A07A)
    private val SHIRTS = listOf(0xFFB3352E, 0xFF2E5E9E, 0xFFE8E2D4, 0xFF3F7A38, 0xFFD9A441, 0xFF5B4A7A).map { Color(it) }
    private val HULLS = listOf(0xFFF7F5F0, 0xFFB3352E, 0xFF2E5E9E).map { Color(it) }
    private val VANS = listOf(0xFFF1F1EE, 0xFF4A6E8A, 0xFFD9A441).map { Color(it) }

    private val firsts = HashMap<Being, Int>()
    private var leg = 0
    private var wing = 0

    val all: List<List<WorldFace>> = buildList {
        fun looks(being: Being, colors: List<Color>, model: (Color) -> List<WorldFace>) {
            firsts[being] = size
            colors.forEach { add(model(it)) }
        }
        looks(Being.CAR, CARS, ::car)
        looks(Being.VAN, VANS, ::van)
        looks(Being.BUS, listOf(Color(0xFFC8402F)), ::bus)
        looks(Being.WALKER, SHIRTS, ::walker)
        looks(Being.MOTORBOAT, HULLS, ::motorboat)
        looks(Being.TOUR_BOAT, HULLS.take(1), ::tourBoat)
        looks(Being.FISHING_BOAT, HULLS.drop(1), ::fishingBoat)
        looks(Being.BIRD, HULLS.take(1), ::bird)
        leg = size
        add(built { box(-0.075f, -Life.HIP, -0.09f, 0.075f, 0f, 0.08f, Color(0xFF2B3A55)); box(-0.075f, -Life.HIP, 0.05f, 0.075f, -Life.HIP + 0.1f, 0.18f, Color(0xFF33291F)) })
        wing = size
        add(wingFaces())
    }
    val LEG: Int get() = leg
    val WING: Int get() = wing

    private val counts = mapOf(
        Being.CAR to CARS.size, Being.VAN to VANS.size, Being.WALKER to SHIRTS.size, Being.MOTORBOAT to HULLS.size, Being.FISHING_BOAT to 2,
    )

    fun of(being: Being, look: Int): Int = firsts.getValue(being) + look % (counts[being] ?: 1)

    private class Builder {
        val b = WorldBuilder()
        fun box(x0: Float, y0: Float, z0: Float, x1: Float, y1: Float, z1: Float, color: Color, finish: Finish = Finish.PAINT) =
            b.addBox(b.solid, x0, y0, z0, x1, y1, z1, color, finish)

        /** A box whose top is smaller than its foot, such as the cabin of a car or the bow of a boat. */
        fun taper(foot: FloatArray, y0: Float, top: FloatArray, y1: Float, color: Color, finish: Finish) {
            val (ax, az, bx, bz) = foot
            val (cx, cz, dx, dz) = top
            val low = listOf(Vec3(ax, y0, az), Vec3(bx, y0, az), Vec3(bx, y0, bz), Vec3(ax, y0, bz))
            val high = listOf(Vec3(cx, y1, cz), Vec3(dx, y1, cz), Vec3(dx, y1, dz), Vec3(cx, y1, dz))
            val ways = listOf(Vec3(0f, 0f, -1f), Vec3(1f, 0f, 0f), Vec3(0f, 0f, 1f), Vec3(-1f, 0f, 0f))
            for (i in 0..3) {
                val n = (i + 1) % 4
                val lean = when (i) {
                    0 -> cz - az
                    1 -> bx - dx
                    2 -> bz - dz
                    else -> cx - ax
                } / (y1 - y0)
                b.push(b.solid, listOf(low[i], low[n], high[n], high[i]), Vec3(ways[i].x, lean, ways[i].z), color, finish)
            }
            b.push(b.solid, high, Vec3(0f, 1f, 0f), color, finish)
            b.push(b.solid, low, Vec3(0f, -1f, 0f), color, finish)
        }
    }

    private fun built(add: Builder.() -> Unit): List<WorldFace> = Builder().apply(add).b.solid

    private fun Builder.wheels(half: Float, spots: List<Float>, r: Float) {
        for (z in spots) for (x in listOf(-half, half - 0.22f)) box(x, 0f, z - r, x + 0.22f, 2f * r, z + r, DARK, Finish.MATTE)
    }

    private fun Builder.lights(half: Float, front: Float, back: Float, y: Float) {
        for (side in listOf(-1f, 1f)) {
            val a = side * half - 0.2f
            box(a, y, front, a + 0.4f, y + 0.16f, front + 0.03f, HEAD, Finish.LAMP)
            box(a, y, back - 0.03f, a + 0.4f, y + 0.16f, back, TAIL, Finish.LAMP)
        }
    }

    private fun car(paint: Color) = built {
        box(-0.88f, 0.3f, -2.12f, 0.88f, 0.86f, 2.12f, paint)
        taper(floatArrayOf(-0.8f, -1.75f, 0.8f, 0.95f), 0.86f, floatArrayOf(-0.66f, -1.2f, 0.66f, 0.3f), 1.4f, WINDOWS, Finish.GLOSS)
        box(-0.66f, 1.4f, -1.2f, 0.66f, 1.45f, 0.3f, paint)
        wheels(0.9f, listOf(-1.3f, 1.3f), 0.31f)
        lights(0.6f, 2.12f, -2.12f, 0.58f)
    }

    private fun van(paint: Color) = built {
        box(-0.98f, 0.36f, -2.6f, 0.98f, 2.2f, 1.2f, paint)
        box(-0.98f, 0.36f, 1.2f, 0.98f, 1.15f, 2.6f, paint)
        taper(floatArrayOf(-0.96f, 1.2f, 0.96f, 2.35f), 1.15f, floatArrayOf(-0.9f, 1.2f, 0.9f, 1.55f), 2.1f, WINDOWS, Finish.GLOSS)
        wheels(1f, listOf(-1.6f, 1.65f), 0.36f)
        lights(0.7f, 2.6f, -2.6f, 0.7f)
    }

    private fun bus(paint: Color) = built {
        box(-1.2f, 0.4f, -4.6f, 1.2f, 1.25f, 4.6f, paint)
        box(-1.18f, 1.25f, -4.55f, 1.18f, 2.45f, 4.55f, WINDOWS, Finish.PANE)
        box(-1.2f, 2.45f, -4.6f, 1.2f, 2.95f, 4.6f, tint(paint, 1.1f))
        for (z in listOf(-4.6f, -2.3f, 0f, 2.3f, 4.45f)) for (x in listOf(-1.21f, 1.13f)) box(x, 1.25f, z, x + 0.08f, 2.45f, z + 0.14f, paint)
        wheels(1.22f, listOf(-2.8f, 3f), 0.48f)
        lights(0.85f, 4.6f, -4.6f, 0.75f)
    }

    private fun walker(shirt: Color) = built {
        box(-0.2f, Life.HIP - 0.04f, -0.11f, 0.2f, 1.45f, 0.11f, shirt, Finish.MATTE)
        for (x in listOf(-0.29f, 0.2f)) box(x, 0.85f, -0.06f, x + 0.09f, 1.42f, 0.06f, tint(shirt, 0.85f), Finish.MATTE)
        box(-0.1f, 1.5f, -0.11f, 0.1f, 1.74f, 0.11f, SKIN, Finish.MATTE)
        box(-0.11f, 1.66f, -0.13f, 0.11f, 1.78f, 0.08f, Color(0xFF3A2A1E), Finish.MATTE)
    }

    private fun motorboat(paint: Color) = built {
        taper(floatArrayOf(-0.7f, -2.8f, 0.7f, 1.4f), -0.3f, floatArrayOf(-1.05f, -2.9f, 1.05f, 1.6f), 0.6f, paint, Finish.PAINT)
        taper(floatArrayOf(-0.6f, 1.4f, 0.6f, 2f), -0.3f, floatArrayOf(-0.9f, 1.6f, 0.9f, 2.9f), 0.68f, paint, Finish.PAINT)
        box(-0.85f, 0.6f, -2.5f, 0.85f, 0.63f, 0.6f, WOOD, Finish.PLANKS)
        taper(floatArrayOf(-0.85f, 0.4f, 0.85f, 1.3f), 0.6f, floatArrayOf(-0.75f, 0.3f, 0.75f, 0.6f), 1.25f, WINDOWS, Finish.GLOSS)
        box(-0.22f, 0.63f, -0.6f, 0.22f, 1.2f, -0.2f, Color(0xFF2E5E9E), Finish.MATTE)
        box(-0.11f, 1.24f, -0.52f, 0.11f, 1.5f, -0.28f, SKIN, Finish.MATTE)
        box(-0.2f, 0.1f, -3.2f, 0.2f, 0.95f, -2.85f, DARK)
    }

    private fun tourBoat(paint: Color) = built {
        taper(floatArrayOf(-2f, -8.6f, 2f, 6.2f), -0.4f, floatArrayOf(-2.3f, -9f, 2.3f, 6.6f), 0.75f, paint, Finish.PAINT)
        taper(floatArrayOf(-1.7f, 6.2f, 1.7f, 7.6f), -0.4f, floatArrayOf(-2f, 6.6f, 2f, 9f), 0.85f, paint, Finish.PAINT)
        box(-2.32f, 0.45f, -9.02f, 2.32f, 0.6f, 6.62f, Color(0xFF2E5E9E))
        box(-1.95f, 0.75f, -7.4f, 1.95f, 2.2f, 5.4f, WINDOWS, Finish.PANE)
        for (i in 0..6) for (x in listOf(-1.99f, 1.91f)) box(x, 0.75f, -7.4f + i * 2.1f, x + 0.08f, 2.2f, -7.24f + i * 2.1f, TRIM)
        box(-2.1f, 2.2f, -7.7f, 2.1f, 2.36f, 5.8f, TRIM)
        box(-0.15f, 0.9f, 8.6f, 0.15f, 1.2f, 8.75f, HEAD, Finish.LAMP)
    }

    private fun fishingBoat(paint: Color) = built {
        taper(floatArrayOf(-1.2f, -4.4f, 1.2f, 2.4f), -0.4f, floatArrayOf(-1.6f, -4.6f, 1.6f, 2.8f), 0.95f, paint, Finish.PAINT)
        taper(floatArrayOf(-0.9f, 2.4f, 0.9f, 3.4f), -0.4f, floatArrayOf(-1.3f, 2.8f, 1.3f, 4.6f), 1.2f, paint, Finish.PAINT)
        box(-1.62f, 0.78f, -4.62f, 1.62f, 0.92f, 2.82f, TRIM)
        box(-0.95f, 0.95f, -0.4f, 0.95f, 2.7f, 1.9f, TRIM)
        box(-0.97f, 1.8f, -0.1f, 0.97f, 2.4f, 1.93f, WINDOWS, Finish.GLOSS)
        box(-1.1f, 2.7f, -0.6f, 1.1f, 2.82f, 2.1f, Color(0xFFB3352E))
        box(-0.06f, 2.8f, -0.2f, 0.06f, 4.8f, -0.08f, STEEL)
        box(-0.9f, 0.95f, -3.6f, 0.2f, 1.4f, -2.4f, Color(0xFFD9A441), Finish.MATTE)
        box(-0.1f, 4.8f, -0.24f, 0.1f, 5f, -0.04f, HEAD, Finish.LAMP)
    }

    private fun bird(white: Color) = built {
        taper(floatArrayOf(-0.05f, -0.2f, 0.05f, 0.16f), -0.06f, floatArrayOf(-0.07f, -0.24f, 0.07f, 0.2f), 0.06f, white, Finish.MATTE)
        box(-0.045f, 0f, 0.18f, 0.045f, 0.09f, 0.3f, white, Finish.MATTE)
        box(-0.015f, 0.02f, 0.3f, 0.015f, 0.05f, 0.38f, Color(0xFFE39B2E), Finish.MATTE)
        box(-0.07f, 0.01f, -0.4f, 0.07f, 0.03f, -0.22f, Color(0xFFD5D8DA), Finish.MATTE)
    }

    /** The right wing, from the body outward. Both of its sides show. */
    private fun wingFaces(): List<WorldFace> {
        val b = WorldBuilder()
        val inner = listOf(Vec3(0.04f, 0f, -0.1f), Vec3(0.36f, 0.05f, -0.09f), Vec3(0.36f, 0.05f, 0.09f), Vec3(0.04f, 0f, 0.11f))
        val outer = listOf(Vec3(0.36f, 0.05f, -0.09f), Vec3(0.68f, 0f, -0.08f), Vec3(0.68f, 0f, -0.02f), Vec3(0.36f, 0.05f, 0.09f))
        for (way in listOf(-1f, 1f)) {
            b.push(b.solid, inner, Vec3(0f, way, 0f), Color(0xFFB9C0C6))
            b.push(b.solid, outer, Vec3(0f, way, 0f), Color(0xFF8D979E))
        }
        return b.solid
    }
}

/** Writes where a [pose] is, as the sixteen numbers the graphics chip wants, column by column. */
internal fun placePose(pose: Pose, out: FloatArray) {
    val yaw = Math.toRadians(-pose.yawDeg.toDouble())
    val pitch = Math.toRadians(-pose.pitchDeg.toDouble())
    val roll = Math.toRadians(-pose.rollDeg.toDouble())
    val sy = sin(yaw).toFloat()
    val cy = kotlin.math.cos(yaw).toFloat()
    val sp = sin(pitch).toFloat()
    val cp = kotlin.math.cos(pitch).toFloat()
    val sr = sin(roll).toFloat()
    val cr = kotlin.math.cos(roll).toFloat()
    // First the roll, then the pitch, then the turn, as for the drone.
    out[0] = cr * cy + sr * sp * sy
    out[1] = sr * cp
    out[2] = -cr * sy + sr * sp * cy
    out[4] = -sr * cy + cr * sp * sy
    out[5] = cr * cp
    out[6] = sr * sy + cr * sp * cy
    out[8] = cp * sy
    out[9] = -sp
    out[10] = cp * cy
    out[3] = 0f
    out[7] = 0f
    out[11] = 0f
    out[12] = pose.x
    out[13] = pose.y
    out[14] = -pose.z
    out[15] = 1f
}
