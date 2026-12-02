package com.fitnesstrainer.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.isActive

private val demoBackground = Color(0xFF132B22)
private val floorColor = Color(0xFF456155)
private val bodyColor = Color(0xFFD9ED9B)
private val farBodyColor = Color(0xFF91A88D)
private val demoSteel = Color(0xFF93A89E)
private val demoLoad = Color(0xFFC8DFFD)
private val demoJoint = Color(0xFFF7F8F2)

private val commonCues = mapOf(
    "squat" to "Avoid rushing the return to standing. Choose a range you can control.",
    "chair" to "Avoid dropping into the seat.",
    "curl" to "Watch for swinging or the upper arm drifting forward.",
    "row" to "Watch for twisting the torso or jerking the weight.",
    "pushup" to "Watch for your hips dipping as you lower.",
    "bar_pushup" to "Keep your shoulders, hips and ankles in line as you lower and press back up.",
    "lunge" to "Set each foot down before loading it and pause if you lose balance.",
    "plank" to "Keep breathing and stop when you cannot hold the position comfortably."
)

@Composable
internal fun ExerciseDemoPreview(exercise: Exercise) {
    var expanded by rememberSaveable(exercise.id) { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { expanded = !expanded }) {
            Text(if (expanded) "Hide demo" else "Watch demo")
        }
        if (expanded) ExerciseAnimation(exercise, startPlaying = true)
    }
}

@Composable
internal fun ExerciseLearn(exercise: Exercise, back: () -> Unit, practice: (() -> Unit)?) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TextButton(onClick = back) { Text("← Exercise details") }
        Text("Learn " + exercise.name, style = MaterialTheme.typography.headlineMedium)
        Text(exercise.level + " · " + exercise.equipment)
        if (exercise.muscles.isNotBlank()) Text("Works " + exercise.muscles.lowercase())
        ExerciseAnimation(exercise)
        Text("Movement steps", style = MaterialTheme.typography.titleLarge)
        exercise.instructions.forEachIndexed { index, step ->
            Text((index + 1).toString() + ". " + step)
        }
        commonCues[exercise.id]?.let {
            Text("What to watch for", style = MaterialTheme.typography.titleMedium)
            Text(it)
        }
        exercise.camera?.let {
            Text("Camera setup", style = MaterialTheme.typography.titleMedium)
            Text("Side view · Keep these joints in frame: " + it.requiredJoints.lowercase() + ".")
        }
        exercise.alternative?.let { Text("Easier option · $it") }
        exercise.progression?.let { Text("Progression · $it") }
        exercise.safety?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
        if (practice != null) Button(onClick = practice, modifier = Modifier.fillMaxWidth()) { Text("Practice with camera") }
    }
}

@Composable
private fun ExerciseAnimation(exercise: Exercise, startPlaying: Boolean = false) {
    val demo = exerciseDemos.getValue(exercise.id)
    var playing by rememberSaveable(exercise.id) { mutableStateOf(startPlaying) }
    var slow by rememberSaveable(exercise.id) { mutableStateOf(false) }
    var elapsed by rememberSaveable(exercise.id) { mutableIntStateOf(0) }
    val phase by remember(demo) { derivedStateOf { demo.sample(elapsed).label } }

    LaunchedEffect(demo, playing, slow) {
        if (!playing) return@LaunchedEffect
        var previous = withFrameMillis { it }
        while (isActive) {
            val now = withFrameMillis { it }
            val delta = now - previous
            if (delta < 30) continue
            val animationDelta = delta.coerceAtMost(80).toInt() / if (slow) 2 else 1
            elapsed = (elapsed + animationDelta) % demo.lengthMs
            previous = now
        }
    }

    Text("Movement illustration", style = MaterialTheme.typography.titleMedium)
    Canvas(
        Modifier.fillMaxWidth().height(205.dp).background(demoBackground, RoundedCornerShape(18.dp))
            .semantics { contentDescription = "${exercise.name} demonstration" }
    ) {
        drawDemonstration(demo.sample(elapsed), demo.equipment)
    }
    Text(phase, minLines = 2, style = MaterialTheme.typography.bodyMedium)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedButton(onClick = { playing = !playing }) { Text(if (playing) "Pause" else "Play") }
        FilterChip(selected = slow, onClick = { slow = !slow }, label = { Text("Slow motion") })
    }
}

private fun DrawScope.drawDemonstration(sample: DemoSample, equipment: DemoEquipment) {
    val width = minOf(size.width * .94f, size.height * 1.6f)
    val left = (size.width - width) / 2
    fun at(x: Float, y: Float) = Offset(left + x / 100 * width, y / 100 * size.height)
    fun point(a: DemoPoint, b: DemoPoint) =
        at(a.x + (b.x - a.x) * sample.fraction, a.y + (b.y - a.y) * sample.fraction)
    fun line(color: Color, start: Offset, end: Offset, thickness: Float = 4f) =
        drawLine(color, start, end, thickness.dp.toPx(), StrokeCap.Round)
    fun foot(color: Color, ankle: Offset) {
        val toe = Offset(ankle.x + width * .042f, (ankle.y + size.height * .036f).coerceAtMost(at(0f, 89f).y))
        line(color, ankle, toe, 3f)
    }
    fun drawBell(grip: Offset, centerOffset: Float) {
        val bell = grip + Offset(0f, centerOffset.dp.toPx())
        val leftHandle = grip - Offset(4.dp.toPx(), 0f)
        val rightHandle = grip + Offset(4.dp.toPx(), 0f)
        line(demoLoad, leftHandle, rightHandle, 2f)
        line(demoLoad, leftHandle, bell - Offset(2.dp.toPx(), 0f), 2f)
        line(demoLoad, rightHandle, bell + Offset(2.dp.toPx(), 0f), 2f)
        drawCircle(demoLoad, 6.dp.toPx(), bell)
    }

    val a = sample.current.pose
    val b = sample.next.pose
    val shoulder = point(a.shoulder, b.shoulder)
    val hip = point(a.hip, b.hip)
    val head = point(a.head, b.head)
    val elbow = point(a.arm.bend, b.arm.bend)
    val hand = point(a.arm.end, b.arm.end)
    val knee = point(a.leg.bend, b.leg.bend)
    val ankle = point(a.leg.end, b.leg.end)
    val otherArm = if (a.farArm != null || b.farArm != null) (a.farArm ?: a.arm) to (b.farArm ?: b.arm) else null
    val otherHand = otherArm?.let { (start, end) -> point(start.end, end.end) }

    line(floorColor, at(0f, 89f), at(100f, 89f), 2f)
    when (equipment) {
        DemoEquipment.CHAIR -> {
            line(demoSteel, at(28f, 49f), at(28f, 89f), 5f)
            line(demoSteel, at(28f, 67f), at(46f, 67f), 5f)
            line(demoSteel, at(44f, 67f), at(44f, 89f), 4f)
        }
        DemoEquipment.SUPPORT -> {
            line(demoSteel, at(78f, 49f), at(78f, 89f), 5f)
            line(demoSteel, at(74f, 56f), at(84f, 56f), 5f)
            line(demoSteel, at(73f, 89f), at(85f, 89f), 4f)
        }
        DemoEquipment.RACK -> {
            line(demoSteel, at(91f, 27f), at(91f, 85f), 6f)
            line(demoSteel, at(78f, 55f), at(78f, 89f), 6f)
            line(demoSteel, at(78f, 89f), at(92f, 85f), 4f)
            line(demoLoad, at(74f, 57.5f), at(91f, 47f), 5f)
        }
        DemoEquipment.DUMBBELL -> if (otherArm != null) {
            line(demoSteel, at(72f, 66f), at(92f, 66f), 5f)
            line(demoSteel, at(75f, 66f), at(75f, 89f), 4f)
            line(demoSteel, at(89f, 66f), at(89f, 89f), 4f)
        }
        else -> Unit
    }

    if (a.farLeg != null || b.farLeg != null) {
        val start = a.farLeg ?: a.leg
        val end = b.farLeg ?: b.leg
        val otherKnee = point(start.bend, end.bend)
        val otherAnkle = point(start.end, end.end)
        line(farBodyColor, hip, otherKnee, 5f)
        line(farBodyColor, otherKnee, otherAnkle)
        foot(farBodyColor, otherAnkle)
    }
    otherArm?.let { (start, end) ->
        val otherElbow = point(start.bend, end.bend)
        line(farBodyColor, shoulder, otherElbow)
        line(farBodyColor, otherElbow, point(start.end, end.end))
    }

    val neck = head + (shoulder - head) * .54f
    line(bodyColor, neck, shoulder, 4f)
    line(bodyColor, shoulder, hip, 7f)
    line(bodyColor, hip, knee, 5f)
    line(bodyColor, knee, ankle)
    foot(bodyColor, ankle)
    line(bodyColor, shoulder, elbow)
    line(bodyColor, elbow, hand)
    drawCircle(demoJoint, 9.dp.toPx(), head)
    listOf(shoulder, elbow, hip, knee, ankle).forEach { drawCircle(demoJoint, 2.8.dp.toPx(), it) }

    when (equipment) {
        DemoEquipment.DUMBBELL -> {
            line(demoLoad, hand - Offset(9.dp.toPx(), 0f), hand + Offset(9.dp.toPx(), 0f), 3f)
            for (direction in listOf(-1, 1)) {
                val end = hand + Offset(direction * 8.dp.toPx(), 0f)
                line(demoLoad, end - Offset(0f, 5.dp.toPx()), end + Offset(0f, 5.dp.toPx()), 4f)
            }
        }
        DemoEquipment.BARBELL -> {
            val far = hand + Offset(16.dp.toPx(), -4.dp.toPx())
            line(demoLoad, hand - Offset(13.dp.toPx(), -3.dp.toPx()), far, 3f)
            drawOval(demoSteel, far - Offset(4.dp.toPx(), 7.dp.toPx()), Size(8.dp.toPx(), 14.dp.toPx()))
            drawOval(demoLoad, hand - Offset(6.dp.toPx(), 10.dp.toPx()), Size(12.dp.toPx(), 20.dp.toPx()))
            drawCircle(demoBackground, 2.dp.toPx(), hand)
        }
        DemoEquipment.KETTLEBELL, DemoEquipment.DOUBLE_KETTLEBELL -> {
            val firstOffset = if (a.bellAboveGrip) -8f else 8f
            val nextOffset = if (b.bellAboveGrip) -8f else 8f
            val centerOffset = firstOffset + (nextOffset - firstOffset) * sample.fraction
            drawBell(point(a.loadGrip ?: a.arm.end, b.loadGrip ?: b.arm.end), centerOffset)
            if (equipment == DemoEquipment.DOUBLE_KETTLEBELL && otherHand != null) drawBell(otherHand, centerOffset)
        }
        DemoEquipment.KETTLEBELL_HANDLES -> {
            drawBell(at(70f, 82f), 8f)
            drawBell(at(83f, 82f), 8f)
        }
        DemoEquipment.PLATE -> {
            val center = (hand + (otherHand ?: hand)) * .5f
            drawOval(demoLoad, center - Offset(9.dp.toPx(), 6.dp.toPx()), Size(18.dp.toPx(), 12.dp.toPx()))
            drawCircle(demoBackground, 2.dp.toPx(), center)
        }
        else -> Unit
    }
    drawCircle(demoJoint, 2.6.dp.toPx(), hand)
}
