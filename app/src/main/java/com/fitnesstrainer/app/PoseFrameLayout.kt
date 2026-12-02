package com.fitnesstrainer.app

import kotlin.math.min
import kotlin.math.roundToInt

/** The rectangle used by both the analyzed bitmap and its landmarks. */
internal data class PoseFrameLayout(
    val left: Int,
    val top: Int,
    val width: Int,
    val height: Int
) {
    fun x(pixel: Double, frameWidth: Int, mirrored: Boolean): Float {
        val fraction = pixel / frameWidth
        return (left + width * if (mirrored) 1 - fraction else fraction).toFloat()
    }

    fun y(pixel: Double, frameHeight: Int): Float = (top + height * pixel / frameHeight).toFloat()

    companion object {
        fun fit(frameWidth: Int, frameHeight: Int, canvasWidth: Int, canvasHeight: Int): PoseFrameLayout? {
            if (minOf(frameWidth, frameHeight, canvasWidth, canvasHeight) <= 0) return null
            val scale = min(canvasWidth.toDouble() / frameWidth, canvasHeight.toDouble() / frameHeight)
            val width = (frameWidth * scale).roundToInt().coerceAtLeast(1)
            val height = (frameHeight * scale).roundToInt().coerceAtLeast(1)
            return PoseFrameLayout((canvasWidth - width) / 2, (canvasHeight - height) / 2, width, height)
        }
    }
}

internal fun Joint.canDraw(frameWidth: Int, frameHeight: Int) =
    confidence >= .75f && visible(frameWidth, frameHeight)

internal fun poseBones(exercise: String, side: Int): List<Pair<Int, Int>> {
    val shoulder = 11 + side
    val elbow = 13 + side
    val wrist = 15 + side
    val hip = 23 + side
    val knee = 25 + side
    val ankle = 27 + side
    return when (exercise) {
        "squat", "chair" -> listOf(shoulder to hip, hip to knee, knee to ankle)
        "curl", "row" -> listOf(shoulder to hip, shoulder to elbow, elbow to wrist)
        "pushup" -> listOf(shoulder to elbow, elbow to wrist, shoulder to hip, hip to ankle)
        "plank" -> listOf(shoulder to elbow, shoulder to hip, hip to ankle)
        "lunge" -> listOf(23 to 24, 23 to 25, 25 to 27, 24 to 26, 26 to 28)
        else -> emptyList()
    }
}

internal const val MAX_POSE_FRAME_AGE_MS = 350L
