package com.fitnesstrainer.app

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker
import kotlinx.coroutines.delay
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.isActive
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.roundToInt

private data class AnalyzedFrame(
    val image: ImageBitmap,
    val points: List<Joint>,
    val bones: List<Pair<Int, Int>>,
    val mirrored: Boolean,
    val observedAt: Long,
    val set: Int
)

private data class CameraUpdate(val frame: AnalyzedFrame, val reading: CoachReading)

private const val cameraPaused = "Waiting for a fresh camera frame."

@Composable
internal fun LiveTraining(
    exercise: Exercise,
    sets: Int,
    restSeconds: Long,
    targetReps: Int?,
    onSave: (Int, CoachingStats) -> Unit,
    onManual: () -> Unit,
    onFinish: () -> Unit,
    practice: Boolean = false,
    onSkipRest: () -> Unit = {},
    onDiscomfort: () -> Unit = {},
    onStoppedFinish: () -> Unit = onFinish,
    targetHold: Int? = null,
    finishLabel: String = "Finish exercise"
) {
    val context = LocalContext.current
    val preferences = remember(context) { context.getSharedPreferences("coaching", Context.MODE_PRIVATE) }
    val rangeKey = "range_" + exercise.id + "_v" + exercise.version
    var target by rememberSaveable(rangeKey) {
        mutableStateOf(preferences.getFloat(rangeKey, Float.NaN).takeIf { it.isFinite() }?.toDouble())
    }
    var voice by rememberSaveable { mutableStateOf(preferences.getBoolean("voice", false)) }
    var calibrating by rememberSaveable { mutableStateOf(false) }
    var calibrationNote by rememberSaveable { mutableStateOf<String?>(null) }
    var stopped by rememberSaveable { mutableStateOf(false) }
    var permission by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    var denied by rememberSaveable { mutableStateOf(false) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        permission = it
        denied = !it
    }
    var front by rememberSaveable { mutableStateOf(true) }
    var reading by remember(front, calibrating, target) { mutableStateOf(CoachReading(0, "Starting camera…")) }
    var latestStats by remember(front, calibrating, target) { mutableStateOf(CoachingStats()) }
    var error by remember(front, calibrating, target) { mutableStateOf<String?>(null) }
    val activeSet = remember { AtomicInteger(sets) }
    val checkRecorder = remember(practice) { if (practice) TrackingCheckRecorder() else null }
    var checking by remember { mutableStateOf(false) }
    var referenceMarks by remember { mutableIntStateOf(0) }
    var checkResult by remember { mutableStateOf<TrackingCheckResult?>(null) }
    fun finishCheck() {
        checkRecorder?.finish(SystemClock.elapsedRealtime())?.let { checkResult = it }
        checking = false
    }
    val resting = remember { AtomicBoolean(restSeconds > 0 && !practice) }
    SideEffect { resting.set(restSeconds > 0 && !practice) }
    val speech = rememberOfflineSpeech(voice && !stopped)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, speech) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP) speech.stop()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(speech, speech.ready, reading.cue, stopped, restSeconds > 0) {
        if (!stopped && restSeconds == 0L) reading.cue?.let { speech.say(it) }
    }
    val needsFraming = reading.confidence == null && reading.message != "Starting camera…" && restSeconds == 0L
    LaunchedEffect(speech, speech.ready, needsFraming, permission, stopped, error) {
        if (needsFraming && permission && !stopped && error == null && speech.ready) {
            delay(1200)
            speech.say("Pause and check your camera framing.", urgent = true)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(exercise.name, style = MaterialTheme.typography.headlineMedium)
        if (practice) Text("Practice · Reps here stay out of your workout history.")
        else Text("Live coaching · $sets " + if (sets == 1) "set logged" else "sets logged")
        if (stopped) {
            Text("Stop exercising if you feel pain, dizziness, or unusual discomfort.")
            OutlinedButton(onClick = onStoppedFinish) { Text(if (practice) "Leave practice" else "Finish exercise") }
        } else {
            Text("Set your phone down for a side view. Use good lighting, keep the area clear, and keep your working joints in frame.")
            calibrationNote?.let { Text(it) }
            if (permission && error == null) {
                key(front, calibrating, target) {
                    PosePreview(
                        exercise, front, activeSet, resting, target, calibrating,
                        checkRecorder = checkRecorder,
                        onReading = { result ->
                            latestStats = result.stats
                            reading = result.copy(
                                angle = result.angle.takeIf { practice },
                                phase = result.phase.takeIf { practice },
                                currentHoldMs = (result.currentHoldMs / 1000) * 1000,
                                stats = CoachingStats(longestHoldMs = (result.stats.longestHoldMs / 1000) * 1000)
                            )
                            val saved = result.calibrationTarget
                            if (calibrating && saved != null) {
                                preferences.edit().putFloat(rangeKey, saved.toFloat()).apply()
                                target = saved
                                calibrating = false
                                calibrationNote = "Comfortable range saved. Form cues still use the exercise’s own rules."
                            }
                        },
                        onError = {
                            if (checking) finishCheck()
                            error = it
                        }
                    )
                }
                val holding = exercise.tracking == Tracking.HOLD
                val currentReps = reading.reps
                val bestSeconds = (reading.stats.longestHoldMs / 1000).toInt()
                if (!calibrating) {
                    Text(
                        if (holding) "Hold ${reading.currentHoldMs / 1000}" + (targetHold?.let { " / $it" } ?: "") + " s"
                        else if (targetReps == null) "$currentReps " + if (currentReps == 1) "rep" else "reps"
                        else "$currentReps / $targetReps reps",
                        style = MaterialTheme.typography.headlineMedium
                    )
                    if (holding && bestSeconds > 0) Text("Longest observed hold · $bestSeconds s")
                }
                Text(reading.message)
                if (practice) {
                    reading.phase?.let { Text("Phase · $it") }
                    reading.angle?.let { Text((exercise.camera?.angleLabel ?: "Angle") + " · $it°") }
                    Text(
                        if (reading.confidence != null) "Working joints visible"
                        else "Tracking unavailable"
                    )
                }
                if (restSeconds > 0 && !practice) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Rest · " + restSeconds + "s")
                        TextButton(onClick = onSkipRest) { Text("Skip rest") }
                    }
                }
                if (!practice) {
                    Button(
                        onClick = {
                            activeSet.incrementAndGet()
                            onSave(if (holding) bestSeconds else currentReps, latestStats)
                            reading = CoachReading(0, "Hold the starting position for the next set.")
                        },
                        enabled = if (holding) bestSeconds > 0 else currentReps > 0,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (holding) "Log hold" else "Log $currentReps " + if (currentReps == 1) "rep" else "reps")
                    }
                }
                TextButton(onClick = { front = !front }, enabled = currentReps == 0 && bestSeconds == 0 && !calibrating && !checking) {
                    Text("Switch camera")
                }
                if (practice && exercise.camera?.calibrates == true) {
                    TextButton(enabled = !checking, onClick = {
                        calibrating = !calibrating
                        calibrationNote = if (calibrating) "Use a slow, comfortable rep. There’s no need to reach your maximum range." else null
                    }) { Text(if (calibrating) "Cancel range practice" else "Practice my range") }
                    if (!calibrating && target != null) {
                        TextButton(enabled = !checking, onClick = {
                            preferences.edit().remove(rangeKey).apply()
                            target = null
                            calibrationNote = "Default rep range restored."
                        }) { Text("Reset range") }
                    }
                }
            } else if (!permission) {
                Text(if (denied) "Allow camera access in Android settings or continue manually." else "Camera access is needed for coaching. Frames stay on your device.")
                Button(onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) }) { Text("Enable camera") }
            } else {
                Text(error.orEmpty())
                TextButton(onClick = {
                    reading = CoachReading(0, "Starting camera…")
                    error = null
                }) { Text("Retry camera") }
            }
            if (checkRecorder != null && permission && !calibrating) {
                TrackingCheckPanel(
                    exercise, checking, error == null, referenceMarks, checkResult,
                    onStart = {
                        val nextSet = activeSet.get() + 1
                        checkRecorder.start(nextSet, SystemClock.elapsedRealtime(), target)
                        activeSet.set(nextSet)
                        referenceMarks = 0
                        checkResult = null
                        checking = true
                        reading = CoachReading(0, "Hold the starting position.")
                    },
                    onMark = { referenceMarks = checkRecorder.markRep(SystemClock.elapsedRealtime()) },
                    onFinish = ::finishCheck
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(checked = voice, onCheckedChange = {
                    voice = it
                    preferences.edit().putBoolean("voice", it).apply()
                })
                Text("Offline voice", modifier = Modifier.padding(start = 8.dp))
            }
            if (voice && !speech.ready) Text("Voice needs an installed offline English voice. On-screen cues are available.", style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = {
                speech.stop()
                if (checking) finishCheck()
                stopped = true
                if (!practice) onDiscomfort()
            }) { Text("Pain or dizziness?") }
            if (!practice) TextButton(onClick = onManual) { Text("Switch to manual logging") }
            if (practice || sets > 0) OutlinedButton(onClick = onFinish) { Text(if (practice) "Leave practice" else finishLabel) }
            Text("Experimental camera coaching. Keep the movement comfortable and use manual logging if tracking is unreliable.", style = MaterialTheme.typography.bodySmall)
        }
    }
}


@Composable
private fun PosePreview(
    exercise: Exercise,
    front: Boolean,
    activeSet: AtomicInteger,
    resting: AtomicBoolean,
    calibratedTarget: Double?,
    calibrating: Boolean,
    checkRecorder: TrackingCheckRecorder?,
    onReading: (CoachReading) -> Unit,
    onError: (String) -> Unit
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current
    var lastFrame by remember { mutableStateOf<AnalyzedFrame?>(null) }
    var hasFrame by remember { mutableStateOf(false) }
    var latestReading by remember { mutableStateOf(CoachReading(0, "Starting camera…")) }
    var expiredFrame by remember { mutableStateOf<Long?>(null) }
    val report by rememberUpdatedState(onReading)
    val reportError by rememberUpdatedState(onError)
    val updates = remember(lifecycle, exercise, front) { Channel<CameraUpdate>(Channel.CONFLATED) }
    val previewHeight = (LocalConfiguration.current.screenHeightDp * .47f).coerceIn(180f, 420f).dp
    LaunchedEffect(updates) {
        for ((frame, reading) in updates) {
            if (frame.set != activeSet.get()) continue
            lastFrame = frame
            hasFrame = true
            latestReading = reading
            val tooOld = SystemClock.elapsedRealtime() - frame.observedAt >= MAX_POSE_FRAME_AGE_MS
            report(if (tooOld) reading.withoutLiveEvidence() else reading)
        }
    }
    LaunchedEffect(updates) {
        delay(12_000)
        if (!hasFrame) {
            reportError("The camera didn't deliver frames. Try again or log manually.")
        }
    }
    LaunchedEffect(updates) {
        while (isActive) {
            delay(100)
            val frame = lastFrame ?: continue
            if (expiredFrame != frame.observedAt &&
                SystemClock.elapsedRealtime() - frame.observedAt >= MAX_POSE_FRAME_AGE_MS
            ) {
                expiredFrame = frame.observedAt
                if (frame.set == activeSet.get()) report(latestReading.withoutLiveEvidence())
            }
        }
    }

    DisposableEffect(updates) {
        val main = ContextCompat.getMainExecutor(context)
        val worker = Executors.newSingleThreadExecutor()
        val active = AtomicBoolean(true)
        val failed = AtomicBoolean(false)
        val providerFuture = ProcessCameraProvider.getInstance(context)
        val analysis = ImageAnalysis.Builder()
            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .build()
        var provider: ProcessCameraProvider? = null
        var detector: PoseLandmarker? = null
        var coach = PoseSessionCoach(exercise, calibratedTarget, calibrating)
        var wasResting = false
        var set = activeSet.get()
        var last = -100L
        val mirrored = AtomicBoolean(false)
        val buffers = PoseFrameBuffers()
        val power = context.getSystemService(PowerManager::class.java)
        val cooling = AtomicBoolean((power?.currentThermalStatus ?: 0) >= PowerManager.THERMAL_STATUS_SEVERE)
        val thermalListener = PowerManager.OnThermalStatusChangedListener {
            cooling.set(it >= PowerManager.THERMAL_STATUS_SEVERE)
        }
        power?.addThermalStatusListener(main, thermalListener)
        val timings = if (Log.isLoggable("FitnessTiming", Log.DEBUG)) LongArray(60) else null
        var timingIndex = 0
        var timingStart = 0L

        fun fail(message: String, cause: Throwable) {
            if (failed.compareAndSet(false, true) && active.get()) {
                Log.e("FitnessCamera", message, cause)
                main.execute { if (active.get()) reportError(message) }
            }
        }

        worker.execute {
            if (active.get()) try {
                val options = PoseLandmarker.PoseLandmarkerOptions.builder()
                    .setBaseOptions(BaseOptions.builder().setModelAssetPath("pose_landmarker_lite.task").build())
                    .setRunningMode(RunningMode.VIDEO)
                    .setNumPoses(2)
                    .setMinPoseDetectionConfidence(.6f)
                    .setMinPosePresenceConfidence(.6f)
                    .setMinTrackingConfidence(.6f)
                    .build()
                detector = PoseLandmarker.createFromOptions(context, options)
            } catch (exception: RuntimeException) {
                fail("Pose tracking couldn't start. You can switch to manual logging.", exception)
            } catch (exception: LinkageError) {
                fail("Pose tracking is unavailable on this device. You can switch to manual logging.", exception)
            }
        }
        analysis.setAnalyzer(worker) { frame ->
            try {
                val now = SystemClock.elapsedRealtime()
                val landmarker = detector
                val isResting = resting.get()
                val sampleEvery = when {
                    isResting -> 250L
                    cooling.get() -> 150L
                    else -> 75L
                }
                if (!active.get() || failed.get() || landmarker == null || now - last < sampleEvery) return@setAnalyzer
                last = now
                val requestedSet = activeSet.get()
                if (set != requestedSet || wasResting != isResting) {
                    set = requestedSet
                    coach = PoseSessionCoach(exercise, calibratedTarget, calibrating)
                    wasResting = isResting
                }
                val upright = buffers.upright(frame)
                if (isResting) {
                    timingIndex = 0
                    val previewFrame = AnalyzedFrame(upright.asImageBitmap(), emptyList(), emptyList(), mirrored.get(), now, set)
                    updates.trySend(CameraUpdate(previewFrame, CoachReading(0, "Coaching resumes after rest.")))
                    return@setAnalyzer
                }
                // MediaPipe owns its input. The preview retains the analyzed frame.
                val modelInput = upright.copy(Bitmap.Config.ARGB_8888, false)
                val poses = BitmapImageBuilder(modelInput).build().use { input ->
                    landmarker.detectForVideo(input, now).landmarks()
                }
                val width = upright.width
                val height = upright.height
                val points = poses.singleOrNull().orEmpty().map { landmark ->
                    Joint(
                        landmark.x().toDouble() * width,
                        landmark.y().toDouble() * height,
                        minOf(landmark.visibility().orElse(0f), landmark.presence().orElse(1f))
                    )
                }
                val fresh = SystemClock.elapsedRealtime() - now < MAX_POSE_FRAME_AGE_MS
                val movement = if (fresh) measureMovement(exercise.id, points, width, height, coach.trackedSide) else null
                val feedback = when {
                    !fresh -> cameraPaused
                    poses.size > 1 -> "Keep just one person in frame."
                    points.isEmpty() -> "Step into view so the camera can find you."
                    else -> "Use a side view and keep the working joints visible. Tracking is paused."
                }
                val result = coach.frame(now, movement, feedback)
                val frameSet = set
                checkRecorder?.observe(frameSet, now, result, mirrored.get())
                val previewFrame = AnalyzedFrame(
                    upright.asImageBitmap(), points,
                    movement?.let { poseBones(exercise.id, it.side) }.orEmpty(), mirrored.get(), now, frameSet
                )
                updates.trySend(CameraUpdate(previewFrame, result))
                if (timings != null) {
                    if (timingIndex == 0) timingStart = now
                    val finished = SystemClock.elapsedRealtime()
                    timings[timingIndex++] = finished - now
                    if (timingIndex == timings.size) {
                        timings.sort()
                        Log.d("FitnessTiming", "${exercise.id} samples=${timings.size} window_ms=${finished - timingStart} " +
                            "analyzer_p50_ms=${timings[29]} analyzer_p95_ms=${timings[56]}")
                        timingIndex = 0
                    }
                }
            } catch (exception: RuntimeException) {
                fail("Camera tracking stopped. Try again or log manually.", exception)
            } finally {
                frame.close()
            }
        }
        providerFuture.addListener({
            if (active.get()) try {
                val cameraProvider = providerFuture.get()
                provider = cameraProvider
                val preferred = if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
                val fallback = if (front) CameraSelector.DEFAULT_BACK_CAMERA else CameraSelector.DEFAULT_FRONT_CAMERA
                val selector = if (cameraProvider.hasCamera(preferred)) preferred else fallback
                mirrored.set(selector == CameraSelector.DEFAULT_FRONT_CAMERA)
                cameraProvider.bindToLifecycle(lifecycle, selector, analysis)
            } catch (exception: Exception) {
                fail("Couldn't open the camera. Check access or switch to manual logging.", exception)
            }
        }, main)

        onDispose {
            active.set(false)
            power?.removeThermalStatusListener(thermalListener)
            updates.cancel()
            analysis.clearAnalyzer()
            provider?.unbind(analysis)
            worker.execute {
                try {
                    detector?.close()
                } finally {
                    buffers.close()
                }
            }
            worker.shutdown()
        }
    }

    Box(Modifier.fillMaxWidth().height(previewHeight).clip(RoundedCornerShape(18.dp)).background(Color(0xFF16241E))) {
        Canvas(Modifier.matchParentSize()) {
            val frame = lastFrame ?: return@Canvas
            drawAnalyzedFrame(frame, showPose = expiredFrame != frame.observedAt)
        }
        if (!hasFrame) CircularProgressIndicator(Modifier.align(Alignment.Center), color = Color(0xFFD9ED9B))
    }
}

private fun CoachReading.withoutLiveEvidence() = copy(
    message = cameraPaused, phase = null, angle = null, confidence = null, currentHoldMs = 0, cue = null,
    calibrationTarget = null
)

private fun DrawScope.drawAnalyzedFrame(frame: AnalyzedFrame, showPose: Boolean) {
    val width = frame.image.width
    val height = frame.image.height
    val bounds = PoseFrameLayout.fit(width, height, size.width.roundToInt(), size.height.roundToInt()) ?: return
    scale(
        scaleX = if (frame.mirrored) -1f else 1f,
        scaleY = 1f,
        pivot = Offset(bounds.left + bounds.width / 2f, 0f)
    ) {
        drawImage(
            frame.image,
            dstOffset = IntOffset(bounds.left, bounds.top),
            dstSize = IntSize(bounds.width, bounds.height)
        )
    }
    if (!showPose || frame.points.size < 33 ||
        SystemClock.elapsedRealtime() - frame.observedAt >= MAX_POSE_FRAME_AGE_MS
    ) return

    fun Joint.position() = Offset(bounds.x(x, width, frame.mirrored), bounds.y(y, height))
    for ((from, to) in frame.bones) {
        val first = frame.points[from]
        val second = frame.points[to]
        if (!first.canDraw(width, height) || !second.canDraw(width, height)) continue
        val start = first.position()
        val end = second.position()
        drawLine(Color(0xFFD9ED9B), start, end, 2.dp.toPx())
        drawCircle(Color.White, 2.6.dp.toPx(), start)
        drawCircle(Color.White, 2.6.dp.toPx(), end)
    }
}




