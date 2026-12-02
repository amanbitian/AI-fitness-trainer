package com.fitnesstrainer.app

import android.util.Log
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.changes.DeletionChange
import androidx.health.connect.client.changes.UpsertionChange
import androidx.health.connect.client.records.metadata.DataOrigin
import androidx.health.connect.client.request.ChangesTokenRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Clock
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

internal sealed interface WatchChange {
    data class Upsert(val entry: WatchEntry) : WatchChange
    data class Delete(val id: String) : WatchChange
}
internal data class WatchPage(val entries: List<WatchEntry>, val nextPage: String?)
internal data class WatchChanges(
    val changes: List<WatchChange>, val next: String, val hasMore: Boolean, val expired: Boolean
)

internal interface WatchFeed {
    suspend fun newToken(kind: WatchKind): String
    suspend fun records(kind: WatchKind, from: Instant, to: Instant, page: String?): WatchPage
    suspend fun changes(kind: WatchKind, token: String): WatchChanges
}

internal class SamsungHealthFeed(private val client: HealthConnectClient) : WatchFeed {
    private val origin = setOf(DataOrigin(SAMSUNG_HEALTH))

    override suspend fun newToken(kind: WatchKind): String =
        client.getChangesToken(ChangesTokenRequest(setOf(kind.type), origin))

    override suspend fun records(kind: WatchKind, from: Instant, to: Instant, page: String?): WatchPage {
        val response = client.readRecords(
            ReadRecordsRequest(
                recordType = kind.type, timeRangeFilter = TimeRangeFilter.between(from, to),
                dataOriginFilter = origin, pageSize = 200, pageToken = page
            )
        )
        return WatchPage(response.records.mapNotNull { watchEntry(kind, it) }, response.pageToken)
    }

    override suspend fun changes(kind: WatchKind, token: String): WatchChanges {
        val response = client.getChanges(token)
        return WatchChanges(
            response.changes.mapNotNull {
                when (it) {
                    is UpsertionChange -> watchEntry(kind, it.record)?.let(WatchChange::Upsert)
                    is DeletionChange -> WatchChange.Delete(it.recordId)
                    else -> null
                }
            },
            response.nextChangesToken, response.hasMore, response.changesTokenExpired
        )
    }
}

internal data class WatchSyncReport(val succeeded: Int, val failed: List<WatchKind>)
private val watchSyncMutex = Mutex()

internal class WatchImporter(private val store: WatchStore, private val feed: WatchFeed, private val clock: Clock = Clock.systemUTC()) {
    suspend fun sync(kinds: List<WatchKind>, history: Boolean): WatchSyncReport = withContext(Dispatchers.IO) {
        watchSyncMutex.withLock {
            val failed = mutableListOf<WatchKind>()
            for (kind in kinds) {
                currentCoroutineContext().ensureActive()
                try {
                    syncKind(kind, history)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Avoid writing health values or provider errors to logs.
                    Log.w("WatchImport", kind.name + " import failed: " + e.javaClass.simpleName)
                    failed += kind
                }
            }
            if (kinds.size > failed.size) store.updateLastSync(clock.millis())
            WatchSyncReport(kinds.size - failed.size, failed)
        }
    }

    private suspend fun syncKind(kind: WatchKind, history: Boolean) {
        val saved = store.checkpoint(kind)
        val checkpoint = if (saved == null || (history && !saved.includesHistory)) snapshot(kind, history) else saved
        if (!pullChanges(kind, checkpoint)) {
            // A token may expire while the app is unused. Rebuild just the readable window.
            check(pullChanges(kind, snapshot(kind, history))) { "Health Connect checkpoint expired twice." }
        }
    }

    private suspend fun snapshot(kind: WatchKind, history: Boolean): WatchCheckpoint {
        // Get the token first so changes that arrive during paging are read afterwards.
        val checkpoint = WatchCheckpoint(feed.newToken(kind), history)
        val now = clock.instant()
        val from = if (history) Instant.EPOCH else now.minus(30, ChronoUnit.DAYS)
        val to = now.plusSeconds(60)
        val run = UUID.randomUUID().toString()
        var page: String? = null
        do {
            currentCoroutineContext().ensureActive()
            val result = feed.records(kind, from, to, page)
            currentCoroutineContext().ensureActive()
            store.snapshotPage(result.entries, run)
            check(result.nextPage == null || result.nextPage != page) { "Repeated Health Connect record page." }
            page = result.nextPage
        } while (page != null)
        store.finishSnapshot(kind, run, from.toEpochMilli(), to.toEpochMilli(), checkpoint)
        return checkpoint
    }

    private suspend fun pullChanges(kind: WatchKind, checkpoint: WatchCheckpoint): Boolean {
        var token = checkpoint.token
        do {
            currentCoroutineContext().ensureActive()
            val page = feed.changes(kind, token)
            if (page.expired) return false
            check(!page.hasMore || page.next != token) { "Repeated Health Connect changes page." }
            currentCoroutineContext().ensureActive()
            store.changePage(kind, page.changes, checkpoint.copy(token = page.next))
            token = page.next
        } while (page.hasMore)
        return true
    }
}

internal suspend fun clearWatchHistory(store: WatchStore) = withContext(Dispatchers.IO) {
    watchSyncMutex.withLock { store.clear() }
}

