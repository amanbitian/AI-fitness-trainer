package com.fitnesstrainer.app

import org.junit.Assert.*
import org.junit.Test

class TrackingCheckTest {
    @Test fun oneDetectionCannotMatchTwoObserverReps() {
        val comparison = compareRepEvents(listOf(1_100L, 4_000L), listOf(1_000L, 1_650L))
        assertEquals(RepComparison(matched = 1, extra = 1, missed = 1), comparison)
        assertEquals(50, comparison.precision)
        assertEquals(50, comparison.recall)
    }

    @Test fun emptyAndUnmatchedSamplesReportOnlyDefinedRates() {
        val silent = compareRepEvents(emptyList(), listOf(2_000L))
        assertNull(silent.precision)
        assertEquals(0, silent.recall)
        val idle = compareRepEvents(emptyList(), emptyList())
        assertNull(idle.precision)
        assertNull(idle.recall)
        assertEquals(RepComparison(1, 0, 0), compareRepEvents(listOf(4_750L), listOf(4_000L)))
    }

    @Test fun recorderUsesCheckClockAndRejectsFramesFromBeforeReset() {
        val recorder = TrackingCheckRecorder()
        recorder.start(2, 8_000, 95.0)
        recorder.observe(1, 8_100, CoachReading(4, ""), false)
        recorder.observe(2, 7_999, CoachReading(4, ""), false)
        recorder.observe(2, 8_100, CoachReading(0, ""), true)
        assertEquals(1, recorder.markRep(9_000))
        val cue = "Keep your shoulders and hips in line."
        recorder.observe(2, 9_100, CoachReading(1, "", cue = cue), true)
        recorder.observe(2, 9_200, CoachReading(1, "", cue = cue, stats = CoachingStats(trackedMs = 1_000)), true)
        recorder.observe(2, 9_100, CoachReading(2, ""), true)
        val result = recorder.finish(10_000)!!
        assertEquals(listOf(1_100L), result.repsMs)
        assertEquals(listOf(1_000L), result.referenceRepsMs)
        assertEquals(listOf(TimedCue(1_100, cue)), result.cues)
        assertEquals(3, result.frames)
        assertEquals(50, result.coverage)
        assertEquals(true, result.frontCamera)
        assertEquals(95.0, result.calibratedTarget)
        assertNull(recorder.finish(10_100))
    }

    @Test fun recorderReportsMissingFramesSeparatelyFromZeroCoverage() {
        val recorder = TrackingCheckRecorder()
        recorder.start(1, 5_000)
        assertNull(recorder.finish(7_000)?.coverage)
        recorder.start(2, 10_000)
        recorder.observe(2, 10_100, CoachReading(0, "Step into view"), false)
        assertEquals(0, recorder.finish(12_000)?.coverage)
    }
}
