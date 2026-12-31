package yard.drone.app.ui

import androidx.compose.ui.graphics.Color
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt

internal operator fun Vec3.plus(o: Vec3) = Vec3(x + o.x, y + o.y, z + o.z)
internal operator fun Vec3.minus(o: Vec3) = Vec3(x - o.x, y - o.y, z - o.z)
internal operator fun Vec3.times(k: Float) = Vec3(x * k, y * k, z * k)
internal fun Vec3.dot(o: Vec3) = x * o.x + y * o.y + z * o.z
internal fun Vec3.cross(o: Vec3) = Vec3(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)
internal fun Vec3.long() = sqrt(dot(this))
internal fun Vec3.unit() = unit(x, y, z)

/** One cut through a body: its middle, half its width, how far it goes up and down, and how square it is (2 is round). */
internal class Cut(val at: Vec3, val wide: Float, val up: Float, val down: Float, val square: Float)

internal fun cut(x: Float, y: Float, z: Float, wide: Float, up: Float, down: Float = up, square: Float = 2f) = Cut(Vec3(x, y, z), wide, up, down, square)

/** Builds rounded and flat-sided things. x is east, y up and z north, as on the maps. [detail] thins out what is round. */
internal class Shape(private val detail: Float = 1f) {
    private fun fewer(count: Int, step: Int, least: Int) = ((count * detail / step).let { kotlin.math.round(it) }.toInt() * step).coerceAtLeast(least)

    val faces = ArrayList<WorldFace>()

    /** A patch through rows of points. Each row goes around and closes on itself. */
    fun patch(rows: List<List<Vec3>>, finish: Finish, color: (Int, Int) -> Color) {
        val n = rows[0].size
        val mids = rows.map { row -> row.fold(Vec3(0f, 0f, 0f)) { a, b -> a + b } * (1f / n) }
        val isPole = rows.indices.map { r -> rows[r].all { (it - mids[r]).long() < 1e-6f } }
        val normals = rows.indices.map { r ->
            List(n) { c ->
                val along = rows[minOf(r + 1, rows.lastIndex)][c] - rows[max(r - 1, 0)][c]
                val around = rows[r][(c + 1) % n] - rows[r][(c + n - 1) % n]
                around.cross(along).let { if (it.long() < 1e-12f) Vec3(0f, 0f, 0f) else it.unit() }
            }
        }.toMutableList()
        for (r in rows.indices) if (isPole[r]) {
            val next = normals[if (r == 0) 1 else r - 1].fold(Vec3(0f, 0f, 0f)) { a, b -> a + b }.unit()
            normals[r] = List(n) { next }
        }
        var out = 0f
        for (r in rows.indices) for (c in 0 until n) out += normals[r][c].dot(rows[r][c] - mids[r])
        val way = if (out < 0f) -1f else 1f
        for (r in 0 until rows.lastIndex) for (c in 0 until n) {
            val d = (c + 1) % n
            val spots = ArrayList<Pair<Int, Int>>(4)
            spots += r to c
            if (!isPole[r]) spots += r to d
            if (!isPole[r + 1]) spots += r + 1 to d
            spots += r + 1 to c
            if (spots.size < 3) continue
            val pts = spots.map { rows[it.first][it.second] }
            val ns = spots.map { normals[it.first][it.second] * way }
            val flat = ns.fold(Vec3(0f, 0f, 0f)) { a, b -> a + b }.unit()
            faces += WorldFace(pts, flat, color(r, c), finish, normals = ns)
        }
    }

    fun patch(rows: List<List<Vec3>>, finish: Finish, color: Color) = patch(rows, finish) { _, _ -> color }

    /**
     * A body through [cuts], smooth from one to the next, with ends rounded by [round] meters.
     * It is upright: the cuts stand across the way it goes.
     */
    fun body(cuts: List<Cut>, color: Color, finish: Finish, sides: Int = 24, between: Int = 4, round: Float = 0.004f, roundEnd: Float = round) {
        @Suppress("NAME_SHADOWING") val sides = fewer(sides, 4, 8)
        @Suppress("NAME_SHADOWING") val between = fewer(between, 1, 1)
        val all = ArrayList<Cut>()
        for (i in 0 until cuts.lastIndex) for (k in 0 until between) all += blend(cuts, i, k / between.toFloat())
        all += cuts.last()
        val rows = ArrayList<List<Vec3>>()
        fun row(i: Int, less: Float = 0f, further: Float = 0f) {
            val c = all[i]
            val way = (all[minOf(i + 1, all.lastIndex)].at - all[max(i - 1, 0)].at).unit()
            val right = if (abs(way.y) > 0.9f) Vec3(1f, 0f, 0f) else way.cross(Vec3(0f, 1f, 0f)).unit()
            val up = right.cross(way).unit()
            val small = less.coerceAtMost(minOf(c.wide, minOf(c.up, c.down).coerceAtLeast(1e-4f)) * 0.98f)
            rows += ring(c.wide - small, (c.up - small).coerceAtLeast(1e-5f), (c.down - small).coerceAtLeast(1e-5f), c.square, sides)
                .map { (a, b) -> c.at + right * a + up * b + way * further }
        }
        fun point(i: Int, further: Float) {
            val way = (all[minOf(i + 1, all.lastIndex)].at - all[max(i - 1, 0)].at).unit()
            rows += List(sides) { all[i].at + way * further }
        }
        point(0, -round)
        for (k in 0 until CAP) {
            val a = PI.toFloat() / 2f * k / CAP
            row(0, round * (1f - sin(a)), -round * cos(a))
        }
        for (i in all.indices) row(i)
        for (k in CAP - 1 downTo 0) {
            val a = PI.toFloat() / 2f * k / CAP
            row(all.lastIndex, roundEnd * (1f - sin(a)), roundEnd * cos(a))
        }
        point(all.lastIndex, roundEnd)
        patch(rows, finish, color)
    }

    /** Turned on a lathe: [profile] is distance from the axis and height. Goes smoothly from point to point. */
    fun turned(at: Vec3, profile: List<Pair<Float, Float>>, color: Color, finish: Finish, sides: Int = 20, axis: Vec3 = Vec3(0f, 1f, 0f)) {
        @Suppress("NAME_SHADOWING") val sides = fewer(sides, 2, 8)
        val side = if (abs(axis.y) > 0.9f) Vec3(1f, 0f, 0f) else axis.cross(Vec3(0f, 1f, 0f)).unit()
        val other = axis.cross(side).unit()
        val rows = profile.map { (r, h) ->
            List(sides) { i ->
                val a = 2f * PI.toFloat() * i / sides
                at + axis * h + side * (r * cos(a)) + other * (r * sin(a))
            }
        }
        patch(rows, finish, color)
    }

    /** Several smooth pieces with sharp edges between them. */
    fun turned(at: Vec3, color: Color, finish: Finish, sides: Int, vararg corners: Pair<Float, Float>, axis: Vec3 = Vec3(0f, 1f, 0f)) {
        for (i in 0 until corners.size - 1) turnedFlat(at, corners[i], corners[i + 1], color, finish, fewer(sides, 2, 8), axis)
    }

    private fun turnedFlat(at: Vec3, a: Pair<Float, Float>, b: Pair<Float, Float>, color: Color, finish: Finish, sides: Int, axis: Vec3) {
        // Which side is outside follows from the way it goes: up along the outside, then in over the top.
        val out = Vec3(b.second - a.second, a.first - b.first, 0f).unit()
        val side = if (abs(axis.y) > 0.9f) Vec3(1f, 0f, 0f) else axis.cross(Vec3(0f, 1f, 0f)).unit()
        val other = axis.cross(side).unit()
        fun way(i: Int): Vec3 = (2f * PI.toFloat() * i / sides).let { side * cos(it) + other * sin(it) }
        for (i in 0 until sides) {
            val ways = listOf(way(i), way(i + 1))
            val pts = ArrayList<Vec3>()
            val ns = ArrayList<Vec3>()
            fun add(w: Vec3, p: Pair<Float, Float>) {
                pts += at + axis * p.second + w * p.first
                ns += (w * out.x + axis * out.y).unit()
            }
            add(ways[0], a)
            if (a.first > 1e-6f) add(ways[1], a)
            if (b.first > 1e-6f) add(ways[1], b)
            add(ways[0], b)
            if (pts.size > 2) faces += WorldFace(pts, ns.fold(Vec3(0f, 0f, 0f)) { x, y -> x + y }.unit(), color, finish, normals = ns)
        }
    }

    /** A soft-edged block. [turn] is around the upright axis, in radians. */
    fun block(at: Vec3, half: Vec3, color: Color, finish: Finish, plan: Float = 4f, rise: Float = 4f, sides: Int = 20, levels: Int = 8, turn: Float = 0f) {
        @Suppress("NAME_SHADOWING") val sides = fewer(sides, 4, 8)
        @Suppress("NAME_SHADOWING") val levels = fewer(levels, 2, 4)
        val rows = List(levels + 1) { k ->
            val a = PI.toFloat() * (k.toFloat() / levels - 0.5f)
            val share = power(cos(a).coerceAtLeast(0f), 2f / rise)
            val y = power(sin(a), 2f / rise) * half.y
            if (k == 0 || k == levels) List(sides) { at + Vec3(0f, sign(sin(a)) * half.y, 0f) }
            else ring(half.x * share, half.z * share, half.z * share, plan, sides).map { (x, z) ->
                at + Vec3(x * cos(turn) + z * sin(turn), y, -x * sin(turn) + z * cos(turn))
            }
        }
        patch(rows, finish, color)
    }

    /**
     * A solid with flat sides and soft edges, through [rings] of the same number of corners, closed at both ends.
     * Every edge is rounded by about [soft] meters, and the flat sides stay flat.
     */
    fun plates(rings: List<List<Vec3>>, soft: Float, color: Color, finish: Finish) {
        fun toward(from: Vec3, to: Vec3): Vec3 = (to - from).let { d -> if (d.long() < 1e-7f) from else from + d * minOf(soft / d.long(), 0.4f) }
        fun bend(a: Vec3, p: Vec3, b: Vec3) = toward(p, a).let { q -> toward(p, b).let { r -> listOf(q, (q + p * 2f + r) * 0.25f, r) } }
        fun turn(a: Vec3, p: Vec3, b: Vec3) = if ((p - a).long() < 1e-6f || (b - p).long() < 1e-6f) 0f else acos((p - a).unit().dot((b - p).unit()).coerceIn(-1f, 1f))
        val n = rings[0].size
        val bent = List(n) { c -> rings.any { turn(it[(c + n - 1) % n], it[c], it[(c + 1) % n]) > 0.2f } }
        val wide = rings.map { ring -> (0 until n).flatMap { c -> if (bent[c]) bend(ring[(c + n - 1) % n], ring[c], ring[(c + 1) % n]) else listOf(ring[c]) } }
        fun middle(ring: List<Vec3>) = ring.fold(Vec3(0f, 0f, 0f)) { a, b -> a + b } * (1f / ring.size)
        val rows = ArrayList<List<Vec3>>()
        for (r in wide.indices) {
            val three = wide[r].indices.map { c -> bend(if (r == 0) middle(wide[0]) else wide[r - 1][c], wide[r][c], if (r == wide.lastIndex) middle(wide[r]) else wide[r + 1][c]) }
            for (k in 0..2) rows += three.map { it[k] }
        }
        val m = rows[0].size
        val flat = ArrayList<List<Vec3>>()
        for (r in 0 until rows.lastIndex) for (c in 0 until m) flat += listOf(rows[r][c], rows[r][(c + 1) % m], rows[r + 1][(c + 1) % m], rows[r + 1][c])
        for ((k, row) in listOf(rows.first(), rows.last()).withIndex()) for (i in 0 until m / 2 - (1 - m % 2)) {
            val four = listOf(row[i], row[i + 1], row[m - 2 - i], row[m - 1 - i]).distinct()
            if (four.size > 2) flat += if (k == 0) four.reversed() else four
        }
        // Twice the area, and the way it looks.
        fun face(p: List<Vec3>) = if (p.size == 3) (p[1] - p[0]).cross(p[2] - p[0]) else (p[2] - p[0]).cross(p[3] - p[1])
        val whole = flat.map { face(it) }
        val core = middle(rows.flatten())
        val way = if (flat.indices.sumOf { ((flat[it][0] - core).dot(whole[it])).toDouble() } < 0) -1f else 1f
        fun key(p: Vec3) = Triple((p.x * 1e5f).toInt(), (p.y * 1e5f).toInt(), (p.z * 1e5f).toInt())
        val around = HashMap<Triple<Int, Int, Int>, ArrayList<Int>>()
        for ((i, f) in flat.withIndex()) for (p in f) around.getOrPut(key(p)) { ArrayList() } += i
        for ((i, f) in flat.withIndex()) {
            if (whole[i].long() < 1e-11f) continue
            val own = whole[i].unit()
            val ns = f.map { p ->
                around.getValue(key(p)).filter { whole[it].long() > 1e-11f && whole[it].unit().dot(own) > 0.6f }
                    .fold(Vec3(0f, 0f, 0f)) { a, b -> a + whole[b] }.unit() * way
            }
            faces += WorldFace(f, own * way, color, finish, normals = ns)
        }
    }

    /** A straight-sided bar along [path]. Each stop has half its width along [side] and half its thickness across it. */
    fun bar(path: List<Vec3>, side: (Vec3) -> Vec3, half: List<Pair<Float, Float>>, soft: Float, color: Color, finish: Finish) = plates(
        path.indices.map { i ->
            val way = (path[minOf(i + 1, path.lastIndex)] - path[max(i - 1, 0)]).unit()
            val a = side(way)
            val b = a.cross(way).unit()
            val (w, t) = half[i]
            listOf(path[i] + a * w + b * t, path[i] - a * w + b * t, path[i] - a * w - b * t, path[i] + a * w - b * t)
        }, soft, color, finish,
    )

    /** A flat inlay that looks along [out]: [wide] by [high] with cut or round corners of [corner] meters. */
    fun inlay(at: Vec3, out: Vec3, wide: Float, high: Float, corner: Float, color: Color, finish: Finish, steps: Int = 3) {
        val n = out.unit()
        val right = (if (abs(n.y) > 0.9f) Vec3(1f, 0f, 0f) else Vec3(0f, 1f, 0f).cross(n)).unit()
        val up = n.cross(right).unit()
        val pts = (0..3).flatMap { q ->
            val sx = if (q == 0 || q == 3) 1f else -1f
            val sy = if (q < 2) 1f else -1f
            (0..steps).map { k ->
                val a = PI.toFloat() / 2f * (q + k / steps.toFloat())
                at + right * (sx * (wide / 2f - corner) + cos(a) * corner) + up * (sy * (high / 2f - corner) + sin(a) * corner)
            }
        }
        faces += WorldFace(pts, n, color, finish, normals = pts.map { n })
    }

    /** Broad blades like paddles, each on a post of its own [post] meters from the middle, with a straight end. */
    fun paddles(reach: Float, chord: Float, post: Float, left: Boolean, color: Color, tip: Color, tipFrom: Float) {
        val stops = listOf(0f, 0.05f, 0.12f, 0.22f, 0.34f, 0.48f, 0.62f, 0.76f, tipFrom, tipFrom + 0.004f, 0.985f, 1f)
        val wides = listOf(0.30f, 0.32f, 0.48f, 0.76f, 0.96f, 1f, 0.95f, 0.83f, 0.66f, 0.65f, 0.50f, 0.36f)
        for (b in 0..1) {
            val turn = PI.toFloat() * b
            val rows = stops.mapIndexed { s, t ->
                val wide = chord * wides[s]
                val twist = Math.toRadians((22f - 15f * t).toDouble()).toFloat() * smooth(0f, 0.2f, t)
                val sweep = -chord * 0.16f * sin(PI.toFloat() * t) + chord * 0.10f * t
                val thick = 0.0016f * (1.2f - 0.7f * t)
                List(8) { i ->
                    val a = 2f * PI.toFloat() * i / 8
                    val u = cos(a) * wide / 2f
                    val v = sin(a) * thick + 0.07f * wide * (1f - (2f * u / wide).pow(2)) * smooth(0f, 0.2f, t)
                    val x = post + t * (reach - post)
                    val z = (u * cos(twist) - v * sin(twist) + sweep) * if (left) -1f else 1f
                    val y = 0.0045f + u * sin(twist) + v * cos(twist) + 0.003f * t * t
                    Vec3(x * cos(turn) + z * sin(turn), y, -x * sin(turn) + z * cos(turn))
                }
            }
            patch(rows + listOf(List(8) { rows.last().fold(Vec3(0f, 0f, 0f)) { p, q -> p + q } * (1f / 8) }), Finish.SATIN) { r, _ -> if (r >= 8) tip else color }
        }
    }

    private fun blend(cuts: List<Cut>, i: Int, t: Float): Cut {
        val a = cuts[max(i - 1, 0)]
        val b = cuts[i]
        val c = cuts[i + 1]
        val d = cuts[minOf(i + 2, cuts.lastIndex)]
        fun mix(get: (Cut) -> Float): Float {
            val (p, q, r, s) = listOf(get(a), get(b), get(c), get(d))
            // Without overshooting what it goes through.
            val m1 = if ((q - p) * (r - q) <= 0f) 0f else (r - p) / 2f
            val m2 = if ((r - q) * (s - r) <= 0f) 0f else (s - q) / 2f
            val t2 = t * t
            val t3 = t2 * t
            return (2 * t3 - 3 * t2 + 1) * q + (t3 - 2 * t2 + t) * m1 + (-2 * t3 + 3 * t2) * r + (t3 - t2) * m2
        }
        return Cut(Vec3(mix { it.at.x }, mix { it.at.y }, mix { it.at.z }), mix { it.wide }, mix { it.up }, mix { it.down }, mix { it.square })
    }

    companion object {
        private const val CAP = 2

        internal fun smooth(low: Float, high: Float, value: Float): Float {
            val t = ((value - low) / (high - low)).coerceIn(0f, 1f)
            return t * t * (3f - 2f * t)
        }

        private fun power(v: Float, e: Float) = sign(v) * abs(v).pow(e)

        /** Points around a rounded box, closer together where it bends. */
        private fun ring(wide: Float, up: Float, down: Float, square: Float, count: Int): List<Pair<Float, Float>> {
            val fine = 240
            val pts = List(fine) { i ->
                val a = 2f * PI.toFloat() * i / fine
                val y = power(sin(a), 2f / square)
                power(cos(a), 2f / square) * wide to y * if (y > 0) up else down
            }
            val size = wide + up + down
            val spent = FloatArray(fine + 1)
            for (i in 0 until fine) {
                val p = pts[(i + fine - 1) % fine]
                val q = pts[i]
                val r = pts[(i + 1) % fine]
                val ax = q.first - p.first
                val ay = q.second - p.second
                val bx = r.first - q.first
                val by = r.second - q.second
                val la = hypot(ax, ay)
                val lb = hypot(bx, by)
                val bend = if (la < 1e-9f || lb < 1e-9f) 0f else acos(((ax * bx + ay * by) / (la * lb)).coerceIn(-1f, 1f))
                spent[i + 1] = spent[i] + lb / size * 0.8f + bend
            }
            var at = 0
            return List(count) { i ->
                val want = spent[fine] * i / count
                while (at < fine - 1 && spent[at + 1] <= want) at++
                val t = ((want - spent[at]) / (spent[at + 1] - spent[at]).coerceAtLeast(1e-9f)).coerceIn(0f, 1f)
                val p = pts[at]
                val q = pts[(at + 1) % fine]
                p.first + (q.first - p.first) * t to p.second + (q.second - p.second) * t
            }
        }
    }
}

/** Darkens every corner by how much of the thing itself stands around it. */
internal fun shaded(faces: List<WorldFace>, reach: Float = 0.09f, depth: Float = 0.75f): List<WorldFace> {
    val tris = ArrayList<FloatArray>()
    for (f in faces) for (i in 1 until f.pts.size - 1) {
        val a = f.pts[0]
        val e = f.pts[i] - a
        val g = f.pts[i + 1] - a
        val m = (f.pts[0] + f.pts[i] + f.pts[i + 1]) * (1f / 3f)
        val r = maxOf((a - m).long(), (f.pts[i] - m).long(), (f.pts[i + 1] - m).long())
        tris += floatArrayOf(a.x, a.y, a.z, e.x, e.y, e.z, g.x, g.y, g.z, m.x, m.y, m.z, r)
    }
    val rays = List(40) { i ->
        val z = (i + 0.5f) / 40f
        val a = i * 2.39996f
        val r = sqrt(1f - z)
        Vec3(r * cos(a), r * sin(a), sqrt(z))
    }
    fun open(p: Vec3, n: Vec3): Float {
        val near = tris.filter { t -> hypot(hypot(t[9] - p.x, t[10] - p.y), t[11] - p.z) < reach + t[12] }
        val s = (if (abs(n.y) < 0.9f) n.cross(Vec3(0f, 1f, 0f)) else n.cross(Vec3(1f, 0f, 0f))).unit()
        val u = n.cross(s)
        val from = p + n * 0.0006f
        var lit = 0f
        for (ray in rays) {
            val d = s * ray.x + u * ray.y + n * ray.z
            var hit = reach
            for (t in near) {
                val px = d.y * t[8] - d.z * t[7]
                val py = d.z * t[6] - d.x * t[8]
                val pz = d.x * t[7] - d.y * t[6]
                val det = t[3] * px + t[4] * py + t[5] * pz
                if (abs(det) < 1e-12f) continue
                val tx = from.x - t[0]
                val ty = from.y - t[1]
                val tz = from.z - t[2]
                val v = (tx * px + ty * py + tz * pz) / det
                if (v < 0f || v > 1f) continue
                val qx = ty * t[5] - tz * t[4]
                val qy = tz * t[3] - tx * t[5]
                val qz = tx * t[4] - ty * t[3]
                val w = (d.x * qx + d.y * qy + d.z * qz) / det
                if (w < 0f || v + w > 1f) continue
                val far = (t[6] * qx + t[7] * qy + t[8] * qz) / det
                if (far > 1e-5f && far < hit) hit = far
            }
            lit += (hit / reach).pow(0.6f)
        }
        return lit / rays.size
    }
    val known = java.util.concurrent.ConcurrentHashMap<List<Int>, Float>()
    return faces.parallelStream().map { f ->
        f.copy(shade = f.pts.mapIndexed { i, p ->
            val n = f.normals?.get(i) ?: f.normal
            val key = listOf(p.x, p.y, p.z, n.x * 0.01f, n.y * 0.01f, n.z * 0.01f).map { (it * 20000f).toInt() }
            known.getOrPut(key) { open(p, n) }
        })
        // What nobody can see from anywhere is left out.
    }.toList().filter { f -> f.shade!!.any { it > 0.03f } }.map { f -> f.copy(shade = f.shade!!.map { 1f - depth * (1f - it) }) }
}
