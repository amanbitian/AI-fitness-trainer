package com.fitnesstrainer.app

import android.content.pm.PackageManager
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import java.util.UUID

class WatchImportDeviceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val dbName = "watch-test-" + UUID.randomUUID() + ".db"
    private val store = WatchStore(context, dbName)
    private val now = Instant.parse("2026-12-02T09:00:00Z")
    private val clock = Clock.fixed(now, ZoneOffset.UTC)
    private val kind = WatchKind.STEPS

    @After fun cleanup() {
        store.close()
        context.deleteDatabase(dbName)
    }

    @Test fun importsPagesUpdatesAndDeletesWithoutDuplicatingRecords() = runBlocking {
        val feed = TestFeed(
            tokens = listOf("start"),
            read = { _, page ->
                if (page == null) WatchPage(listOf(entry("session-a", 125, 100)), "later")
                else WatchPage(listOf(entry("session-b", 25, 100)), null)
            },
            changes = { token ->
                when (token) {
                    "start" -> WatchChanges(listOf(WatchChange.Upsert(entry("session-a", 145, 200))), "update", true, false)
                    "update" -> WatchChanges(listOf(WatchChange.Delete("session-b")), "first-end", false, false)
                    "first-end" -> WatchChanges(listOf(WatchChange.Upsert(entry("session-a", 145, 200))), "next-end", false, false)
                    else -> error("Unexpected changes token $token")
                }
            }
        )
        val importer = WatchImporter(store, feed, clock)
        assertEquals(1, importer.sync(listOf(kind), history = false).succeeded)
        assertEquals(1, importer.sync(listOf(kind), history = false).succeeded)

        WatchStore(context, dbName).use { reopened ->
            assertEquals(listOf(WatchCategory(kind, 1)), reopened.categories())
            assertEquals("next-end", reopened.checkpoint(kind)?.token)
            assertEquals(now.toEpochMilli(), reopened.lastSync())
            val record = reopened.rows(kind, 0, 20).single()
            assertEquals("session-a", record.id)
            assertEquals("145 steps", record.summary)
            assertEquals("{\"Steps\":145}", reopened.details(record))
        }
    }

    @Test fun expiredTokenRebuildsVisibleRecordsAndKeepsOlderArchive() = runBlocking {
        val old = entry("old", 75, 100, daysAgo = 40)
        val removed = entry("removed", 60, 100)
        val replacement = entry("replacement", 350, 100)
        var readCalls = 0
        val feed = TestFeed(
            tokens = listOf("older", "recent"),
            read = { from, _ ->
                readCalls++
                if (from == Instant.EPOCH) WatchPage(listOf(old, removed), null)
                else WatchPage(listOf(replacement), null)
            },
            changes = { token ->
                when (token) {
                    "older" -> WatchChanges(emptyList(), "expired", false, false)
                    "expired" -> WatchChanges(emptyList(), "", false, true)
                    "recent" -> WatchChanges(emptyList(), "recovered", false, false)
                    else -> error("Unexpected changes token $token")
                }
            }
        )
        val importer = WatchImporter(store, feed, clock)
        importer.sync(listOf(kind), history = true)
        importer.sync(listOf(kind), history = false)
        assertEquals(2, readCalls)
        assertEquals(listOf("replacement", "old"), store.rows(kind, 0, 20).map { it.id })
        assertEquals(WatchCheckpoint("recovered", false), store.checkpoint(kind))

        clearWatchHistory(store)
        assertNull(store.checkpoint(kind))
        assertNull(store.lastSync())
        assertTrue(store.categories().isEmpty())
    }

    @Test fun allReadPermissionsAreDeclaredAndNoHealthWritesOrNetworkAreRequested() {
        @Suppress("DEPRECATION")
        val permissions = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
            .requestedPermissions.orEmpty().toSet()
        assertTrue(permissions.containsAll(WatchKind.entries.map { it.permission }))
        assertTrue(permissions.none { it.startsWith("android.permission.health.WRITE_") })
        assertFalse("android.permission.INTERNET" in permissions)
    }

    private fun entry(id: String, steps: Int, updated: Long, daysAgo: Long = 2): WatchEntry {
        val start = now.minus(daysAgo, ChronoUnit.DAYS).toEpochMilli()
        return WatchEntry(
            kind, id, SAMSUNG_HEALTH, start, start + 60_000, 19800, 19800, updated,
            2, null, null, null, null, 0, "Steps", "$steps steps", "{\"Steps\":$steps}"
        )
    }

    private class TestFeed(
        tokens: List<String>,
        private val read: (Instant, String?) -> WatchPage,
        private val changes: (String) -> WatchChanges
    ) : WatchFeed {
        private val iterator = tokens.iterator()
        override suspend fun newToken(kind: WatchKind): String = iterator.next()
        override suspend fun records(kind: WatchKind, from: Instant, to: Instant, page: String?): WatchPage =
            read(from, page)
        override suspend fun changes(kind: WatchKind, token: String): WatchChanges = changes(token)
    }
}

