package com.fitnesstrainer.app

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

internal enum class Goal(val label: String) {
    FITNESS("General fitness"), STRENGTH("Strength"), ENDURANCE("Endurance")
}

internal enum class Experience(val label: String) {
    NEW("Getting started"), REGULAR("Train regularly")
}

internal data class TrainingProfile(
    val goal: Goal = Goal.FITNESS,
    val experience: Experience = Experience.NEW,
    val minutes: Int = 15,
    val dumbbells: Boolean = false,
    val standingOnly: Boolean = false
)

internal data class PlannedExercise(val exercise: Exercise, val sets: Int, val reps: Int, val rest: Int)

internal fun makePlan(profile: TrainingProfile, catalog: List<Exercise>, history: List<History>): List<PlannedExercise> {
    val advanced = profile.experience == Experience.REGULAR
    val baseReps = when (profile.goal) {
        Goal.STRENGTH -> if (advanced) 8 else 6
        Goal.ENDURANCE -> if (advanced) 15 else 12
        Goal.FITNESS -> if (advanced) 12 else 8
    }
    val priority = when {
        profile.dumbbells && profile.goal != Goal.ENDURANCE -> listOf("squat", "row", "pushup", "lunge", "curl")
        profile.dumbbells -> listOf("squat", "pushup", "row", "lunge", "curl")
        else -> listOf("squat", "pushup", "lunge")
    }
    val limit = when (profile.minutes) {
        10 -> 2
        15 -> 3
        else -> 5
    }
    val sets = when {
        profile.minutes == 10 -> 2
        profile.minutes == 25 && advanced -> 3
        else -> 2
    }
    val rest = when (profile.goal) {
        Goal.STRENGTH -> 90
        Goal.ENDURANCE -> 45
        Goal.FITNESS -> 60
    }
    return priority.asSequence()
        .filterNot { profile.standingOnly && it == "pushup" }
        .mapNotNull { id -> catalog.firstOrNull { it.id == id } }
        .take(limit)
        .map { exercise ->
            val recent = history.asSequence().filter { it.exercise == exercise.name }.take(2).toList()
            val increase = recent.size == 2 && recent.all { it.sets >= sets && it.reps >= it.sets * baseReps }
            PlannedExercise(exercise, sets, baseReps + if (increase) 2 else 0, rest)
        }.toList()
}

private fun loadProfile(context: Context): TrainingProfile {
    val data = context.getSharedPreferences("training_profile", Context.MODE_PRIVATE)
    return TrainingProfile(
        Goal.entries.firstOrNull { it.name == data.getString("goal", null) } ?: Goal.FITNESS,
        Experience.entries.firstOrNull { it.name == data.getString("experience", null) } ?: Experience.NEW,
        data.getInt("minutes", 15),
        data.getBoolean("dumbbells", false),
        data.getBoolean("standing_only", false)
    )
}

@Composable
internal fun WorkoutPlanner(catalog: List<Exercise>, history: List<History>, start: (PlannedExercise) -> Unit) {
    val context = LocalContext.current
    var profile by remember { mutableStateOf(loadProfile(context)) }
    fun update(next: TrainingProfile) {
        profile = next
        context.getSharedPreferences("training_profile", Context.MODE_PRIVATE).edit()
            .putString("goal", next.goal.name)
            .putString("experience", next.experience.name)
            .putInt("minutes", next.minutes)
            .putBoolean("dumbbells", next.dumbbells)
            .putBoolean("standing_only", next.standingOnly)
            .apply()
    }
    val plan = remember(profile, history) { makePlan(profile, catalog, history) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Your workout plan", style = MaterialTheme.typography.headlineMedium)
        Text("Choose what fits. Your recent workouts can raise the next rep target.")
        ProfileChoice("Goal", profile.goal, Goal.entries, { it.label }) { update(profile.copy(goal = it)) }
        ProfileChoice("Experience", profile.experience, Experience.entries, { it.label }) { update(profile.copy(experience = it)) }
        ProfileChoice("Time available", profile.minutes, listOf(10, 15, 25), { "$it minutes" }) { update(profile.copy(minutes = it)) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("I have dumbbells", modifier = Modifier.padding(top = 12.dp))
            Switch(checked = profile.dumbbells, onCheckedChange = { update(profile.copy(dumbbells = it)) })
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Standing exercises only", modifier = Modifier.padding(top = 12.dp))
            Switch(checked = profile.standingOnly, onCheckedChange = { update(profile.copy(standingOnly = it)) })
        }
        HorizontalDivider()
        Text("Suggested exercises", style = MaterialTheme.typography.titleLarge)
        plan.forEach { item ->
            Card(onClick = { start(item) }, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(item.exercise.name, style = MaterialTheme.typography.titleMedium)
                    Text("${item.sets} sets × ${item.reps} reps · ${item.rest}s rest")
                }
            }
        }
    }
}

@Composable
private fun <T> ProfileChoice(label: String, value: T, options: List<T>, title: (T) -> String, select: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column {
        Text(label, style = MaterialTheme.typography.labelLarge)
        Box {
            OutlinedButton(onClick = { open = true }) { Text(title(value) + "  ▾") }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                options.forEach { option ->
                    DropdownMenuItem(text = { Text(title(option)) }, onClick = { open = false; select(option) })
                }
            }
        }
    }
}

