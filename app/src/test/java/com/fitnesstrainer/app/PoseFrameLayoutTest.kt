package com.fitnesstrainer.app

import org.junit.Assert.*
import org.junit.Test

class PoseFrameLayoutTest {
    @Test fun portraitFrameUsesTheSameLetterboxForPixelsAndJoints() {
        val bounds = PoseFrameLayout.fit(480, 640, 964, 1104)!!
        assertEquals(PoseFrameLayout(68, 0, 828, 1104), bounds)
        assertEquals(68f, bounds.x(0.0, 480, mirrored = false), .001f)
        assertEquals(275f, bounds.x(120.0, 480, mirrored = false), .001f)
        assertEquals(552f, bounds.y(320.0, 640), .001f)
    }

    @Test fun frontCameraReflectsTheJointAroundTheImageCenter() {
        val bounds = PoseFrameLayout.fit(640, 480, 900, 800)!!
        assertEquals(PoseFrameLayout(0, 62, 900, 675), bounds)
        assertEquals(225f, bounds.x(160.0, 640, mirrored = false), .001f)
        assertEquals(675f, bounds.x(160.0, 640, mirrored = true), .001f)
        assertEquals(399.5f, bounds.y(240.0, 480), .001f)
    }

    @Test fun hiddenUncertainOrOffFrameJointsAreNotDrawn() {
        val joint = Joint(100.0, 120.0, .90f)
        assertTrue(joint.canDraw(480, 640))
        assertFalse(joint.copy(confidence = .71f).canDraw(480, 640))
        assertFalse(joint.copy(x = -1.0).canDraw(480, 640))
        assertFalse(joint.copy(y = 641.0).canDraw(480, 640))
        assertFalse(joint.copy(x = Double.NaN).canDraw(480, 640))
    }

    @Test fun overlayOnlyShowsTheWorkingJointsForTheSelectedExercise() {
        assertEquals(listOf(12 to 24, 24 to 26, 26 to 28), poseBones("squat", side = 1))
        assertEquals(listOf(11 to 23, 11 to 13, 13 to 15), poseBones("curl", side = 0))
        assertTrue(poseBones("lunge", side = 0).containsAll(listOf(25 to 27, 26 to 28)))
    }
}
