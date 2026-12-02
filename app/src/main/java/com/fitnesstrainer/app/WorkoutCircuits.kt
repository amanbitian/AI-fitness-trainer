package com.fitnesstrainer.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

internal data class CircuitTemplate(val name: String, val steps: List<String>)

internal val circuitTemplates = listOf(
    CircuitTemplate("Batman Barbell Challenge", listOf(
        "bar_deadlift", "bar_row", "bar_clean", "bar_press", "bar_back_squat", "bar_lunge", "bar_front_squat", "pushup"
    )),
    CircuitTemplate("Barbell complex", listOf(
        "bar_deadlift", "bar_clean", "bar_push_press", "bar_front_squat", "bar_lunge", "pushup"
    )),
    CircuitTemplate("Kettlebell swing complex", listOf("kb_swing", "kb_squat", "kb_lunge", "kb_swing")),
    CircuitTemplate("Bodyweight conditioning", listOf("burpee", "jump_squat", "climbers", "high_knees", "plank"))
)

internal data class CircuitConfig(
    val title: String, val steps: List<String>, val rounds: Int, val reps: Int,
    val holdSeconds: Int, val restSeconds: Int, val loadKg: Double?
)

internal fun runnableCircuitSteps(steps: List<String>): List<String> =
    steps.filter { id -> exerciseDefinitions[id]?.let { it.tracking != Tracking.LEARN_ONLY } == true }

@Composable
internal fun CircuitEditor(back: () -> Unit, learn: (String) -> Unit, start: (CircuitConfig) -> Unit) {
    var templateIndex by rememberSaveable { mutableIntStateOf(0) }
    var order by rememberSaveable { mutableStateOf(circuitTemplates.first().steps.joinToString(",")) }
    var repText by rememberSaveable { mutableStateOf("5") }
    var roundsText by rememberSaveable { mutableStateOf("1") }
    var holdText by rememberSaveable { mutableStateOf("20") }
    var restText by rememberSaveable { mutableStateOf("60") }
    var loadText by rememberSaveable { mutableStateOf("") }
    var templatesOpen by remember { mutableStateOf(false) }
    var choicesOpen by remember { mutableStateOf(false) }
    val steps = order.split(',').filter { it in exerciseDefinitions }
    val runnable = runnableCircuitSteps(steps)
    val reps = repText.toIntOrNull()?.takeIf { it in 1..999 }
    val rounds = roundsText.toIntOrNull()?.takeIf { it in 1..20 }
    val hold = holdText.toIntOrNull()?.takeIf { it in 1..999 }
    val rest = restText.toIntOrNull()?.takeIf { it in 0..600 }
    val load = loadText.replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it in 0.0..1000.0 }
    val template = circuitTemplates[templateIndex.coerceIn(circuitTemplates.indices)]

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        TextButton(onClick = back) { Text("← Plan") }
        Text("Workout circuits", style = MaterialTheme.typography.headlineMedium)
        Box {
            OutlinedButton(onClick = { templatesOpen = true }) { Text(template.name) }
            DropdownMenu(expanded = templatesOpen, onDismissRequest = { templatesOpen = false }) {
                circuitTemplates.forEachIndexed { index, choice ->
                    DropdownMenuItem(text = { Text(choice.name) }, onClick = {
                        templateIndex = index
                        order = choice.steps.joinToString(",")
                        templatesOpen = false
                    })
                }
            }
        }
        Text("Choose your workload. Confirm each transition when you’re ready.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CircuitNumber("Rounds", roundsText, { roundsText = it }, rounds == null, Modifier.weight(1f))
            CircuitNumber("Reps per step", repText, { repText = it }, reps == null, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CircuitNumber("Hold seconds", holdText, { holdText = it }, hold == null, Modifier.weight(1f))
            CircuitNumber("Rest seconds", restText, { restText = it }, rest == null, Modifier.weight(1f))
        }
        OutlinedTextField(
            loadText, { loadText = it.take(7) }, label = { Text("Load in kg (optional)") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            isError = loadText.isNotBlank() && load == null, modifier = Modifier.fillMaxWidth()
        )
        steps.forEachIndexed { index, id ->
            val exercise = exerciseDefinitions.getValue(id)
            OutlinedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text("${index + 1}. ${exercise.name}", style = MaterialTheme.typography.titleMedium)
                    Text(exercise.tracking.label)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(enabled = index > 0, onClick = {
                            val changed = steps.toMutableList()
                            changed[index] = steps[index - 1]
                            changed[index - 1] = id
                            order = changed.joinToString(",")
                        }) { Text("Up") }
                        TextButton(enabled = index < steps.lastIndex, onClick = {
                            val changed = steps.toMutableList()
                            changed[index] = steps[index + 1]
                            changed[index + 1] = id
                            order = changed.joinToString(",")
                        }) { Text("Down") }
                        TextButton(onClick = { order = steps.filterIndexed { i, _ -> i != index }.joinToString(",") }) { Text("Remove") }
                        if (exercise.tracking == Tracking.LEARN_ONLY) TextButton(onClick = { learn(id) }) { Text("Learn") }
                    }
                }
            }
        }
        Box {
            OutlinedButton(enabled = steps.size < 20, onClick = { choicesOpen = true }) { Text("Add an exercise") }
            DropdownMenu(expanded = choicesOpen, onDismissRequest = { choicesOpen = false }) {
                exercises.forEach { exercise ->
                    DropdownMenuItem(text = { Text(exercise.name) }, onClick = {
                        order = (steps + exercise.id).joinToString(",")
                        choicesOpen = false
                    })
                }
            }
        }
        if (steps.size != runnable.size) {
            Text("Learn-only movements are omitted from the workout. You can open their guides or add alternatives.")
        }
        Button(
            enabled = runnable.isNotEmpty() && reps != null && rounds != null && hold != null && rest != null && (loadText.isBlank() || load != null),
            onClick = { start(CircuitConfig(template.name, runnable, checkNotNull(rounds), checkNotNull(reps), checkNotNull(hold), checkNotNull(rest), load)) },
            modifier = Modifier.fillMaxWidth()
        ) { Text(if (steps.size == runnable.size) "Start circuit" else "Start available steps") }
    }
}

@Composable
private fun CircuitNumber(label: String, value: String, change: (String) -> Unit, invalid: Boolean, modifier: Modifier) {
    OutlinedTextField(value, { change(it.take(3)) }, modifier = modifier, label = { Text(label) },
        singleLine = true, isError = invalid, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
}
