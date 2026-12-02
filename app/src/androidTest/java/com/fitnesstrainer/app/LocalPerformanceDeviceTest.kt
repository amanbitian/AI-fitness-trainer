package com.fitnesstrainer.app

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer
import java.util.UUID

class LocalPerformanceDeviceTest {
    @Test fun reuseKeepsPreviouslyRotatedPreviewPixelsUnchanged() {
        PoseFrameBuffers().use { buffers ->
            val first = buffers.rotatePacked(rgba(0xdf, 0x17, 0x35, 0xff, 0x0e, 0x76, 0xa1, 0xff), 2, 1, 90)
            val next = buffers.rotatePacked(rgba(0x47, 0x95, 0x14, 0xff, 0x0e, 0x76, 0xa1, 0xff), 2, 1, 90)
            try {
                assertEquals(1, first.width)
                assertEquals(2, first.height)
                assertEquals(0xffdf1735.toInt(), first.getPixel(0, 0))
                assertEquals(0xff0e76a1.toInt(), first.getPixel(0, 1))
                assertEquals(0xff479514.toInt(), next.getPixel(0, 0))
            } finally {
                first.recycle()
                next.recycle()
            }
        }
    }

    @Test fun upgradePreservesWorkoutSetsAndMealsAndSupportsCoachingExport() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "history-upgrade-" + UUID.randomUUID() + ".db"
        try {
            context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { db ->
                db.execSQL("CREATE TABLE sets (id INTEGER PRIMARY KEY, session_id TEXT NOT NULL, exercise TEXT NOT NULL, reps INTEGER NOT NULL, recorded_at INTEGER NOT NULL)")
                db.execSQL("CREATE TABLE meals (id INTEGER PRIMARY KEY, date_key TEXT NOT NULL, name TEXT NOT NULL, grams REAL NOT NULL, kcal REAL NOT NULL, protein REAL NOT NULL, carbs REAL NOT NULL, fat REAL NOT NULL)")
                db.execSQL("CREATE INDEX meals_by_date ON meals(date_key)")
                db.execSQL("INSERT INTO sets VALUES (1, 'prior-workout', 'Bodyweight squat', 10, 100)")
                db.execSQL("INSERT INTO sets VALUES (2, 'prior-workout', 'Bodyweight squat', 8, 200)")
                db.execSQL("INSERT INTO meals VALUES (1, '2026-12-02', 'Apple', 100, 61, .17, 14.8, .15)")
                db.version = 2
            }
            WorkoutStore(context, name).use { store ->
                assertEquals(listOf(History("Bodyweight squat", 2, 18, 200, "prior-workout")), store.history())
                assertEquals("Apple", store.meals("2026-12-02").single().name)
                val query = "EXPLAIN QUERY PLAN SELECT session_id, exercise, COUNT(*), SUM(reps), MAX(recorded_at) " +
                    "FROM sets GROUP BY session_id, exercise ORDER BY MAX(recorded_at) DESC"
                val plan = store.readableDatabase.rawQuery(query, null).use { cursor ->
                    buildList { while (cursor.moveToNext()) add(cursor.getString(3)) }
                }
                assertTrue(plan.any { "COVERING INDEX sets_history" in it })
                assertEquals(listOf(10, 8), store.loggedSets("prior-workout").map { it.reps })
                assertTrue(store.loggedSets("prior-workout").all { it.evidence == null })
                val stats = CoachingStats(durationMs = 4000, trackedMs = 3000, meanConfidence = .9f, longestHoldMs = 1700)
                store.save("new-workout", "Forearm plank", 0, SetEvidence("plank", 1, 1700, 5.0, stats.toJson()))
                store.recordElapsed("new-workout", 5000, true)
                store.recordExertion("new-workout", 6)
                store.recordElapsed("new-workout", 4000)
                assertEquals(SessionNotes(5000, 6, true), store.sessionNotes("new-workout"))
                val logged = store.loggedSets("new-workout").single()
                assertEquals(1700L, logged.evidence?.holdMs)
                assertEquals(75, logged.evidence?.stats?.getInt("coverage_percent"))
                assertEquals(5.0, logged.evidence?.loadKg)
                val export = store.workoutExport().getJSONArray("sessions")
                assertEquals(2, export.length())
                val new = export.getJSONObject(0)
                assertEquals("new-workout", new.getString("id"))
                assertTrue(new.getBoolean("stopped_for_discomfort"))
                assertEquals("plank", new.getJSONArray("sets").getJSONObject(0).getString("exercise_id"))
                val old = export.getJSONObject(1).getJSONArray("sets").getJSONObject(0)
                assertFalse(old.has("camera"))
                store.clear()
                assertTrue(store.history().isEmpty())
                assertTrue(store.loggedSets("new-workout").isEmpty())
                assertEquals(SessionNotes(null, null, false), store.sessionNotes("new-workout"))
                assertEquals("Apple", store.meals("2026-12-02").single().name)
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    @Test fun exportOmitsEmptyCircuitsAndKeepsExplicitDiscomfortNotes() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "empty-workout-${UUID.randomUUID()}.db"
        try {
            WorkoutStore(context, name).use { store ->
                store.recordElapsed("only-skipped", 5000)
                assertEquals(SessionNotes(null, null, false), store.sessionNotes("only-skipped"))
                store.writableDatabase.execSQL(
                    "INSERT INTO coach_sessions(session_id, elapsed_ms) VALUES ('legacy-empty', 5000)"
                )
                store.recordElapsed("paused", 2000, discomfort = true)
                val sessions = store.workoutExport().getJSONArray("sessions")
                assertEquals(1, sessions.length())
                val paused = sessions.getJSONObject(0)
                assertEquals("paused", paused.getString("id"))
                assertTrue(paused.getBoolean("stopped_for_discomfort"))
                assertEquals(0, paused.getJSONArray("sets").length())
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    private fun rgba(vararg bytes: Int) = ByteBuffer.wrap(ByteArray(bytes.size) { bytes[it].toByte() })
}


