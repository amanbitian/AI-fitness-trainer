package com.fitnesstrainer.app

import kotlin.math.min

internal class RangePractice(private val range: RepRange) {
    private var state = 0
    private var since: Long? = null
    private var lastAt: Long? = null
    private var lowest = 180.0
    private var side: Int? = null
    private var result: Double? = null

    fun observe(now: Long, sample: Movement?, unavailable: String): CoachReading {
        result?.let { return CoachReading(0, "Comfortable range saved.", calibrationTarget = it) }
        val last = lastAt
        if (last != null && now <= last) return CoachReading(0, "Take your time.")
        lastAt = now
        if (sample == null || sample.confidence < .75f || !sample.angle.isFinite()) {
            reset()
            return CoachReading(0, unavailable)
        }
        if (last != null && now - last > 350 || side != null && side != sample.side) reset()
        side = sample.side
        val value = range.input(sample.angle)
        val limit = min(range.target + 18, range.ready - 28)
        when (state) {
            0 -> if (stable(now, value >= range.ready, 250)) { state = 1; since = null }
            1 -> {
                if (sample.canBend && value <= limit) lowest = min(lowest, value)
                if (stable(now, sample.canBend && value <= limit, 160)) { state = 2; since = null }
            }
            2 -> {
                if (sample.canBend) lowest = min(lowest, value)
                if (stable(now, value >= range.ready, 250)) {
                    result = (lowest + 4).coerceIn(range.target, limit)
                }
            }
        }
        val message = when {
            result != null -> "Comfortable range saved."
            state == 0 -> "Hold the starting position."
            state == 1 -> "Do one slow, comfortable practice rep."
            else -> "Return to the starting position and pause."
        }
        return CoachReading(0, message, sample.angle.toInt(), "Range practice", sample.confidence, calibrationTarget = result)
    }

    private fun stable(now: Long, condition: Boolean, milliseconds: Long): Boolean {
        if (!condition) {
            since = null
            return false
        }
        since = since ?: now
        return now - (since ?: now) >= milliseconds
    }

    private fun reset() {
        state = 0
        since = null
        lowest = 180.0
        side = null
    }
}

internal class PoseSessionCoach(exercise: Exercise, calibratedTarget: Double?, calibrating: Boolean) {
    private val calibration = if (calibrating) RangePractice(requireNotNull(exercise.camera?.range)) else null
    private val hold = if (!calibrating && exercise.tracking == Tracking.HOLD) HoldCoach() else null
    private val reps = if (!calibrating && exercise.tracking == Tracking.REPS) RepCoach(exercise.id, calibratedTarget) else null
    val trackedSide: Int? get() = reps?.trackedSide ?: hold?.trackedSide

    fun frame(now: Long, movement: Movement?, unavailable: String): CoachReading =
        calibration?.observe(now, movement, unavailable)
            ?: hold?.frame(now, movement, unavailable)
            ?: requireNotNull(reps).frame(now, movement, unavailable)
}

