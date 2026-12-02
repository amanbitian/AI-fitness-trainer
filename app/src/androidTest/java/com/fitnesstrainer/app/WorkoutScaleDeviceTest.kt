package com.fitnesstrainer.app

import android.os.SystemClock
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.UUID

class WorkoutScaleDeviceTest {
    @Test fun localArchiveHandlesSixHundredWorkouts() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "archive-audit-${UUID.randomUUID()}.db"
        try {
            WorkoutStore(context, name).use { store ->
                val db = store.writableDatabase
                db.execSQL(
                    "WITH RECURSIVE sample(i) AS (SELECT 1 UNION ALL SELECT i + 1 FROM sample WHERE i < 3000) " +
                        "INSERT INTO sets(session_id, exercise, reps, recorded_at) " +
                        "SELECT printf('audit-%04d', (i - 1) / 5), 'Bodyweight squat', 8, i * 1000 FROM sample"
                )
                db.execSQL(
                    "INSERT INTO coach_sessions(session_id, elapsed_ms, exertion) " +
                        "SELECT DISTINCT session_id, 600000, 6 FROM sets WHERE id % 10 = 1"
                )
                store.history()
                store.workoutExport().toString()
                val historyTimes = List(5) {
                    val started = SystemClock.elapsedRealtimeNanos()
                    val history = store.history()
                    val elapsed = SystemClock.elapsedRealtimeNanos() - started
                    assertEquals(600, history.size)
                    assertEquals(24000, history.sumOf { it.reps })
                    elapsed / 1_000_000.0
                }
                val exportTimes = List(5) {
                    val started = SystemClock.elapsedRealtimeNanos()
                    val result = store.workoutExport().toString()
                    val elapsed = SystemClock.elapsedRealtimeNanos() - started
                    val sessions = JSONObject(result).getJSONArray("sessions")
                    assertEquals(600, sessions.length())
                    assertEquals(5, sessions.getJSONObject(0).getJSONArray("sets").length())
                    assertEquals(6, sessions.getJSONObject(0).getInt("exertion"))
                    elapsed / 1_000_000.0
                }
                Log.i("FitnessArchiveBench", "history_ms=$historyTimes export_ms=$exportTimes")
            }
        } finally {
            context.deleteDatabase(name)
        }
    }
}
