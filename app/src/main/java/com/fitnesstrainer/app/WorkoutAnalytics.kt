package com.fitnesstrainer.app

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

internal data class SetEvidence(
    val exerciseId: String,
    val version: Int,
    val holdMs: Long? = null,
    val loadKg: Double? = null,
    val stats: JSONObject? = null
)

internal data class LoggedSet(val exercise: String, val reps: Int, val recordedAt: Long, val evidence: SetEvidence?)
internal data class SessionNotes(val elapsedMs: Long?, val exertion: Int?, val discomfort: Boolean)
internal data class WorkoutExportSession(
    val id: String, val notes: SessionNotes, val sets: MutableList<LoggedSet> = mutableListOf()
)

internal fun CoachingStats.toJson() = JSONObject().apply {
    put("duration_ms", durationMs)
    put("tracked_ms", trackedMs)
    put("coverage_percent", coverage)
    put("confidence", meanConfidence)
    put("partial_reps", partial)
    put("interrupted", interrupted)
    put("left_lead_reps", left)
    put("right_lead_reps", right)
    put("range_degrees", averageRange)
    put("rep_ms", averageRepMs)
    put("outbound_ms", averageOutboundMs)
    put("return_ms", averageReturnMs)
    put("observations", JSONObject(observations))
}

@Composable
internal fun WorkoutSummary(store: WorkoutStore, id: String, back: () -> Unit) {
    val scope = rememberCoroutineScope()
    val sets by produceState(emptyList<LoggedSet>(), id) {
        value = withContext(Dispatchers.IO) { store.loggedSets(id) }
    }
    var notes by remember(id) { mutableStateOf<SessionNotes?>(null) }
    LaunchedEffect(id) { notes = withContext(Dispatchers.IO) { store.sessionNotes(id) } }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TextButton(onClick = back) { Text("← Progress") }
        Text("Workout summary", style = MaterialTheme.typography.headlineMedium)
        Text("${sets.size} ${if (sets.size == 1) "set" else "sets"} · ${sets.sumOf { it.reps }} reps")
        notes?.elapsedMs?.let { Text("Session time · ${seconds(it)}") }
        if (notes?.discomfort == true) Text("You paused this workout after reporting discomfort.")
        sets.forEachIndexed { index, set ->
            val evidence = set.evidence
            val stats = evidence?.stats
            OutlinedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    val result = evidence?.holdMs?.let(::seconds) ?: "${set.reps} reps"
                    Text("Set ${index + 1} · ${set.exercise}", style = MaterialTheme.typography.titleMedium)
                    Text(result + (evidence?.loadKg?.let { " · $it kg entered" } ?: ""))
                    if (stats != null) {
                        val coverage = stats.optInt("coverage_percent", -1)
                        Text(if (coverage >= 0) "Camera coverage · $coverage%" else "Camera coverage unavailable")
                        val confidence = stats.optDouble("confidence")
                        if (confidence.isFinite()) Text("Landmark confidence · ${(confidence * 100).toInt()}%")
                        Text("${stats.optInt("partial_reps")} partial · ${stats.optInt("interrupted")} interrupted")
                        val range = stats.optDouble("range_degrees")
                        if (range.isFinite()) Text("Average joint excursion · ${range.toInt()}°")
                        val tempo = stats.optLong("rep_ms")
                        if (tempo > 0) {
                            Text("Average rep time · ${seconds(tempo)}")
                            Text("Moving out · ${seconds(stats.optLong("outbound_ms"))}  Returning · ${seconds(stats.optLong("return_ms"))}")
                        }
                        val left = stats.optInt("left_lead_reps")
                        val right = stats.optInt("right_lead_reps")
                        if (left + right > 0) Text("Lunge lead · Left $left · Right $right · Unclear ${(set.reps - left - right).coerceAtLeast(0)}")
                        stats.optJSONObject("observations")?.let { cues ->
                            cues.keys().forEach { cue -> Text("$cue (${cues.optInt(cue)})") }
                        }
                    }
                }
            }
        }
        if (sets.isNotEmpty()) {
            Text("How hard did the workout feel?", style = MaterialTheme.typography.titleMedium)
            Text("Optional · 1 very easy, 10 maximum effort")
            listOf(1..5, 6..10).forEach { levels ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    levels.forEach { effort ->
                        FilterChip(selected = notes?.exertion == effort, onClick = {
                            scope.launch {
                                notes = withContext(Dispatchers.IO) {
                                    store.recordExertion(id, effort)
                                    store.sessionNotes(id)
                                }
                            }
                        }, label = { Text("$effort") })
                    }
                }
            }
        }
    }
}

@Composable
internal fun ExportWorkouts(store: WorkoutStore) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<String?>(null) }
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            val written = withContext(Dispatchers.IO) {
                runCatching {
                    val output = checkNotNull(context.contentResolver.openOutputStream(uri, "wt"))
                    output.bufferedWriter(Charsets.UTF_8).use { it.write(store.workoutExport().toString(2)) }
                }.isSuccess
            }
            message = if (written) "Workouts exported." else "Could not export workouts."
        }
    }
    Column {
        OutlinedButton(onClick = { create.launch("fitness-ai-workouts.json") }) { Text("Export workouts") }
        message?.let { Text(it) }
    }
}

internal fun workoutExport(sessions: List<WorkoutExportSession>) = JSONObject().apply {
    put("format_version", 1)
    put("sessions", JSONArray().apply {
        sessions.forEach { (id, notes, sets) ->
            put(JSONObject().apply {
                put("id", id)
                put("elapsed_ms", notes.elapsedMs)
                put("exertion", notes.exertion)
                put("stopped_for_discomfort", notes.discomfort)
                put("sets", JSONArray().apply {
                    sets.forEach { set ->
                        put(JSONObject().apply {
                            val evidence = set.evidence
                            put("exercise", set.exercise)
                            put("reps", set.reps)
                            put("recorded_at_ms", set.recordedAt)
                            put("exercise_id", evidence?.exerciseId)
                            put("definition_version", evidence?.version)
                            put("hold_ms", evidence?.holdMs)
                            put("load_kg", evidence?.loadKg)
                            put("camera", evidence?.stats)
                        })
                    }
                })
            })
        }
    })
}

private fun seconds(time: Long): String =
    String.format(java.util.Locale.getDefault(), "%.1fs", time / 1000.0)
