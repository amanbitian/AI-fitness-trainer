package com.fitnesstrainer.app

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date
import java.util.UUID

private val Ink = Color(0xFF172620)
private val Forest = Color(0xFF164F3D)
private val Lime = Color(0xFFD9ED9B)
private val Paper = Color(0xFFF7F8F2)
private val Muted = Color(0xFF66746D)
private val weightedEquipment = setOf("Dumbbells", "Barbell", "Barbell and rack", "Kettlebell", "Weight plate")

internal class WorkoutStore(context: Context, name: String = "workouts.db") : SQLiteOpenHelper(context, name, null, 4) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE sets (id INTEGER PRIMARY KEY, session_id TEXT NOT NULL, exercise TEXT NOT NULL, reps INTEGER NOT NULL, recorded_at INTEGER NOT NULL)")
        createFoodTable(db)
        createHistoryIndex(db)
        createCoachingTables(db)
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) createFoodTable(db)
        if (oldVersion < 3) createHistoryIndex(db)
        if (oldVersion < 4) createCoachingTables(db)
    }

    private fun createFoodTable(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE meals (id INTEGER PRIMARY KEY, date_key TEXT NOT NULL, name TEXT NOT NULL, " +
                "grams REAL NOT NULL, kcal REAL NOT NULL, protein REAL NOT NULL, carbs REAL NOT NULL, fat REAL NOT NULL)"
        )
        db.execSQL("CREATE INDEX meals_by_date ON meals(date_key)")
    }

    private fun createHistoryIndex(db: SQLiteDatabase) {
        db.execSQL("CREATE INDEX sets_history ON sets(session_id, exercise, recorded_at, reps)")
    }

    private fun createCoachingTables(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE coach_sets (set_id INTEGER PRIMARY KEY, exercise_id TEXT NOT NULL, " +
                "definition_version INTEGER NOT NULL, hold_ms INTEGER, load_kg REAL, metrics TEXT)"
        )
        db.execSQL(
            "CREATE TABLE coach_sessions (session_id TEXT PRIMARY KEY, elapsed_ms INTEGER, exertion INTEGER, " +
                "discomfort INTEGER NOT NULL DEFAULT 0)"
        )
    }

    private fun write(action: (SQLiteDatabase) -> Unit) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            action(db)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun addMeal(date: String, name: String, grams: Double, totals: Nutrients) {
        writableDatabase.insertOrThrow("meals", null, ContentValues().apply {
            put("date_key", date)
            put("name", name)
            put("grams", grams)
            put("kcal", totals.kcal)
            put("protein", totals.protein)
            put("carbs", totals.carbs)
            put("fat", totals.fat)
        })
    }

    fun meals(date: String): List<Meal> = buildList {
        readableDatabase.rawQuery(
            "SELECT id, name, grams, kcal, protein, carbs, fat FROM meals WHERE date_key = ? ORDER BY id DESC",
            arrayOf(date)
        ).use { cursor ->
            while (cursor.moveToNext()) {
                add(Meal(
                    cursor.getLong(0), cursor.getString(1), cursor.getDouble(2),
                    Nutrients(cursor.getDouble(3), cursor.getDouble(4), cursor.getDouble(5), cursor.getDouble(6))
                ))
            }
        }
    }

    fun deleteMeal(id: Long) {
        writableDatabase.delete("meals", "id = ?", arrayOf(id.toString()))
    }
    fun save(session: String, exercise: String, reps: Int, evidence: SetEvidence? = null) = write { db ->
        val row = db.insertOrThrow("sets", null, ContentValues().apply {
            put("session_id", session)
            put("exercise", exercise)
            put("reps", reps)
            put("recorded_at", System.currentTimeMillis())
        })
        if (evidence != null) db.insertOrThrow("coach_sets", null, ContentValues().apply {
            put("set_id", row)
            put("exercise_id", evidence.exerciseId)
            put("definition_version", evidence.version)
            put("hold_ms", evidence.holdMs)
            put("load_kg", evidence.loadKg)
            put("metrics", evidence.stats?.toString())
        })
    }

    fun history(): List<History> = buildList {
        readableDatabase.rawQuery(
            "SELECT session_id, exercise, COUNT(*), SUM(reps), MAX(recorded_at) FROM sets " +
                "GROUP BY session_id, exercise ORDER BY MAX(recorded_at) DESC", null
        ).use { cursor ->
            while (cursor.moveToNext()) add(
                History(cursor.getString(1), cursor.getInt(2), cursor.getInt(3), cursor.getLong(4), cursor.getString(0))
            )
        }
    }

    fun loggedSets(session: String): List<LoggedSet> = buildList {
        readableDatabase.rawQuery(
            "SELECT s.exercise, s.reps, s.recorded_at, c.exercise_id, c.definition_version, c.hold_ms, c.load_kg, c.metrics " +
                "FROM sets s LEFT JOIN coach_sets c ON s.id = c.set_id WHERE s.session_id = ? ORDER BY s.id",
            arrayOf(session)
        ).use { cursor ->
            while (cursor.moveToNext()) add(cursor.loggedSet(0))
        }
    }

    private fun Cursor.loggedSet(start: Int): LoggedSet {
        val evidence = if (isNull(start + 3)) null else SetEvidence(
            getString(start + 3), getInt(start + 4),
            if (isNull(start + 5)) null else getLong(start + 5),
            if (isNull(start + 6)) null else getDouble(start + 6),
            getString(start + 7)?.let { org.json.JSONObject(it) }
        )
        return LoggedSet(getString(start), getInt(start + 1), getLong(start + 2), evidence)
    }

    private fun Cursor.notes(start: Int) = SessionNotes(
        if (isNull(start)) null else getLong(start),
        if (isNull(start + 1)) null else getInt(start + 1),
        getInt(start + 2) != 0
    )

    fun sessionNotes(session: String): SessionNotes = readableDatabase.rawQuery(
        "SELECT elapsed_ms, exertion, discomfort FROM coach_sessions WHERE session_id = ?", arrayOf(session)
    ).use { cursor ->
        if (cursor.moveToFirst()) cursor.notes(0) else SessionNotes(null, null, false)
    }

    fun recordElapsed(session: String, elapsed: Long, discomfort: Boolean = false) = write { db ->
        if (!discomfort && !db.rawQuery(
                "SELECT 1 FROM sets WHERE session_id = ? LIMIT 1", arrayOf(session)
            ).use { it.moveToFirst() }) return@write
        ensureSession(db, session)
        db.execSQL(
            "UPDATE coach_sessions SET elapsed_ms = MAX(COALESCE(elapsed_ms, 0), ?), " +
                "discomfort = MAX(discomfort, ?) WHERE session_id = ?",
            arrayOf(elapsed.coerceAtLeast(0), if (discomfort) 1 else 0, session)
        )
    }

    fun recordExertion(session: String, exertion: Int) = write { db ->
        require(exertion in 1..10)
        ensureSession(db, session)
        db.execSQL("UPDATE coach_sessions SET exertion = ? WHERE session_id = ?", arrayOf(exertion, session))
    }

    private fun ensureSession(db: SQLiteDatabase, session: String) {
        db.execSQL("INSERT OR IGNORE INTO coach_sessions(session_id) VALUES (?)", arrayOf(session))
    }

    fun workoutExport(): org.json.JSONObject {
        val db = writableDatabase
        val snapshot = mutableListOf<WorkoutExportSession>()
        db.beginTransactionNonExclusive()
        try {
            db.rawQuery(
                """
                WITH workout_ids AS (
                    SELECT session_id FROM sets
                    UNION
                    SELECT session_id FROM coach_sessions WHERE discomfort != 0 OR exertion IS NOT NULL
                )
                SELECT w.session_id, n.elapsed_ms, n.exertion, n.discomfort, s.id,
                       s.exercise, s.reps, s.recorded_at,
                       c.exercise_id, c.definition_version, c.hold_ms, c.load_kg, c.metrics
                FROM workout_ids w
                LEFT JOIN coach_sessions n ON n.session_id = w.session_id
                LEFT JOIN sets s ON s.session_id = w.session_id
                LEFT JOIN coach_sets c ON c.set_id = s.id
                ORDER BY w.session_id, s.id
                """.trimIndent(), null
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    val id = cursor.getString(0)
                    val workout = snapshot.lastOrNull()?.takeIf { it.id == id }
                        ?: WorkoutExportSession(id, cursor.notes(1)).also(snapshot::add)
                    if (!cursor.isNull(4)) workout.sets.add(cursor.loggedSet(5))
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return workoutExport(snapshot)
    }

    fun clear() = write { db ->
        db.delete("coach_sets", null, null)
        db.delete("coach_sessions", null, null)
        db.delete("sets", null, null)
    }

    companion object {
        @Volatile private var instance: WorkoutStore? = null

        fun local(context: Context): WorkoutStore = instance ?: synchronized(this) {
            instance ?: WorkoutStore(context.applicationContext).also { instance = it }
        }
    }
}
internal data class History(val exercise: String, val sets: Int, val reps: Int, val date: Long, val sessionId: String? = null)

class MainActivity : ComponentActivity() {
    private val store by lazy { WorkoutStore.local(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = true
        setContent { MaterialTheme(colorScheme = lightColorScheme(primary = Forest, background = Paper, surface = Color.White, onSurface = Ink)) { TrainerApp(store) } }
    }

}

@Composable
private fun TrainerApp(store: WorkoutStore) {
    var screen by rememberSaveable { mutableStateOf("home") }
    var selectedId by rememberSaveable { mutableStateOf("squat") }
    var sessionId by rememberSaveable { mutableStateOf("") }
    var sessionStarted by rememberSaveable { mutableLongStateOf(0L) }
    var summaryId by rememberSaveable { mutableStateOf("") }
    var practiceBack by rememberSaveable { mutableStateOf("detail") }
    var learnBack by rememberSaveable { mutableStateOf("detail") }
    var circuitTitle by rememberSaveable { mutableStateOf("") }
    var circuitOrder by rememberSaveable { mutableStateOf("") }
    var circuitPosition by rememberSaveable { mutableIntStateOf(0) }
    var circuitRounds by rememberSaveable { mutableIntStateOf(1) }
    var circuitReps by rememberSaveable { mutableIntStateOf(5) }
    var circuitHold by rememberSaveable { mutableIntStateOf(20) }
    var circuitLoad by rememberSaveable { mutableStateOf<Double?>(null) }
    val circuitEditorState = rememberSaveableStateHolder()
    val inCircuit = circuitOrder.isNotEmpty()
    val circuitSteps = if (inCircuit) circuitOrder.split(',') else emptyList()
    var showLoad by rememberSaveable { mutableStateOf(false) }
    var loadText by rememberSaveable { mutableStateOf("") }
    val manualLoad = loadText.replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it in 0.0..1000.0 }
    var librarySearch by rememberSaveable { mutableStateOf("") }
    var completed by rememberSaveable { mutableIntStateOf(0) }
    var reps by rememberSaveable { mutableIntStateOf(10) }
    var targetReps by rememberSaveable { mutableIntStateOf(0) }
    var targetSets by rememberSaveable { mutableIntStateOf(0) }
    var restLength by rememberSaveable { mutableIntStateOf(60) }
    var restUntil by rememberSaveable { mutableLongStateOf(0L) }
    var revision by remember { mutableIntStateOf(0) }
    var confirmClear by remember { mutableStateOf(false) }
    val exercise = exercises.firstOrNull { it.id == selectedId } ?: exercises.first()
    val history by produceState(emptyList<History>(), store, revision) {
        value = withContext(Dispatchers.IO) { store.history() }
    }
    val detailBack = if (targetSets > 0) "plan" else "library"
    fun startWorkout(mode: String) {
        sessionId = UUID.randomUUID().toString()
        sessionStarted = SystemClock.elapsedRealtime()
        completed = 0
        reps = targetReps.takeIf { it > 0 } ?: if (exercise.tracking == Tracking.HOLD) 20 else 10
        restUntil = 0
        screen = mode
    }
    fun startCircuit(config: CircuitConfig) {
        circuitTitle = config.title
        circuitOrder = config.steps.joinToString(",")
        circuitPosition = 0
        circuitRounds = config.rounds
        circuitReps = config.reps
        circuitHold = config.holdSeconds
        circuitLoad = config.loadKg
        restLength = config.restSeconds
        sessionId = UUID.randomUUID().toString()
        sessionStarted = SystemClock.elapsedRealtime()
        selectedId = config.steps.first()
        completed = 0
        targetSets = 0
        targetReps = 0
        restUntil = 0
        screen = "circuitStep"
    }
    val lastCircuitStep = inCircuit && circuitPosition + 1 >= circuitRounds * circuitSteps.size
    fun advanceCircuit() {
        if (lastCircuitStep) {
            store.recordElapsed(sessionId, SystemClock.elapsedRealtime() - sessionStarted)
            circuitOrder = ""
            screen = "progress"
        } else {
            circuitPosition++
            selectedId = circuitSteps[circuitPosition % circuitSteps.size]
            completed = 0
            screen = "circuitStep"
        }
    }
    fun finishWorkout(destination: String, discomfort: Boolean = false) {
        if (completed > 0 || discomfort || (inCircuit && circuitPosition > 0)) {
            store.recordElapsed(sessionId, SystemClock.elapsedRealtime() - sessionStarted, discomfort)
        }
        if (inCircuit) circuitOrder = ""
        screen = destination
    }
    fun logSet(count: Int, stats: CoachingStats? = null) {
        val timed = exercise.tracking == Tracking.HOLD
        val duration = if (timed) stats?.longestHoldMs ?: (count * 1000L) else null
        store.save(
            sessionId, exercise.name, if (timed) 0 else count,
            SetEvidence(
                exercise.id, exercise.version, duration,
                (if (inCircuit) circuitLoad else manualLoad).takeIf { exercise.equipment in weightedEquipment }, stats?.toJson()
            )
        )
        completed++
        revision++
        restUntil = SystemClock.elapsedRealtime() + restLength * 1000L
    }
    fun openPractice(from: String) {
        practiceBack = from
        screen = "practice"
    }
    val showRest = screen == "live" || screen == "workout" || screen == "circuitStep"
    val remaining by produceState(0L, restUntil, showRest) {
        if (!showRest) {
            value = 0
            return@produceState
        }
        while (true) {
            val millis = (restUntil - SystemClock.elapsedRealtime()).coerceAtLeast(0)
            value = (millis + 999) / 1000
            if (millis == 0L) break
            delay((millis - 1) % 1000 + 1)
        }
    }
    BackHandler(enabled = screen != "home") {
        screen = when (screen) {
            "detail" -> detailBack
            "workout", "live" -> {
                if (inCircuit) "circuitStep" else {
                    finishWorkout("detail")
                    "detail"
                }
            }
            "learn" -> learnBack
            "circuitEditor" -> "plan"
            "circuitStep" -> {
                finishWorkout("plan")
                "plan"
            }
            "practice" -> practiceBack
            "summary" -> "progress"
            "watch" -> "progress"
            else -> "home"
        }
    }
    Scaffold(containerColor = Paper, bottomBar = {
        if (screen in listOf("home", "library", "plan", "food", "progress")) {
            NavigationBar(containerColor = Color.White) {
                listOf("home" to "Home", "library" to "Exercises", "plan" to "Plan", "food" to "Food", "progress" to "Progress").forEach { (id, label) ->
                    NavigationBarItem(selected = screen == id, onClick = { screen = id }, icon = { Text(when(id) { "home" -> "◉"; "library" -> "▤"; "plan" -> "≡"; "food" -> "◫"; else -> "◷" }, fontSize = 20.sp) }, label = { Text(label, maxLines = 1, fontSize = 11.sp) }, colors = NavigationBarItemDefaults.colors(indicatorColor = Lime))
                }
            }
        }
    }) { padding ->
        key(screen) { LazyColumn(Modifier.fillMaxSize().padding(padding).imePadding(), contentPadding = PaddingValues(horizontal = 22.dp, vertical = 22.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            when (screen) {
                "home" -> {
                    item {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Image(
                                painter = painterResource(R.drawable.fitness_ai_logo),
                                contentDescription = stringResource(R.string.app_name),
                                modifier = Modifier.size(104.dp).clip(RoundedCornerShape(18.dp))
                            )
                            Text(
                                "Stronger,\none rep at a time.",
                                modifier = Modifier.weight(1f),
                                fontSize = 28.sp,
                                lineHeight = 33.sp,
                                fontWeight = FontWeight.Bold,
                                color = Ink
                            )
                        }
                    }
                    item { Text("Simple workouts, on your terms. Your training stays on this device.", color = Muted, lineHeight = 22.sp) }
                    item { FeatureCard("READY WHEN YOU ARE", "Make a little\ntime for you.", "Choose an exercise and log your sets at your own pace.", "Explore exercises") { screen = "library" } }
                    item { SectionTitle("Your activity", "LOCAL HISTORY") }
                    item { Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { Metric("${history.distinctBy { it.sessionId }.size}", "workouts", Modifier.weight(1f)); Metric("${history.sumOf { it.sets }}", "sets logged", Modifier.weight(1f)) } }
                    item { InfoCard("Train with your camera", "Choose an exercise and start live coaching to count reps on your device.") }
                }
                "library" -> {
                    item { Eyebrow("YOUR MOVEMENT LIBRARY") }
                    item { Text("Find your movement.", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = Ink) }
                    item { Text("Start with the basics and move at a pace that feels right.", color = Muted) }
                    item {
                        OutlinedTextField(
                            librarySearch, { librarySearch = it }, singleLine = true,
                            label = { Text("Find an exercise") }, modifier = Modifier.fillMaxWidth()
                        )
                    }
                    val query = librarySearch.trim()
                    val matching = exercises.filter {
                        it.name.contains(query, true) || it.equipment.contains(query, true) ||
                            it.category.contains(query, true) || it.searchTerms.any { term -> term.contains(query, true) }
                    }
                    if (matching.isEmpty()) item { Text("No exercises match that search.") }
                    items(matching, key = { it.id }) { e -> ExerciseCard(e) {
                        selectedId = e.id
                        showLoad = false
                        loadText = ""
                        targetReps = 0
                        targetSets = 0
                        restLength = 60
                        screen = "detail"
                    } }
                }
                "plan" -> {
                    item {
                        WorkoutPlanner(exercises, history) { planned ->
                            selectedId = planned.exercise.id
                            showLoad = false
                            loadText = ""
                            targetReps = planned.reps
                            targetSets = planned.sets
                            restLength = planned.rest
                            screen = "detail"
                        }
                    }
                    item {
                        OutlinedButton(onClick = { screen = "circuitEditor" }, modifier = Modifier.fillMaxWidth()) {
                            Text("Workout circuits")
                        }
                    }
                }
                "circuitEditor" -> item {
                    circuitEditorState.SaveableStateProvider("circuit-editor") {
                        CircuitEditor(back = { screen = "plan" }, learn = { id ->
                            selectedId = id
                            learnBack = "circuitEditor"
                            screen = "learn"
                        }, start = ::startCircuit)
                    }
                }
                "circuitStep" -> {
                    item { TextButton(onClick = { finishWorkout("progress") }) { Text("← End circuit") } }
                    item { Text(circuitTitle, style = MaterialTheme.typography.headlineSmall) }
                    item { Text("Round ${circuitPosition / circuitSteps.size + 1} of $circuitRounds · Step ${circuitPosition % circuitSteps.size + 1} of ${circuitSteps.size}") }
                    item { Text(exercise.name, style = MaterialTheme.typography.titleLarge) }
                    item { Text(if (exercise.tracking == Tracking.HOLD) "$circuitHold-second hold target" else "$circuitReps-rep target") }
                    if (remaining > 0) item {
                        Text("Rest • ${remaining}s")
                        TextButton(onClick = { restUntil = 0 }) { Text("Skip rest") }
                    }
                    if (exercise.camera != null) item {
                        Button(onClick = { reps = if (exercise.tracking == Tracking.HOLD) circuitHold else circuitReps; screen = "live" }) {
                            Text("Start live coaching")
                        }
                    }
                    item {
                        OutlinedButton(onClick = { reps = if (exercise.tracking == Tracking.HOLD) circuitHold else circuitReps; screen = "workout" }) {
                            Text("Start manual workout")
                        }
                    }
                    item { TextButton(onClick = { advanceCircuit() }) { Text(if (lastCircuitStep) "Finish circuit" else "Skip this step") } }
                }
                "food" -> item { FoodDiary(store) }
                "detail" -> {
                    item { Text(if (targetSets > 0) "←  YOUR PLAN" else "←  ALL EXERCISES", modifier = Modifier.clickable { screen = detailBack }, color = Forest, fontWeight = FontWeight.Bold, fontSize = 12.sp) }
                    item { Eyebrow(exercise.category) }
                    item { Text(exercise.name, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold, color = Ink) }
                    item { Text(exercise.equipment + " · " + exercise.tracking.label, color = Muted) }
                    if (targetSets > 0) item { Text("$targetSets sets × $targetReps reps · ${restLength}s rest", color = Forest, fontWeight = FontWeight.SemiBold) }
                    item { HorizontalDivider(color = Color(0xFFE3EAE3)) }
                    item { SectionTitle("How to move", "THE BASICS") }
                    item(key = "demo-${exercise.id}") {
                        ExerciseDemoPreview(exercise)
                    }
                    items(exercise.instructions.size) { i -> Row(horizontalArrangement = Arrangement.spacedBy(15.dp)) { Text("0${i + 1}", color = Forest, fontWeight = FontWeight.Bold); Text(exercise.instructions[i], color = Ink, lineHeight = 23.sp) } }
                    item { InfoCard("Move comfortably", "Stop if you feel pain or dizziness. Adjust the movement to suit your ability.") }
                    if (exercise.equipment in weightedEquipment && exercise.tracking != Tracking.LEARN_ONLY) item {
                        if (showLoad) {
                            OutlinedTextField(
                                loadText, { loadText = it.take(7) },
                                label = { Text("Load in kg (optional)") }, singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                isError = loadText.isNotBlank() && manualLoad == null,
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else TextButton(onClick = { showLoad = true }) { Text("Enter equipment load") }
                    }
                    if (exercise.camera != null) item {
                        Button(onClick = { startWorkout("live") }, modifier = Modifier.fillMaxWidth().height(56.dp), shape = RoundedCornerShape(16.dp)) {
                            Text("Start live coaching", fontWeight = FontWeight.Bold)
                        }
                    }
                    if (exercise.tracking != Tracking.LEARN_ONLY) item {
                        OutlinedButton(onClick = { startWorkout("workout") }, modifier = Modifier.fillMaxWidth()) { Text("Start manual workout") }
                    }
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { learnBack = "detail"; screen = "learn" }) { Text("Learn movement") }
                            if (exercise.camera != null) TextButton(onClick = { openPractice("detail") }) { Text("Practice with camera") }
                        }
                    }
                }
                "learn" -> item {
                    ExerciseLearn(exercise, back = { screen = learnBack }, practice = exercise.camera?.let { { openPractice("learn") } })
                }
                "practice" -> item {
                    LiveTraining(
                        exercise, 0, 0, null, onSave = { _, _ -> }, onManual = {},
                        onFinish = { screen = practiceBack }, practice = true
                    )
                }
                "live" -> {
                    item { TextButton(onClick = { if (inCircuit) screen = "circuitStep" else finishWorkout("detail") }) { Text(if (inCircuit) "← Circuit step" else "← End workout") } }
                    item {
                        LiveTraining(
                            exercise, completed, remaining, if (inCircuit) circuitReps else targetReps.takeIf { it > 0 },
                            onSave = ::logSet,
                            onManual = { screen = "workout" },
                            onFinish = { if (inCircuit) advanceCircuit() else finishWorkout(if (targetSets > 0) "plan" else "progress") },
                            onSkipRest = { restUntil = 0 },
                            onDiscomfort = { store.recordElapsed(sessionId, SystemClock.elapsedRealtime() - sessionStarted, true) },
                            onStoppedFinish = { finishWorkout("progress", true) },
                            targetHold = circuitHold.takeIf { inCircuit && exercise.tracking == Tracking.HOLD },
                            finishLabel = if (!inCircuit) "Finish exercise" else if (lastCircuitStep) "Finish circuit" else "Next exercise"
                        )
                    }
                }
                "workout" -> {
                    item { Text(if (inCircuit) "←  CIRCUIT STEP" else "←  END WORKOUT", modifier = Modifier.clickable { if (inCircuit) screen = "circuitStep" else finishWorkout("detail") }, color = Forest, fontWeight = FontWeight.Bold, fontSize = 12.sp) }
                    item { Eyebrow("MANUAL WORKOUT") }
                    item { Text(exercise.name, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = Ink) }
                    item { Text("$completed ${if (completed == 1) "set" else "sets"} logged", color = Muted) }
                    item { Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(24.dp)) { Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Eyebrow(if (exercise.tracking == Tracking.HOLD) "SECONDS IN THIS SET" else "REPS IN THIS SET")
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                            OutlinedButton(onClick = { if (reps > 1) reps-- }) { Text("−", fontSize = 22.sp) }
                            Text("$reps", fontSize = 48.sp, fontWeight = FontWeight.Bold, color = Ink)
                            OutlinedButton(onClick = { if (reps < 999) reps++ }) { Text("+", fontSize = 22.sp) }
                        }
                        Button(onClick = { logSet(reps) }, modifier = Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(15.dp)) { Text("Log set", fontWeight = FontWeight.Bold) }
                    } } }
                    if (remaining > 0) item { InfoCard("Rest • ${remaining}s", "Take a breath. You can log your next set whenever you're ready.") }
                    item { Text(if (exercise.tracking == Tracking.HOLD) "Enter how long you held the position." else "Repetitions are entered by you. Form is not assessed in manual workouts.", color = Muted, fontSize = 13.sp, lineHeight = 19.sp) }
                    if (completed > 0) item {
                        OutlinedButton(onClick = { if (inCircuit) advanceCircuit() else finishWorkout(if (targetSets > 0) "plan" else "progress") }, modifier = Modifier.fillMaxWidth()) {
                            Text(if (inCircuit) { if (lastCircuitStep) "Finish circuit" else "Next exercise" } else if (targetSets > 0) "Finish and return to plan" else "Finish and view progress")
                        }
                    }
                }
                "progress" -> {
                    item { Eyebrow("YOUR WORK, SAVED LOCALLY") }
                    item { Text("Every set counts.", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = Ink) }
                    item { Text("A record of the work you've put in, stored only on this device.", color = Muted) }
                    item {
                        Card(onClick = { screen = "watch" }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp)) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("Watch data", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                Text("Import and browse your Samsung Health records.")
                            }
                        }
                    }
                    item { Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { Metric("${history.distinctBy { it.sessionId }.size}", "workouts", Modifier.weight(1f)); Metric("${history.sumOf { it.reps }}", "reps logged", Modifier.weight(1f)) } }
                    item { SectionTitle("Recent activity", "YOUR HISTORY") }
                    if (history.isEmpty()) item { InfoCard("Your story starts here", "Log a set in a manual workout and it will appear here.") }
                    items(history) { h ->
                        Card(onClick = {
                            h.sessionId?.let { summaryId = it; screen = "summary" }
                        }, colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(18.dp)) {
                            Row(Modifier.fillMaxWidth().padding(18.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(h.exercise, fontWeight = FontWeight.Bold, color = Ink)
                                    Text(DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(h.date)), color = Muted, fontSize = 12.sp)
                                }
                                Text(if (h.reps == 0 && h.exercise == "Forearm plank") "${h.sets} timed sets" else "${h.sets} sets · ${h.reps} reps", color = Forest, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            }
                        }
                    }
                    if (history.isNotEmpty()) item {
                        ExportWorkouts(store)
                        TextButton(onClick = { confirmClear = true }) { Text("Clear workout history", color = Color(0xFF9C4339)) }
                    }
                }
                "summary" -> item { WorkoutSummary(store, summaryId, back = { screen = "progress" }) }
                "watch" -> item { WatchLog(onBack = { screen = "progress" }) }
            }
        } }
    }
    if (confirmClear) AlertDialog(onDismissRequest = { confirmClear = false }, title = { Text("Clear workout history?") }, text = { Text("All locally saved sets will be permanently deleted.") }, confirmButton = { TextButton(onClick = { store.clear(); revision++; confirmClear = false }) { Text("Delete history") } }, dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } })
}

@Composable private fun Eyebrow(text: String) { Text(text, color = Forest, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp) }
@Composable private fun SectionTitle(title: String, label: String) { Column(verticalArrangement = Arrangement.spacedBy(5.dp)) { Eyebrow(label); Text(title, color = Ink, fontSize = 21.sp, fontWeight = FontWeight.Bold) } }
@Composable private fun Metric(value: String, label: String, modifier: Modifier = Modifier) { Card(modifier, shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) { Column(Modifier.padding(20.dp)) { Text(value, fontSize = 28.sp, fontWeight = FontWeight.Bold, color = Ink); Text(label, color = Muted, fontSize = 13.sp) } } }
@Composable private fun InfoCard(title: String, body: String) { Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFFE8F0E8))) { Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { Text(title, fontWeight = FontWeight.Bold, color = Forest); Text(body, color = Ink, lineHeight = 20.sp, fontSize = 14.sp) } } }
@Composable
private fun ExerciseCard(e: Exercise, onClick: () -> Unit) {
    Card(
        onClick = onClick, modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(25.dp)
    ) {
        Row(
            Modifier.fillMaxWidth().padding(19.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Eyebrow(e.category)
                Text(e.name, fontWeight = FontWeight.Bold, color = Ink, fontSize = 18.sp)
                Text(e.equipment, color = Muted, fontSize = 13.sp)
            }
            Text("↗", color = Forest, fontSize = 25.sp)
        }
    }
}
@Composable private fun FeatureCard(label: String, title: String, body: String, action: String, onClick: () -> Unit) { Card(shape = RoundedCornerShape(25.dp), colors = CardDefaults.cardColors(containerColor = Forest)) { Column(Modifier.fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.spacedBy(13.dp)) { Text(label, color = Lime, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp); Text(title, color = Color.White, fontSize = 27.sp, lineHeight = 31.sp, fontWeight = FontWeight.Bold); Text(body, color = Color(0xFFDBE9DF), lineHeight = 21.sp); Button(onClick = onClick, colors = ButtonDefaults.buttonColors(containerColor = Lime, contentColor = Ink), shape = RoundedCornerShape(14.dp)) { Text(action, fontWeight = FontWeight.Bold) } } } }






