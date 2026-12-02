package com.fitnesstrainer.app

import org.junit.Assert.*
import org.junit.Test

class MovementAndPlanningTest {
    private class Replay(exercise: String) {
        private val coach = RepCoach(exercise)
        private var now = 0L
        var result = CoachReading(0, "")
            private set

        fun hold(angle: Double?, frames: Int = 10, canBend: Boolean = true, cue: String? = null) {
            repeat(frames) {
                now += 90
                result = coach.frame(now, angle?.let { Movement(it, canBend, cue) })
            }
        }
    }

    @Test fun countsOneFullCycleForEachExerciseAndDoesNotDoubleCount() {
        for (exercise in listOf("squat", "curl", "pushup", "row", "lunge")) {
            val replay = Replay(exercise)
            replay.hold(171.0)
            replay.hold(65.0)
            assertEquals(exercise, 0, replay.result.reps)
            replay.hold(171.0)
            replay.hold(171.0)
            assertEquals(exercise, 1, replay.result.reps)
            replay.hold(65.0)
            replay.hold(171.0)
            assertEquals(exercise, 2, replay.result.reps)
        }
    }

    @Test fun ignoresShallowMovementOcclusionAndUnstaggeredLunge() {
        val squat = Replay("squat")
        squat.hold(170.0)
        squat.hold(122.0)
        squat.hold(170.0)
        assertEquals(0, squat.result.reps)
        assertTrue(squat.result.message.contains("Short range"))
        squat.hold(85.0)
        squat.hold(null, frames = 1)
        squat.hold(170.0)
        assertEquals(0, squat.result.reps)

        val lunge = Replay("lunge")
        lunge.hold(170.0)
        lunge.hold(80.0, canBend = false)
        lunge.hold(170.0)
        assertEquals(0, lunge.result.reps)
    }

    @Test fun formCueRequiresPersistentEvidence() {
        val replay = Replay("curl")
        replay.hold(171.0)
        replay.hold(105.0, frames = 1, cue = "Keep upper arm still")
        assertFalse(replay.result.message.contains("upper arm"))
        replay.hold(105.0, cue = "Keep upper arm still")
        assertEquals("Keep upper arm still", replay.result.message)
        replay.hold(null, frames = 1)
        assertFalse(replay.result.message.contains("upper arm"))
    }

    @Test fun staysOnTheTrackedSideUntilItsJointsAreOccluded() {
        val points = MutableList(33) { Joint(0.0, 0.0, 0f) }
        points[11] = Joint(102.0, 90.0, .70f)
        points[23] = Joint(105.0, 200.0, .70f)
        points[25] = Joint(118.0, 290.0, .70f)
        points[27] = Joint(122.0, 375.0, .70f)
        points[12] = Joint(128.0, 89.0, .96f)
        points[24] = Joint(137.0, 203.0, .96f)
        points[26] = Joint(145.0, 293.0, .96f)
        points[28] = Joint(145.0, 376.0, .96f)
        assertEquals(1, measureMovement("squat", points, 400, 640)?.side)
        assertEquals(0, measureMovement("squat", points, 400, 640, preferredSide = 0)?.side)
        points[25] = points[25].copy(confidence = .2f)
        assertEquals(1, measureMovement("squat", points, 400, 640, preferredSide = 0)?.side)
        points[26] = points[26].copy(confidence = .2f)
        assertNull(measureMovement("squat", points, 400, 640, preferredSide = 0))
    }

    @Test fun plannerHonorsConstraintsAndAdvancesOnlyAfterRepeatedTargets() {
        val squat = Exercise("squat", "Squat", "", "Bodyweight", emptyList())
        val pushup = Exercise("pushup", "Push-up", "", "Bodyweight", emptyList())
        val row = Exercise("row", "Row", "", "Dumbbells", emptyList())
        val catalog = listOf(squat, pushup, row)
        val profile = TrainingProfile(goal = Goal.STRENGTH, standingOnly = true)
        val single = listOf(History("Squat", 2, 12, 10))
        assertEquals(listOf("squat"), makePlan(profile, catalog, single).map { it.exercise.id })
        assertEquals(6, makePlan(profile, catalog, single).single().reps)
        val improved = makePlan(profile.copy(dumbbells = true), catalog, single + single)
        assertEquals(listOf("squat", "row"), improved.map { it.exercise.id })
        assertEquals(listOf(8, 6), improved.map { it.reps })
        assertTrue(improved.all { it.rest == 90 })
    }

    @Test fun scalesPortionsAndSumsCaloriesAndMacrosWithoutRoundingEarly() {
        val banana = Nutrients(89.0, 1.1, 22.8, .3).forGrams(150.0)
        val yogurt = Nutrients(61.0, 3.5, 4.7, 3.3).forGrams(100.0)
        val total = banana + yogurt
        assertEquals(194.5, total.kcal, .001)
        assertEquals(5.15, total.protein, .001)
        assertEquals(38.9, total.carbs, .001)
        assertEquals(3.75, total.fat, .001)
    }
}

