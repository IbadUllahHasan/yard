package yard.drone.app.ui

import yard.drone.app.physics.Wind
import yard.drone.app.sim.Finesse
import yard.drone.app.sim.Lost
import yard.drone.app.sim.Spot
import yard.drone.app.sim.Step
import yard.drone.app.sim.Trouble

internal enum class Grade(val label: String) { TUTORIAL("Start here"), LESSON("Lessons"), EMERGENCY("Emergencies"), JOB("Jobs") }

/**
 * One flight of the flight school. The name keeps its stars in the preferences, so it must not change.
 * [needs] is how many stars open it, [par] the seconds for the second star, and [charge] the battery at the start.
 * [troubles] are what goes wrong, by the number of the step.
 */
internal enum class Mission(
    val grade: Grade,
    val title: String,
    val about: String,
    val map: FlightMap,
    val par: Int,
    val finesse: Finesse,
    val needs: Int = 0,
    val wind: Wind = Wind.CALM,
    val charge: Double = 1.0,
    val troubles: Map<Int, Trouble> = emptyMap(),
    private val plan: () -> List<Step>,
) {
    TUTORIAL(
        Grade.TUTORIAL, "First flight", "Take off, steer, look down and come home. No stars, no hurry.",
        FlightMap.NEIGHBOURHOOD, 0, Finesse.SMOOTH,
        plan = {
            listOf(
                Step.Rise("Push the left stick up to take off, then let go. The drone holds still by itself.", 1f),
                Step.Rise("Push the left stick up again, until you are 4 m high.", 4f),
                Step.Turn("Push the left stick to the right, until the orange ring is in front of you.", Spot(9f, 4f, 9f)),
                Step.Reach("Push the right stick up to fly forward through the ring.", Spot(9f, 4f, 9f)),
                Step.Reach("Push the right stick to the left to slide sideways to the next ring.", Spot(0f, 4f, 18f)),
                Step.Tilt("Pull the slider on the right edge down to look straight down.", -70f),
                Step.Land("Tap Land, then hold Return home. The drone flies back and lands by itself.", PAD, onPad = true),
            )
        },
    ),
    HOVER(
        Grade.LESSON, "Hold still", "Stop in a ring and stay there, low and then high.",
        FlightMap.NEIGHBOURHOOD, 75, Finesse.CENTERED,
        plan = {
            listOf(
                Step.Hold("Fly into the ring and stay there.", Spot(0f, 3f, 10f), 5.0),
                Step.Hold("Climb to the ring above and stay there.", Spot(0f, 10f, 10f), 5.0),
                Step.Hold("Now to the one on the right.", Spot(8f, 6f, 10f), 5.0),
                Step.Land("Fly back and land in the middle of the pad.", PAD, onPad = true),
            )
        },
    ),
    SQUARE(
        Grade.LESSON, "Fly a square", "Four corners with only the right stick. Ease it, don't flick it.",
        FlightMap.NEIGHBOURHOOD, 75, Finesse.SMOOTH,
        plan = {
            listOf(
                Step.Reach("Fly to the first corner. Leave the left stick alone after the climb.", Spot(-10f, 9f, 8f)),
                Step.Reach("Straight ahead to the second corner.", Spot(-10f, 9f, 28f)),
                Step.Reach("Slide right to the third.", Spot(10f, 9f, 28f)),
                Step.Reach("Backward to the fourth. The drone has no eyes there, so fly slowly.", Spot(10f, 9f, 8f)),
                Step.Land("Back to the pad, and land.", PAD, onPad = true),
            )
        },
    ),
    CIRCLE(
        Grade.LESSON, "Circle the pad", "Fly around the pad and keep the nose on it. Both sticks at once.",
        FlightMap.NEIGHBOURHOOD, 100, Finesse.SMOOTH,
        plan = {
            val around = List(8) { i ->
                val a = Math.toRadians(45.0 * i)
                Step.Reach(
                    if (i == 0) "Fly to the ring, then turn to face the pad." else "Right stick sideways, and a little left stick to keep facing the pad.",
                    Spot((12 * kotlin.math.sin(a)).toFloat(), 6f, (12 * kotlin.math.cos(a)).toFloat()), PAD,
                )
            }
            around + Step.Land("That was the circle. Land on the pad.", PAD, onPad = true)
        },
    ),
    FACING(
        Grade.LESSON, "Nose to you", "When the drone looks at the pad, left and right feel swapped.",
        FlightMap.NEIGHBOURHOOD, 90, Finesse.CENTERED,
        plan = {
            listOf(
                Step.Reach("Fly out through the ring.", Spot(0f, 5f, 28f)),
                Step.Turn("Turn all the way around to face the pad.", PAD),
                Step.Reach("Keep facing the pad, and slide to this ring.", Spot(-10f, 5f, 24f), PAD),
                Step.Reach("Now to the other side.", Spot(10f, 5f, 24f), PAD),
                Step.Reach("And come closer.", Spot(0f, 4f, 12f), PAD),
                Step.Land("Land on the pad.", PAD, onPad = true),
            )
        },
    ),
    WIND(
        Grade.LESSON, "Fight the wind", "Gusts over the lake. Lean into them, and keep an eye on the wind arrow.",
        FlightMap.LAKESIDE, 100, Finesse.CENTERED, wind = Wind.GUSTY,
        plan = {
            listOf(
                Step.Hold("Hold still in the ring while the wind pushes.", Spot(0f, 5f, 18f), 6.0),
                Step.Hold("Out over the water, and hold again.", Spot(10f, 7f, 90f), 6.0),
                Step.Land("Against the wind, back to the pad.", PAD, onPad = true),
            )
        },
    ),
    BATTERY(
        Grade.LESSON, "Low battery", "The battery starts at 21%. Go out, look, and be back in time.",
        FlightMap.NEIGHBOURHOOD, 75, Finesse.CENTERED, charge = 0.21,
        plan = {
            listOf(
                Step.Reach("Climb over the roofs to the ring.", Spot(0f, 16f, 40f)),
                Step.Reach("A little further.", Spot(-70f, 16f, 40f)),
                Step.Land("Low battery. Fly home now, or tap Land and hold Return home.", PAD, onPad = true),
            )
        },
    ),
    SIGNAL(
        Grade.EMERGENCY, "Lost signal", "Behind the houses, the remote loses the drone. Stay calm, and don't fight it.",
        FlightMap.NEIGHBOURHOOD, 90, Finesse.SMOOTH, needs = 3, troubles = mapOf(2 to Trouble.SIGNAL),
        plan = {
            listOf(
                Step.Reach("Climb over the roofs to the ring.", Spot(0f, 16f, 32f)),
                Step.Reach("Now west, behind the houses.", Spot(-60f, 16f, 32f)),
                Step.Wait("No signal! Let go of the sticks. The drone stops, and then flies home by itself.", 9.0),
                Step.Land("The signal is back. Let the drone land, or stop the return and land it yourself.", PAD, onPad = true),
            )
        },
    ),
    GUST(
        Grade.EMERGENCY, "Sudden gust", "Calm air, and then a gust near the top of the houses. Get back in place.",
        FlightMap.NEIGHBOURHOOD, 80, Finesse.CENTERED, needs = 3, troubles = mapOf(1 to Trouble.GUST),
        plan = {
            listOf(
                Step.Hold("Fly into the ring and hold still.", Spot(0f, 12f, 25f), 3.0),
                Step.Hold("A gust! Push against the wind, back into the ring, and hold for 6 s.", Spot(0f, 12f, 25f), 6.0),
                Step.Land("It has passed. Land on the pad.", PAD, onPad = true),
            )
        },
    ),
    FAULT(
        Grade.EMERGENCY, "Battery fault", "Far from home, most of the charge is gone at once. Pick the near spot, not the pad.",
        FlightMap.NEIGHBOURHOOD, 75, Finesse.CENTERED, needs = 3, troubles = mapOf(2 to Trouble.BATTERY),
        plan = {
            listOf(
                Step.Reach("Climb over the roofs to the ring.", Spot(0f, 16f, 36f)),
                Step.Reach("On to the next one, far out in the west.", Spot(-74f, 14f, 36f)),
                Step.Land("Battery fault! Home is too far. Land on the target in the garden, now.", courseOf(FlightMap.NEIGHBOURHOOD).targets[2]),
            )
        },
    ),
    ADRIFT(
        Grade.EMERGENCY, "No GPS", "Between tall buildings the drone loses its satellites, and drifts with the breeze.",
        FlightMap.CITY, 100, Finesse.SMOOTH, needs = 3, wind = Wind.BREEZE, troubles = mapOf(1 to Trouble.GPS, 2 to Trouble.GPS),
        plan = {
            listOf(
                Step.Reach("Fly between the buildings to the ring.", Spot(0f, 9f, 34f)),
                Step.Reach("No GPS! It coasts and drifts now. Small moves, always against the drift. Come back through the ring.", Spot(0f, 8f, 14f)),
                Step.Land("Land it by hand on the pad. Return home needs GPS too.", PAD, onPad = true),
            )
        },
    ),
    HOUSE(
        Grade.JOB, "Film a house", "The owners want it from all four sides. Keep it in the middle of the picture.",
        FlightMap.NEIGHBOURHOOD, 130, Finesse.SMOOTH, needs = 4,
        plan = {
            fun side(text: String, x: Float, z: Float) = Step.Look(text, Spot(31f, 3f, 30f), 3.0, from = Spot(x, 13f, z))
            listOf(
                side("Fly to the ring, and point the camera at the house below.", 14f, 30f),
                side("Now the street side.", 31f, 48f),
                side("The far side.", 48f, 30f),
                side("And the garden.", 31f, 12f),
                Step.Land("That's a wrap. Land on the pad.", PAD, onPad = true),
            )
        },
    ),
    CRANE(
        Grade.JOB, "Check the crane", "Look at the hook, the cab and the tip of the arm from close by. Don't touch it.",
        FlightMap.CITY, 180, Finesse.SMOOTH, needs = 6,
        plan = {
            listOf(
                Step.Look("The hook first. Get within 14 m and keep it in the middle.", Spot(70f, 33.4f, 96f), 3.0, within = 14f),
                Step.Look("Now the white cab, high on the mast.", Spot(97.8f, 50.6f, 96f), 3.0, within = 14f),
                Step.Look("Last, the tip of the arm.", Spot(56f, 52.5f, 96f), 3.0, within = 14f),
                Step.Land("All good. Back to the pad.", PAD, onPad = true),
            )
        },
    ),
    HIKER(
        Grade.JOB, "Find the hiker", "Someone in a red jacket is lost on the hill in the southwest. Search from the air.",
        FlightMap.LAKESIDE, 180, Finesse.CENTERED, needs = 9,
        plan = {
            val hiker = onGround(FlightMap.LAKESIDE, HIKER_AT)
            listOf(
                Step.Look(
                    "Search the hill in the southwest. Keep the hiker in the middle of the picture for 3 s, from within 25 m.",
                    hiker.copy(y = hiker.y + 1f), 3.0, within = 25f, lost = Lost.HIKER,
                ),
                Step.Land("Found! Help is on its way. Fly back and land.", PAD, onPad = true),
            )
        },
    ),
    ROOFS(
        Grade.JOB, "Rooftop delivery", "Two parcels for two roofs, in a breeze.",
        FlightMap.CITY, 180, Finesse.CENTERED, needs = 12, wind = Wind.BREEZE,
        plan = {
            val roofs = courseOf(FlightMap.CITY).targets
            listOf(
                Step.Land("Land on the target on the first roof.", roofs[0]),
                Step.Land("Delivered. The next roof is across the square.", roofs[1]),
                Step.Land("That was the last one. Back to the pad.", PAD, onPad = true),
            )
        },
    ),
    LIGHTHOUSE(
        Grade.JOB, "Lighthouse tour", "Film the lighthouse from the sea, then fly home through the rock arch.",
        FlightMap.COAST, 220, Finesse.SMOOTH, needs = 16, wind = Wind.BREEZE,
        plan = {
            fun side(text: String, x: Float, z: Float) = Step.Look(text, Spot(105f, 16f, 70f), 3.0, from = Spot(x, 18f, z))
            listOf(
                side("Fly to the ring, and keep the lighthouse in the middle.", 80f, 70f),
                side("Now from the sea.", 105f, 98f),
                side("And from the far side.", 131f, 70f),
                Step.Reach("Out to sea, clear of the rocks.", Spot(120f, 8f, 168f)),
                Step.Reach("West along the cliffs.", Spot(30f, 5f, 174f)),
                Step.Reach("Down to the water, facing the arch.", Spot(-22f, -11.5f, 162f)),
                Step.Reach("Through the rock arch.", Spot(-22f, -11.5f, 128f)),
                Step.Reach("Up over the cliff.", Spot(-22f, 4f, 92f)),
                Step.Land("Land on the pad.", PAD, onPad = true),
            )
        },
    ),
    RAFT(
        Grade.JOB, "Sea rescue", "An orange raft is drifting north of the cliffs. Gusts, and 30% battery.",
        FlightMap.COAST, 180, Finesse.CENTERED, needs = 21, wind = Wind.GUSTY, charge = 0.3,
        plan = {
            listOf(
                Step.Look(
                    "Search the sea to the north. Keep the raft in the middle of the picture for 4 s, from within 25 m.",
                    RAFT_AT, 4.0, within = 25f, lost = Lost.RAFT,
                ),
                Step.Land("Found! The lifeboat has it. Come home before the battery is empty.", PAD, onPad = true),
            )
        },
    );

    /** Worked out when it is first needed, because some of it stands on the map. */
    val steps: List<Step> by lazy { plan() }

    val graded: Boolean get() = grade != Grade.TUTORIAL
}

private val PAD = Spot(0f, 0f, 0f)
private val HIKER_AT = -118f to -92f

/** On the water, whose level the coast map sets. */
private val RAFT_AT = Spot(58f, -16.6f, 205f)

private fun onGround(map: FlightMap, at: Pair<Float, Float>) = Spot(at.first, builtWorld(map).floorAt(at.first, at.second), at.second)

/** What the three stars ask for. */
internal fun starLine(mission: Mission): String =
    if (!mission.graded) "" else "Stars: finish, take less than ${clock(mission.par.toFloat())}, and ${mission.finesse.label}."

internal fun stars(count: Int): String = "★".repeat(count) + "☆".repeat(3 - count)
