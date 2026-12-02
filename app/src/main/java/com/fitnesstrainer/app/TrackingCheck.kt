package com.fitnesstrainer.app

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.roundToInt

internal const val repMatchWindowMs = 750L

internal data class RepComparison(val matched: Int, val extra: Int, val missed: Int) {
    val precision get() = percent(matched, matched + extra)
    val recall get() = percent(matched, matched + missed)

    private fun percent(numerator: Int, denominator: Int): Int? =
        if (denominator == 0) null else (numerator * 100.0 / denominator).roundToInt()
}

internal fun compareRepEvents(appMs: List<Long>, referenceMs: List<Long>): RepComparison {
    var app = 0
    var reference = 0
    var matched = 0
    while (app < appMs.size && reference < referenceMs.size) {
        val offset = appMs[app] - referenceMs[reference]
        when {
            abs(offset) <= repMatchWindowMs -> { app++; reference++; matched++ }
            offset < 0 -> app++
            else -> reference++
        }
    }
    return RepComparison(matched, appMs.size - matched, referenceMs.size - matched)
}

internal data class TimedCue(val atMs: Long, val text: String)
internal data class TrackingCheckResult(
    val durationMs: Long,
    val frames: Int,
    val repsMs: List<Long>,
    val referenceRepsMs: List<Long>,
    val cues: List<TimedCue>,
    val stats: CoachingStats,
    val frontCamera: Boolean?,
    val calibratedTarget: Double?
) {
    val coverage get() = if (frames == 0 || durationMs <= 0) null else
        ((stats.trackedMs * 100.0 / durationMs).toInt()).coerceIn(0, 100)
}

// The camera worker records detections before preview conflation. The UI records observer marks on the same clock.
internal class TrackingCheckRecorder {
    private class Check(val generation: Int, val startMs: Long, val calibratedTarget: Double?) {
        val reps = mutableListOf<Long>()
        val references = mutableListOf<Long>()
        val cues = mutableListOf<TimedCue>()
        var lastCue: String? = null
        var frames = 0
        var lastAt: Long? = null
        var frontCamera: Boolean? = null
        var stats = CoachingStats()
    }
    private var active: Check? = null

    @Synchronized
    fun start(generation: Int, now: Long, calibratedTarget: Double? = null) {
        active = Check(generation, now, calibratedTarget)
    }

    @Synchronized
    fun observe(generation: Int, atMs: Long, reading: CoachReading, frontCamera: Boolean) {
        val check = active ?: return
        if (generation != check.generation || atMs < check.startMs || atMs <= (check.lastAt ?: Long.MIN_VALUE)) return

        check.lastAt = atMs
        check.frontCamera = frontCamera
        check.frames++
        check.stats = reading.stats
        val offset = atMs - check.startMs
        // The rep engine increments by one per processed frame.
        if (reading.reps > check.reps.size) check.reps.add(offset)
        val cue = reading.cue
        if (cue != null && cue != check.lastCue) check.cues.add(TimedCue(offset, cue))
        check.lastCue = cue
    }

    @Synchronized
    fun markRep(now: Long): Int {
        val check = active ?: return 0
        check.references.add((now - check.startMs).coerceAtLeast(0))
        return check.references.size
    }

    @Synchronized
    fun finish(now: Long): TrackingCheckResult? {
        val check = active ?: return null
        active = null
        return TrackingCheckResult(
            (now - check.startMs).coerceAtLeast(0), check.frames, check.reps.toList(),
            check.references.toList(), check.cues.toList(), check.stats, check.frontCamera, check.calibratedTarget
        )
    }
}

@Composable
internal fun TrackingCheckPanel(
    exercise: Exercise,
    active: Boolean,
    allowStart: Boolean,
    referenceMarks: Int,
    result: TrackingCheckResult?,
    onStart: () -> Unit,
    onMark: () -> Unit,
    onFinish: () -> Unit
) {
    val holding = exercise.tracking == Tracking.HOLD
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Tracking check", style = MaterialTheme.typography.titleMedium)
            when {
                active -> {
                    if (holding) Text("Use a separate stopwatch for your longest steady hold.")
                    else {
                        Text("An observer can tap once as each full rep ends. You can also enter a manual count afterward.")
                        OutlinedButton(onClick = onMark) { Text("Mark reference rep ($referenceMarks)") }
                    }
                    Button(onClick = onFinish) { Text("End tracking check") }
                }
                else -> {
                    if (result == null) {
                        Text(if (holding) "Compare the camera’s hold time with a stopwatch."
                        else "Compare the camera count with a set you count yourself.")
                    } else key(result) {
                        TrackingCheckReport(exercise, holding, result)
                    }
                    OutlinedButton(onClick = onStart, enabled = allowStart) {
                        Text(if (result == null) "Start tracking check" else "Start another check")
                    }
                }
            }
        }
    }
}

@Composable
private fun TrackingCheckReport(exercise: Exercise, holding: Boolean, result: TrackingCheckResult) {
    var reference by remember { mutableStateOf("") }
    val hasMarks = result.referenceRepsMs.isNotEmpty()
    val count = if (!holding && !hasMarks) reference.toIntOrNull()?.takeIf { it >= 0 } else null
    val stopwatch = if (holding) reference.replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 } else null
    val comparison = if (hasMarks) compareRepEvents(result.repsMs, result.referenceRepsMs) else null

    if (result.frames == 0) Text("The camera delivered no analyzed frames during this check.")
    else Text("Tracking coverage · ${result.coverage ?: 0}%")
    if (holding) Text("Camera hold · ${formatSeconds(result.stats.longestHoldMs / 1000.0)}")
    else Text("Camera count · ${result.repsMs.size} reps")

    if (!hasMarks) {
        OutlinedTextField(
            value = reference, onValueChange = { reference = it },
            label = { Text(if (holding) "Stopwatch seconds" else "Manual rep count") },
            keyboardOptions = KeyboardOptions(keyboardType = if (holding) KeyboardType.Decimal else KeyboardType.Number),
            singleLine = true, modifier = Modifier.fillMaxWidth(),
            isError = reference.isNotBlank() && count == null && stopwatch == null
        )
    } else Text("Observer marks · ${result.referenceRepsMs.size}")

    when {
        comparison != null -> {
            Text("Matched ${comparison.matched} · Extra ${comparison.extra} · Missed ${comparison.missed}")
            Text("Rep precision · ${displayPercent(comparison.precision)}   Rep recall · ${displayPercent(comparison.recall)}")
            Text("Events match within ±${repMatchWindowMs} ms.", style = MaterialTheme.typography.bodySmall)
        }
        count != null -> {
            val delta = result.repsMs.size - count
            Text(when {
                delta == 0 -> "Totals match"
                delta > 0 -> "Camera counted $delta more"
                else -> "Camera counted ${-delta} fewer"
            })
            Text("This compares totals. Observer marks compare individual reps.", style = MaterialTheme.typography.bodySmall)
        }
        stopwatch != null -> {
            val error = abs(result.stats.longestHoldMs / 1000.0 - stopwatch)
            Text("Hold time difference · ${formatSeconds(error)}")
        }
    }
    ExportTrackingCheck(exercise, holding, result, count, stopwatch, comparison)
}

private fun displayPercent(value: Int?) = value?.let { "$it%" } ?: "Unavailable"

private fun formatSeconds(value: Double) = String.format(java.util.Locale.getDefault(), "%.1f s", value)

@Composable
private fun ExportTrackingCheck(
    exercise: Exercise,
    holding: Boolean,
    result: TrackingCheckResult,
    count: Int?,
    stopwatch: Double?,
    comparison: RepComparison?
) {
    val context = LocalContext.current
    val version = remember(context) { context.packageManager.getPackageInfo(context.packageName, 0).versionName }
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf<String?>(null) }
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            val written = withContext(Dispatchers.IO) {
                runCatching {
                    val payload = JSONObject().apply {
                        put("schema_version", 1)
                        put("app_version", version)
                        put("exercise_id", exercise.id)
                        put("definition_version", exercise.version)
                        put("device_model", android.os.Build.MODEL)
                        put("android_api", android.os.Build.VERSION.SDK_INT)
                        put("camera_facing", result.frontCamera?.let { if (it) "front" else "back" })
                        put("calibrated_target_degrees", result.calibratedTarget)
                        put("duration_ms", result.durationMs)
                        put("analyzed_frames", result.frames)
                        put("tracking_coverage_percent", result.coverage)
                        put("camera_stats", result.stats.toJson())
                        if (holding) {
                            put("longest_hold_ms", result.stats.longestHoldMs)
                            put("reference_hold_seconds", stopwatch)
                        } else {
                            put("camera_rep_events_ms", JSONArray(result.repsMs))
                            put("observer_rep_events_ms", JSONArray(result.referenceRepsMs))
                            put("manual_reference_count", count)
                        }
                        if (comparison != null) put("rep_comparison", JSONObject().apply {
                            put("match_window_ms", repMatchWindowMs)
                            put("matched", comparison.matched)
                            put("extra", comparison.extra)
                            put("missed", comparison.missed)
                            put("precision_percent", comparison.precision)
                            put("recall_percent", comparison.recall)
                        })
                        put("camera_cue_events", JSONArray().apply {
                            result.cues.forEach { cue ->
                                put(JSONObject().put("at_ms", cue.atMs).put("cue", cue.text))
                            }
                        })
                    }
                    val output = checkNotNull(context.contentResolver.openOutputStream(uri, "wt"))
                    output.bufferedWriter(Charsets.UTF_8).use { it.write(payload.toString(2)) }
                }.isSuccess
            }
            status = if (written) "Tracking check exported." else "Could not export the tracking check."
        }
    }

    TextButton(onClick = { create.launch("fitness-ai-${exercise.id}-tracking-check.json") }) { Text("Export tracking check") }
    status?.let { Text(it) }
}
