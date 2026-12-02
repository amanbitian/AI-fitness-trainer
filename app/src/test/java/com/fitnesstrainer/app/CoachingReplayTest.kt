package com.fitnesstrainer.app

import org.junit.Assert.*
import org.junit.Test

class CoachingReplayTest {
    private class LandmarkReplay(id: String) {
        private val coach = PoseSessionCoach(exerciseDefinitions.getValue(id), null, false)
        private val exerciseId = id
        private var now = 0L
        var reading = CoachReading(0, "")
            private set

        fun frames(landmarks: List<Joint>?, count: Int = 10, interval: Long = 90) {
            repeat(count) {
                now += interval
                val movement = landmarks?.let { measureMovement(exerciseId, it, 480, 640, coach.trackedSide) }
                reading = coach.frame(now, movement, "Framing unavailable")
            }
        }
    }

    @Test fun squatReplaysProjectedLandmarksAcrossDepthOcclusionAndRecovery() {
        val replay = LandmarkReplay("squat")
        val stand = leg(hipX = 180.0, hipY = 310.0)
        val bottom = leg(hipX = 90.0, hipY = 419.0)
        replay.frames(stand)
        replay.frames(bottom)
        assertEquals("Bottom", replay.reading.phase)
        assertEquals(0, replay.reading.reps)
        replay.frames(stand)
        assertEquals(1, replay.reading.reps)
        assertTrue(replay.reading.stats.averageRange!! > 65)
        replay.frames(bottom)
        replay.frames(null, count = 1)
        replay.frames(stand)
        assertEquals(1, replay.reading.reps)
        assertEquals(1, replay.reading.stats.interrupted)
        assertTrue(replay.reading.stats.coverage!! < 100)
    }

    @Test fun chairCompletesOnlyAfterReturningToSeated() {
        val replay = LandmarkReplay("chair")
        val seated = leg(hipX = 90.0, hipY = 419.0)
        val stand = leg(hipX = 180.0, hipY = 310.0)
        replay.frames(seated)
        replay.frames(stand)
        assertEquals("Standing", replay.reading.phase)
        assertEquals(0, replay.reading.reps)
        replay.frames(seated)
        assertEquals(1, replay.reading.reps)
    }

    @Test fun plankStopsOnTrackingGapAndStartsANewHold() {
        val replay = LandmarkReplay("plank")
        val aligned = points(
            11 to Joint(80.0, 150.0, .96f), 13 to Joint(79.0, 212.0, .96f),
            23 to Joint(210.0, 155.0, .96f), 27 to Joint(360.0, 160.0, .96f)
        )
        replay.frames(aligned)
        assertEquals(810, replay.reading.currentHoldMs)
        replay.frames(aligned, count = 1, interval = 830)
        assertEquals(0, replay.reading.currentHoldMs)
        assertEquals(810, replay.reading.stats.longestHoldMs)
        assertEquals(1, replay.reading.stats.interrupted)
        replay.frames(aligned, count = 6)
        assertEquals(540, replay.reading.currentHoldMs)
        replay.frames(null, count = 1)
        assertEquals(0, replay.reading.currentHoldMs)
        assertEquals(810, replay.reading.stats.longestHoldMs)
        assertEquals(2, replay.reading.stats.interrupted)
    }

    @Test fun rangePracticeNeedsContinuousVisibleCycleAndKeepsTheDefaultBound() {
        val range = requireNotNull(exerciseDefinitions.getValue("squat").camera?.range)
        val practice = RangePractice(range)
        var time = 0L
        fun replay(angle: Double, confidence: Float = .95f): CoachReading {
            var reading = CoachReading(0, "")
            repeat(8) { time += 100; reading = practice.observe(time, Movement(angle, confidence = confidence), "Unavailable") }
            return reading
        }
        replay(169.0)
        replay(118.0, confidence = .65f)
        assertNull(replay(169.0).calibrationTarget)
        replay(118.0)
        val target = replay(169.0).calibrationTarget!!
        assertTrue(target in range.target..(range.target + 18))
        assertEquals(122.0, target, .01)
    }

    @Test fun cuesAvoidOverlappingAndKeepConfidenceWarningsResponsive() {
        val spacing = CueSpacing()
        assertTrue(spacing.allow("Steady", 250))
        assertFalse(spacing.allow("Try again", 1500))
        assertTrue(spacing.allow("Check framing", 1600, urgent = true))
        assertFalse(spacing.allow("Check framing", 6000, urgent = true))
        assertTrue(spacing.allow("Try again", 6000))
        assertTrue(spacing.allow("Steady", 13000))
    }

    @Test fun circuitsKeepOrderAndExcludeUnverifiedCameraMovements() {
        assertEquals(4, circuitTemplates.size)
        assertTrue(circuitTemplates.all { template -> template.steps.all { it in exerciseDefinitions } })
        assertTrue(runnableCircuitSteps(circuitTemplates[2].steps).isEmpty())
        assertEquals(listOf("burpee", "climbers", "high_knees", "plank"), runnableCircuitSteps(circuitTemplates[3].steps))
        assertEquals(listOf("plank", "squat", "plank"), runnableCircuitSteps(listOf("plank", "bar_clean", "squat", "plank")))
        assertEquals(exercises.size, exerciseDefinitions.size)
        assertEquals(7, exercises.count { it.camera != null })
    }

    private fun leg(hipX: Double, hipY: Double) = points(
        11 to Joint(hipX + 18, hipY - 106, .96f), 23 to Joint(hipX, hipY, .96f),
        25 to Joint(180.0, 420.0, .96f), 27 to Joint(180.0, 518.0, .96f)
    )

    private fun points(vararg values: Pair<Int, Joint>): List<Joint> =
        MutableList(33) { Joint(0.0, 0.0, 0f) }.apply { values.forEach { (index, joint) -> this[index] = joint } }
}
