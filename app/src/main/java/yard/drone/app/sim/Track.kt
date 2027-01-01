package yard.drone.app.sim

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import kotlin.math.floor

/** Where a drone was at some moment, and which way it looked. */
data class TrackPoint(val at: Spot, val yawDeg: Float)

/** One finished race: where the drone was, [RATE] times a second, and when it went through each gate. */
class Track(val seconds: Float, val gateSeconds: List<Float>, private val points: List<TrackPoint>) {
    /** Null once the race is over. */
    fun at(time: Float): TrackPoint? {
        if (time < 0f || time > seconds || points.isEmpty()) return null
        val exact = time * RATE
        val i = floor(exact).toInt().coerceAtMost(points.lastIndex)
        val from = points[i]
        val to = points.getOrNull(i + 1) ?: return from
        val t = exact - i
        // The short way around, also across north.
        val turn = (to.yawDeg - from.yawDeg + 540f).mod(360f) - 180f
        return TrackPoint(
            Spot(
                from.at.x + (to.at.x - from.at.x) * t,
                from.at.y + (to.at.y - from.at.y) * t,
                from.at.z + (to.at.z - from.at.z) * t,
            ),
            from.yawDeg + turn * t,
        )
    }

    fun write(out: DataOutputStream, stamp: Long) {
        out.writeInt(FORMAT)
        out.writeLong(stamp)
        out.writeFloat(seconds)
        out.writeInt(gateSeconds.size)
        gateSeconds.forEach(out::writeFloat)
        out.writeInt(points.size)
        for (point in points) {
            out.writeFloat(point.at.x)
            out.writeFloat(point.at.y)
            out.writeFloat(point.at.z)
            out.writeFloat(point.yawDeg)
        }
    }

    companion object {
        const val RATE = 10

        /** Whoever takes longer than this is not racing. */
        const val MOST_SECONDS = 600
        private const val FORMAT = 1

        /** Null when this is a track of something else, such as another day's course. */
        fun read(from: DataInputStream, stamp: Long, gates: Int): Track? {
            if (from.readInt() != FORMAT || from.readLong() != stamp) return null
            val seconds = from.readFloat()
            if (from.readInt() != gates) return null
            val gateSeconds = List(gates) { from.readFloat() }
            val count = from.readInt()
            if (count !in 1..MOST_SECONDS * RATE + 2) return null
            return Track(seconds, gateSeconds, List(count) { TrackPoint(Spot(from.readFloat(), from.readFloat(), from.readFloat()), from.readFloat()) })
        }
    }
}

/** Writes a race down while it is flown. */
class TrackRecorder {
    private val points = ArrayList<TrackPoint>()
    private val gates = ArrayList<Float>()
    private var last = 0f

    fun add(seconds: Float, at: Spot, yawDeg: Float) {
        last = seconds
        // A slow phone can skip a tenth of a second, and then this point stands for that one too.
        while (points.size <= seconds * Track.RATE && points.size <= Track.MOST_SECONDS * Track.RATE) points += TrackPoint(at, yawDeg)
    }

    fun gate(seconds: Float) {
        gates += seconds
    }

    fun track(): Track? = if (last > Track.MOST_SECONDS || points.isEmpty()) null else Track(last, gates.toList(), points.toList())
}

/** Keeps the best race of each course, in the app's own folder. Without a folder it forgets them with the app. */
class TrackShelf(private val folder: File?) {
    private val known = HashMap<String, Pair<Long, Track?>>()

    fun load(name: String, stamp: Long, gates: Int): Track? {
        known[name]?.let { (day, track) -> if (day == stamp) return track }
        val track = try {
            folder?.let { File(it, name) }?.takeIf { it.isFile }?.let { file ->
                DataInputStream(file.inputStream().buffered()).use { Track.read(it, stamp, gates) }
            }
        } catch (_: IOException) {
            null
        }
        known[name] = stamp to track
        return track
    }

    fun save(name: String, stamp: Long, track: Track) {
        known[name] = stamp to track
        try {
            folder?.mkdirs()
            folder?.let { File(it, name) }?.let { file ->
                DataOutputStream(file.outputStream().buffered()).use { track.write(it, stamp) }
            }
        } catch (_: IOException) {
            // A full phone. The track still counts until the app closes.
        }
    }
}
