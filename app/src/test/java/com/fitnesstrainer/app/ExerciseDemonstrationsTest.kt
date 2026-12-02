package com.fitnesstrainer.app

import org.junit.Assert.*
import org.junit.Test

class ExerciseDemonstrationsTest {
    @Test fun everyCatalogueExerciseHasAnAnimatedDemo() {
        assertEquals(exerciseDefinitions.keys, exerciseDemos.keys)
        for ((id, demo) in exerciseDemos) {
            assertTrue(id, demo.frames.map { it.pose }.distinct().size >= 2)
            for (frame in demo.frames) {
                assertTrue(id, frame.label.isNotBlank() && frame.holdMs >= 0 && frame.travelMs > 0)
                val pose = frame.pose
                val points = buildList {
                    addAll(listOf(pose.head, pose.shoulder, pose.hip, pose.arm.bend, pose.arm.end, pose.leg.bend, pose.leg.end))
                    pose.farArm?.let { addAll(listOf(it.bend, it.end)) }
                    pose.farLeg?.let { addAll(listOf(it.bend, it.end)) }
                    pose.loadGrip?.let { add(it) }
                }
                assertTrue(id, points.all { it.x in 0..100 && it.y in 0..100 })
            }
        }
    }

    @Test fun advancedLiftsFinishBeforeReturningToTheFirstFrame() {
        val clean = exerciseDemos.getValue("bar_clean")
        val finish = clean.sample(clean.lengthMs - 1)
        assertEquals("Stand to recover", finish.current.label)
        assertEquals(finish.current.pose, finish.next.pose)
        assertEquals("Set up over the bar", clean.sample(clean.lengthMs).current.label)
        assertEquals(Tracking.LEARN_ONLY, exerciseDefinitions.getValue("bar_clean").tracking)
    }

    @Test fun playbackHoldsThenInterpolatesToTheNextPhase() {
        val demo = exerciseDemos.getValue("deep_squat")
        val initial = demo.frames.first()
        assertEquals(0f, demo.sample(initial.holdMs - 1).fraction, .001f)
        val lowering = demo.sample(initial.holdMs + initial.travelMs / 2)
        assertEquals(.5f, lowering.fraction, .001f)
        assertEquals(demo.frames[1], lowering.next)
        assertEquals(initial, demo.sample(demo.lengthMs).current)
    }
}
