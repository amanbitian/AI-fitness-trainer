package com.fitnesstrainer.app

import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.min

internal data class Joint(val x: Double, val y: Double, val confidence: Float) {
    fun visible(width: Int, height: Int) =
        confidence >= .65f && x in 0.0..width.toDouble() && y in 0.0..height.toDouble()
}

internal data class Movement(
    val angle: Double,
    val canBend: Boolean = true,
    val formCue: String? = null,
    val side: Int = 0,
    val confidence: Float = 1f,
    val leadSide: Int? = null
)

internal data class CoachingStats(
    val durationMs: Long = 0,
    val trackedMs: Long = 0,
    val meanConfidence: Float? = null,
    val partial: Int = 0,
    val interrupted: Int = 0,
    val left: Int = 0,
    val right: Int = 0,
    val longestHoldMs: Long = 0,
    val averageRange: Double? = null,
    val averageRepMs: Long? = null,
    val averageOutboundMs: Long? = null,
    val averageReturnMs: Long? = null,
    val observations: Map<String, Int> = emptyMap()
) {
    val coverage: Int? get() = if (durationMs > 0) ((trackedMs * 100) / durationMs).toInt() else null
}

internal data class CoachReading(
    val reps: Int,
    val message: String,
    val angle: Int? = null,
    val phase: String? = null,
    val confidence: Float? = null,
    val currentHoldMs: Long = 0,
    val cue: String? = null,
    val stats: CoachingStats = CoachingStats(),
    val calibrationTarget: Double? = null
)

internal class MovementEvidence {
    private var first: Long? = null
    private var previous: Long? = null
    private var confidenceSum = 0.0
    private var sampleCount = 0L
    var continuous = false
        private set
    var interval = 0L
        private set
    var duration = 0L
        private set
    var tracked = 0L
        private set
    val confidence: Float? get() = if (sampleCount > 0) (confidenceSum / sampleCount).toFloat() else null
    private var wasVisible = false

    fun observe(now: Long, movement: Movement?): Boolean {
        val last = previous
        if (last != null && now <= last) return false
        interval = last?.let { now - it } ?: 0
        continuous = interval in 1..350
        first = first ?: now
        previous = now
        duration = now - (first ?: now)
        val seen = movement != null
        if (seen && wasVisible && continuous) tracked += interval
        if (movement != null) {
            confidenceSum += movement.confidence
            sampleCount++
        }
        wasVisible = seen
        return true
    }
}

internal class RepCoach(exercise: String, calibratedTarget: Double? = null) {
    private val spec = requireNotNull(exerciseDefinitions[exercise]?.camera)
    private val defaultRange = requireNotNull(spec.range)
    private val range = calibratedTarget?.takeIf {
        spec.calibrates && it in defaultRange.target..min(defaultRange.target + 18, defaultRange.ready - 28)
    }?.let { defaultRange.copy(target = it) } ?: defaultRange

    private enum class Phase { SETUP, READY, OUTBOUND, TARGET, RETURNING }
    private var phase = Phase.SETUP
    private var candidate: Phase? = null
    private var candidateAt = 0L
    private var moveAt = 0L
    private var targetAt = 0L
    private var returnAt = 0L
    private var side: Int? = null
    val trackedSide: Int? get() = side
    private var smooth: Double? = null
    private var highest = 0.0
    private var lowest = 180.0
    private var leading: Int? = null
    private var cue: String? = null
    private var cueAt = 0L
    private var reportedCue: String? = null
    private val observations = mutableMapOf<String, Int>()
    private var incompleteAt: Long? = null
    private var reps = 0
    private var partial = 0
    private var interrupted = 0
    private var left = 0
    private var right = 0
    private var totalRange = 0.0
    private var totalTempoMs = 0L
    private var totalOutboundMs = 0L
    private var totalReturnMs = 0L
    private val evidence = MovementEvidence()
    private var lastReading = CoachReading(0, "Hold your starting position.")

    fun frame(now: Long, input: Movement?, unavailable: String = "Step back so your movement is visible."): CoachReading {
        val sample = input?.takeIf { it.angle.isFinite() && it.confidence >= .65f }
        if (!evidence.observe(now, sample)) return lastReading
        if (sample == null) {
            interrupt()
            return reading(unavailable)
        }
        if (!evidence.continuous || (side != null && side != sample.side) ||
            (inMotion && now - moveAt > 12_000)
        ) interrupt()
        side = sample.side
        val value = range.input(sample.angle)
        val smoothed = smooth?.let { previous ->
            val alpha = 1 - exp(-evidence.interval / 110.0)
            previous + (value - previous) * alpha
        } ?: value
        smooth = smoothed
        if (phase == Phase.READY) highest = maxOf(highest, smoothed)
        if (inMotion) {
            highest = maxOf(highest, smoothed)
            lowest = minOf(lowest, smoothed)
        }

        val next = when (phase) {
            Phase.SETUP -> Phase.READY.takeIf { smoothed >= range.ready }
            Phase.READY -> Phase.OUTBOUND.takeIf { smoothed < range.ready - 14 }
            Phase.OUTBOUND -> when {
                smoothed <= range.target && sample.canBend -> Phase.TARGET
                smoothed >= range.ready -> Phase.READY
                else -> null
            }
            Phase.TARGET -> Phase.RETURNING.takeIf { smoothed >= range.target + 8 }
            Phase.RETURNING -> when {
                smoothed >= range.ready -> Phase.READY
                smoothed <= range.target && sample.canBend -> Phase.TARGET
                else -> null
            }
        }
        if (candidate != next) {
            candidate = next
            candidateAt = now
        }
        if (next != null && now - candidateAt >= 120) {
            when (next) {
                Phase.SETUP -> Unit
                Phase.OUTBOUND -> {
                    moveAt = candidateAt
                    lowest = smoothed
                    incompleteAt = null
                }
                Phase.TARGET -> {
                    if (phase == Phase.OUTBOUND) {
                        targetAt = candidateAt
                        leading = sample.leadSide
                    } else if (leading != sample.leadSide) leading = null
                }
                Phase.RETURNING -> returnAt = candidateAt
                Phase.READY -> {
                    if (phase == Phase.RETURNING && now - moveAt >= 350) {
                        reps++
                        totalRange += highest - lowest
                        totalTempoMs += now - moveAt
                        totalOutboundMs += targetAt - moveAt
                        totalReturnMs += now - returnAt
                        if (leading == 0) left++
                        if (leading == 1) right++
                    } else if (inMotion) {
                        partial++
                        incompleteAt = now
                    }
                    highest = smoothed
                    lowest = 180.0
                    leading = null
                }
            }
            phase = next
            candidate = null
        }
        val observableCue = sample.formCue?.takeIf { inMotion && sample.confidence >= .75f }
        if (cue != observableCue) {
            cue = observableCue
            cueAt = now
            reportedCue = null
        }
        val persistent = cue?.takeIf { now - cueAt >= 350 }
        if (persistent != null && persistent != reportedCue) {
            observations[persistent] = (observations[persistent] ?: 0) + 1
            reportedCue = persistent
        }
        val short = incompleteAt?.let { now - it <= 2200 } == true
        val message = when {
            persistent != null -> persistent
            short -> "Short range detected. This rep was not counted."
            phase == Phase.SETUP -> if (range.inverted) "Start seated with your feet planted." else "Hold the starting position."
            phase == Phase.TARGET || phase == Phase.RETURNING -> "Return to the starting position."
            else -> "Tracking. Move at a steady pace."
        }
        return reading(message, range.input(smoothed).toInt(), sample.confidence, persistent ?: message.takeIf { short })
    }

    private val inMotion: Boolean get() = phase == Phase.OUTBOUND || phase == Phase.TARGET || phase == Phase.RETURNING

    private fun interrupt() {
        if (inMotion) interrupted++
        phase = Phase.SETUP
        candidate = null
        side = null
        smooth = null
        cue = null
        reportedCue = null
        incompleteAt = null
        leading = null
    }

    private fun reading(message: String, angle: Int? = null, confidence: Float? = null, voice: String? = null): CoachReading {
        lastReading = CoachReading(
            reps, message, angle, spec.stages[phase.ordinal].takeIf { confidence != null }, confidence, cue = voice,
            stats = CoachingStats(
                evidence.duration, evidence.tracked, evidence.confidence, partial, interrupted, left, right,
                averageRange = if (reps > 0) totalRange / reps else null,
                averageRepMs = if (reps > 0) totalTempoMs / reps else null,
                averageOutboundMs = if (reps > 0) totalOutboundMs / reps else null,
                averageReturnMs = if (reps > 0) totalReturnMs / reps else null,
                observations = observations.toMap()
            )
        )
        return lastReading
    }
}

internal class HoldCoach {
    private val evidence = MovementEvidence()
    private var alignedAt: Long? = null
    private var priorSide: Int? = null
    private var longest = 0L
    private var offAngleAt: Long? = null
    private var interrupted = 0
    private var observations = 0
    private var cueRecorded = false
    val trackedSide get() = priorSide
    private var lastReading = CoachReading(0, "Find a comfortable plank position.")

    fun frame(now: Long, sample: Movement?, unavailable: String): CoachReading {
        val movement = sample?.takeIf { it.angle.isFinite() && it.confidence >= .65f }
        if (!evidence.observe(now, movement)) return lastReading
        val aligned = movement?.canBend == true
        if (!aligned || !evidence.continuous || (priorSide != null && priorSide != movement?.side)) {
            if (lastReading.currentHoldMs >= 300) interrupted++
            alignedAt = null
        }
        priorSide = movement?.side
        if (aligned && alignedAt == null) alignedAt = now
        val rawHold = alignedAt?.let { now - it } ?: 0
        val hold = rawHold.takeIf { it >= 300 } ?: 0
        longest = maxOf(longest, hold)
        if (movement?.formCue != null && movement.confidence >= .75f) {
            if (offAngleAt == null) offAngleAt = now
        } else {
            offAngleAt = null
            cueRecorded = false
        }
        val cue = movement?.formCue?.takeIf { now - (offAngleAt ?: now) >= 500 }
        if (cue != null && !cueRecorded) {
            observations++
            cueRecorded = true
        }
        val message = when {
            movement == null -> unavailable
            cue != null -> cue
            hold > 0 -> "Hold while breathing steadily."
            else -> "Find a comfortable line through your body."
        }
        lastReading = CoachReading(
            0, message, movement?.angle?.toInt(),
            when {
                movement == null -> "Paused"
                hold > 0 -> "Holding"
                else -> "Positioning"
            }, movement?.confidence, hold, cue,
            CoachingStats(
                evidence.duration, evidence.tracked, evidence.confidence, interrupted = interrupted,
                longestHoldMs = longest, observations = if (observations > 0) mapOf(PLANK_CUE to observations) else emptyMap()
            )
        )
        return lastReading
    }
}

internal const val PLANK_CUE = "Bring your shoulders, hips and ankles into a comfortable line."

internal fun measureMovement(exercise: String, points: List<Joint>, width: Int, height: Int, preferredSide: Int? = null): Movement? {
    fun point(index: Int) = points.getOrNull(index)?.takeIf { it.visible(width, height) }
    val leftShoulder = point(11)
    val rightShoulder = point(12)
    val candidates = (0..1).mapNotNull { side ->
        val shoulder = point(11 + side) ?: return@mapNotNull null
        val hip = point(23 + side) ?: return@mapNotNull null
        val torso = distance(shoulder, hip)
        if (torso < min(width, height) * .075) return@mapNotNull null
        if (leftShoulder != null && rightShoulder != null &&
            abs(leftShoulder.x - rightShoulder.x) > torso * .64
        ) return@mapNotNull null

        val elbow = point(13 + side)
        val wrist = point(15 + side)
        val knee = point(25 + side)
        val ankle = point(27 + side)
        val torsoHorizontal = abs(shoulder.x - hip.x) / torso
        val relevant = mutableListOf(shoulder, hip)

        val movement = when (exercise) {
            "squat", "chair" -> {
                if (knee == null || ankle == null) return@mapNotNull null
                relevant += listOf(knee, ankle)
                val angle = angle(hip, knee, ankle) ?: return@mapNotNull null
                Movement(angle, canBend = torsoHorizontal < if (exercise == "chair") .65 else .94)
            }
            "lunge" -> {
                val otherHip = point(24 - side) ?: return@mapNotNull null
                val otherKnee = point(26 - side) ?: return@mapNotNull null
                val otherAnkle = point(28 - side) ?: return@mapNotNull null
                if (knee == null || ankle == null) return@mapNotNull null
                relevant += listOf(knee, ankle, otherHip, otherKnee, otherAnkle)
                val angle = angle(hip, knee, ankle) ?: return@mapNotNull null
                val otherAngle = angle(otherHip, otherKnee, otherAnkle) ?: return@mapNotNull null
                val kneeBend = min(angle, otherAngle)
                val staggered = abs(ankle.x - otherAnkle.x) >= torso * .55
                val nose = point(0)
                val direction = nose?.takeIf { it.confidence >= .8f }?.let { it.x - shoulder.x }
                val lead = if (staggered && direction != null && abs(direction) > torso * .18) {
                    if ((ankle.x - otherAnkle.x) * direction > 0) side else 1 - side
                } else null
                Movement(
                    kneeBend, canBend = staggered,
                    formCue = "Make room for a comfortable step back.".takeIf { !staggered && kneeBend < 125 },
                    leadSide = lead
                )
            }
            "plank" -> {
                if (elbow == null || ankle == null || torsoHorizontal < .76) return@mapNotNull null
                relevant += listOf(elbow, ankle)
                val bodyAngle = angle(shoulder, hip, ankle) ?: return@mapNotNull null
                if ((hip.x - shoulder.x) * (ankle.x - hip.x) <= 0 || abs(elbow.x - shoulder.x) > torso * .7) return@mapNotNull null
                Movement(bodyAngle, bodyAngle >= 158, PLANK_CUE.takeIf { bodyAngle < 155 })
            }
            "curl", "row", "pushup" -> {
                if (elbow == null || wrist == null) return@mapNotNull null
                relevant += listOf(elbow, wrist)
                val angle = angle(shoulder, elbow, wrist) ?: return@mapNotNull null
                when (exercise) {
                    "curl" -> Movement(
                        angle, canBend = torsoHorizontal < .6,
                        formCue = "Keep your upper arm close to your side."
                            .takeIf { angle < 125 && abs(elbow.x - shoulder.x) > torso * .45 }
                    )
                    "row" -> {
                        if (torsoHorizontal < .48) return@mapNotNull null
                        Movement(angle, formCue = "Guide the elbow back toward your hip."
                            .takeIf { angle < 112 && abs(elbow.x - hip.x) > torso * .9 })
                    }
                    else -> {
                        if (ankle == null || torsoHorizontal < .72) return@mapNotNull null
                        relevant += ankle
                        val bodyAngle = angle(shoulder, hip, ankle) ?: return@mapNotNull null
                        Movement(angle, formCue = "Keep shoulders, hips and ankles in one line.".takeIf { bodyAngle < 155 })
                    }
                }
            }
            else -> return null
        }
        val confidence = relevant.minOf { it.confidence }
        movement.copy(side = if (exercise == "lunge") 0 else side, confidence = confidence)
    }

    return candidates.firstOrNull { it.side == preferredSide }
        ?: candidates.firstOrNull { it.confidence >= .75f }
        ?: candidates.maxByOrNull { it.confidence }
}

private fun distance(a: Joint, b: Joint) = hypot(a.x - b.x, a.y - b.y)

internal fun angle(a: Joint, joint: Joint, b: Joint): Double? {
    val first = distance(a, joint)
    val second = distance(b, joint)
    if (first < 3.0 || second < 3.0) return null
    val dot = (a.x - joint.x) * (b.x - joint.x) + (a.y - joint.y) * (b.y - joint.y)
    return Math.toDegrees(acos((dot / (first * second)).coerceIn(-1.0, 1.0)))
}

