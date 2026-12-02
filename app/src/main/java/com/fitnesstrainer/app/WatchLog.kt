package com.fitnesstrainer.app

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.HealthConnectFeatures
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private const val healthProvider = "com.google.android.apps.healthdata"
private const val watchPageSize = 20

@Composable
internal fun WatchLog(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val store = remember(context.applicationContext) { WatchStore.local(context) }
    var sdkStatus by remember { mutableIntStateOf(HealthConnectClient.SDK_UNAVAILABLE) }
    var client by remember { mutableStateOf<HealthConnectClient?>(null) }
    var granted by remember { mutableStateOf(emptySet<String>()) }
    var historyAvailable by remember { mutableStateOf(false) }
    var includeOlder by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var categories by remember { mutableStateOf(emptyList<WatchCategory>()) }
    var lastSync by remember { mutableStateOf<Long?>(null) }
    var selectedName by rememberSaveable { mutableStateOf<String?>(null) }
    val kind = selectedName?.let(WatchKind::valueOf)
    var page by rememberSaveable(selectedName) { mutableIntStateOf(0) }
    var rows by remember { mutableStateOf(emptyList<WatchRow>()) }
    var details by remember { mutableStateOf<Pair<WatchRow, JSONObject>?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    var storeRevision by remember { mutableIntStateOf(0) }
    var settingsRevision by remember { mutableIntStateOf(0) }
    BackHandler(enabled = kind != null) {
        selectedName = null
        rows = emptyList()
    }

    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) settingsRevision++
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(settingsRevision) {
        val state = withContext(Dispatchers.IO) {
            try {
                val availability = HealthConnectClient.getSdkStatus(context, healthProvider)
                val connection = if (availability == HealthConnectClient.SDK_AVAILABLE) {
                    HealthConnectClient.getOrCreate(context, healthProvider)
                } else null
                val permissions = connection?.permissionController?.getGrantedPermissions().orEmpty()
                val history = connection?.features?.getFeatureStatus(HealthConnectFeatures.FEATURE_READ_HEALTH_DATA_HISTORY) ==
                    HealthConnectFeatures.FEATURE_STATUS_AVAILABLE
                WatchConnection(availability, connection, permissions, history)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                WatchConnection(HealthConnectClient.SDK_UNAVAILABLE, null, emptySet(), false)
            }
        }
        client = state.client
        granted = state.permissions
        sdkStatus = state.status
        historyAvailable = state.history
    }

    LaunchedEffect(storeRevision) {
        val local = withContext(Dispatchers.IO) { store.categories() to store.lastSync() }
        categories = local.first
        lastSync = local.second
    }

    LaunchedEffect(kind, page, storeRevision) {
        rows = if (kind == null) emptyList() else withContext(Dispatchers.IO) { store.rows(kind, page * watchPageSize, watchPageSize) }
    }

    fun importRecords() {
        val connection = client ?: return
        if (busy) return
        busy = true
        status = null
        scope.launch {
            try {
                val nowGranted = connection.permissionController.getGrantedPermissions()
                granted = nowGranted
                val kinds = WatchKind.entries.filter { it.permission in nowGranted }
                if (kinds.isEmpty()) {
                    status = "Allow at least one data type to import from Samsung Health."
                    return@launch
                }
                val history = HealthPermission.PERMISSION_READ_HEALTH_DATA_HISTORY in nowGranted
                val result = WatchImporter(store, SamsungHealthFeed(connection)).sync(kinds, history)
                val imported = withContext(Dispatchers.IO) { store.categories().sumOf { it.count } }
                status = when {
                    result.succeeded == 0 -> "Couldn't sync. Check Health Connect permissions and try again."
                    result.failed.isNotEmpty() -> "Synced available data. Try again for " + result.failed.joinToString { it.label } + "."
                    imported == 0 -> "No Samsung Health records were shared yet. Allow Samsung Health to write the data and open it to sync your watch."
                    else -> "Sync complete. " + imported.toString() + " records stored on this phone."
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                status = "Couldn't sync. Open Health Connect to check access and try again."
            } finally {
                busy = false
                storeRevision++
            }
        }
    }

    val permissionRequest = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) { allowed ->
        granted = allowed
        if (allowed.any { permission -> WatchKind.entries.any { it.permission == permission } }) importRecords()
        else status = "Choose the data types you want to import in Health Connect."
    }
    fun requestAccess() {
        val request = WatchKind.entries.map { it.permission }.toMutableSet()
        if (includeOlder && historyAvailable) request += HealthPermission.PERMISSION_READ_HEALTH_DATA_HISTORY
        try {
            permissionRequest.launch(request)
        } catch (_: ActivityNotFoundException) {
            status = "Open or update Health Connect, then try connecting again."
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TextButton(onClick = {
            if (kind != null) {
                selectedName = null
                rows = emptyList()
            } else onBack()
        }) { Text(if (kind != null) "← Watch data" else "← Progress") }
        Text(kind?.label ?: "Watch data", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
        if (kind == null) {
            Text("Import the records Samsung Health shares through Health Connect. Your copy stays on this phone.")
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Samsung Health connection", style = MaterialTheme.typography.titleMedium)
                    Text("On your phone, open Samsung Health → Settings → Health Connect. Allow Samsung Health to write the data you want here.")
                    if (sdkStatus == HealthConnectClient.SDK_AVAILABLE && client != null) {
                        val canRead = WatchKind.entries.any { it.permission in granted }
                        val hasHistory = HealthPermission.PERMISSION_READ_HEALTH_DATA_HISTORY in granted
                        if (historyAvailable && !hasHistory) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = includeOlder, onCheckedChange = { includeOlder = it }, enabled = !busy)
                                Text("Request history older than 30 days")
                            }
                        }
                        Button(
                            enabled = !busy,
                            onClick = { if (canRead && (!includeOlder || hasHistory)) importRecords() else requestAccess() },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(if (canRead && (!includeOlder || hasHistory)) "Sync now" else "Connect Samsung Health") }
                        if (canRead) {
                            TextButton(onClick = ::requestAccess, enabled = !busy) { Text("Choose data to import") }
                        }
                        TextButton(onClick = {
                            if (!openHealthSettings(context)) status = "Find Health Connect in your Android settings."
                        }, enabled = !busy) { Text("Health Connect settings") }
                    } else if (sdkStatus == HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED) {
                        Text("Install or update Health Connect to import watch data.")
                        OutlinedButton(onClick = {
                            val opened = runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$healthProvider")))
                            }.isSuccess
                            if (!opened) status = "Search for Health Connect in Google Play, then return here."
                        }) { Text("Open Google Play") }
                    } else {
                        Text("Health Connect is currently unavailable on this device.")
                    }
                    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                    lastSync?.let { Text("Last sync · " + watchDate(it), style = MaterialTheme.typography.bodySmall) }
                    status?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
                }
            }
            Text("Saved records", style = MaterialTheme.typography.titleLarge)
            if (categories.isEmpty()) Text("Your imported records will appear here.")
            categories.forEach { category ->
                Card(onClick = {
                    rows = emptyList()
                    selectedName = category.kind.name
                }, modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(category.kind.label, modifier = Modifier.weight(1f))
                        Text("%,d".format(category.count))
                    }
                }
            }
            if (categories.isNotEmpty()) {
                TextButton(onClick = { confirmClear = true }, enabled = !busy) { Text("Clear local watch data") }
            }
        } else {
            if (rows.isEmpty()) Text("No records on this page.")
            rows.forEach { row ->
                Card(onClick = {
                    scope.launch {
                        val payload = withContext(Dispatchers.IO) { store.details(row)?.let(::JSONObject) }
                        if (payload != null) details = row to payload
                    }
                }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(row.title, fontWeight = FontWeight.SemiBold)
                        Text(row.summary)
                        Text(watchDate(row.startMillis, row.startOffsetSeconds) + " · " + row.source, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            val count = categories.firstOrNull { it.kind == kind }?.count ?: 0
            if (count > watchPageSize) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = { page-- }, enabled = page > 0) { Text("Newer") }
                TextButton(onClick = { page++ }, enabled = (page + 1) * watchPageSize < count) { Text("Older") }
            }
        }
    }

    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false },
        title = { Text("Clear local watch data?") },
        text = {
            Text("This deletes the imported copy from " + stringResource(R.string.app_name) +
                ". Samsung Health and Health Connect keep their records.")
        },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } },
        confirmButton = {
            TextButton(onClick = {
                confirmClear = false
                busy = true
                scope.launch {
                    try {
                        clearWatchHistory(store)
                        status = "Local watch data cleared."
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        status = "Couldn't clear local watch data. Try again."
                    } finally {
                        busy = false
                        storeRevision++
                    }
                }
            }) { Text("Clear watch data") }
        }
    )

    details?.let { (row, payload) -> WatchEntryDialog(row, payload) { details = null } }
}

private data class WatchConnection(
    val status: Int, val client: HealthConnectClient?, val permissions: Set<String>, val history: Boolean
)

private fun openHealthSettings(context: Context): Boolean = runCatching {
    context.startActivity(Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS))
}.isSuccess

private fun watchDate(millis: Long, offset: Int? = null): String {
    val zone = offset?.let(ZoneOffset::ofTotalSeconds) ?: ZoneId.systemDefault()
    return DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
        .format(Instant.ofEpochMilli(millis).atZone(zone))
}

@Composable
private fun WatchEntryDialog(row: WatchRow, payload: JSONObject, close: () -> Unit) {
    val keys = remember(payload) { payload.keys().asSequence().toList() }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(row.title) },
        text = {
            LazyColumn(Modifier.heightIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item { Text(row.summary, fontWeight = FontWeight.SemiBold) }
                item { Text(watchDate(row.startMillis, row.startOffsetSeconds) + " · " + row.source) }
                keys.forEach { key ->
                    val value = payload.opt(key)
                    if (value is JSONArray) {
                        if (value.length() > 0) {
                            item { Text(key, fontWeight = FontWeight.SemiBold) }
                            items(value.length()) { index ->
                                val sample = value.optJSONObject(index)
                                if (sample != null) Text(sampleText(sample, row.startOffsetSeconds))
                            }
                        }
                    } else if (value != null && value != JSONObject.NULL) {
                        item { Text("$key · $value") }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = close) { Text("Close") } }
    )
}

private fun sampleText(sample: JSONObject, offset: Int?): String = sample.keys().asSequence().mapNotNull { key ->
    val value = sample.opt(key)
    if (value == null || value == JSONObject.NULL) return@mapNotNull null
    val shown = if (key in listOf("Start", "End", "Time")) {
        runCatching { watchDate(Instant.parse(value.toString()).toEpochMilli(), offset) }.getOrElse { value.toString() }
    } else value.toString()
    "$key: $shown"
}.joinToString(" · ")

class HealthPermissionsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Scaffold { padding ->
                    Column(Modifier.fillMaxSize().padding(padding).padding(22.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Text("Health data and privacy", style = MaterialTheme.typography.headlineMedium)
                        val appName = stringResource(R.string.app_name)
                        Text("$appName reads the Samsung Health data types you allow through Health Connect when you start a sync.")
                        Text("The imported copy stays in $appName’s private storage on this phone. The app does not upload it or share it with other apps.")
                        Text("Manage access in Health Connect. To remove the imported copy, open Progress → Watch data → Clear local watch data.")
                        Button(onClick = { finish() }) { Text("Back") }
                    }
                }
            }
        }
    }
}

