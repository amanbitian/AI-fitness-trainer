package com.fitnesstrainer.app

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.math.roundToInt

private object OfflineFoodCatalog {
    private val lock = Mutex()
    private var cached: FoodCatalog? = null

    suspend fun load(context: Context): FoodCatalog = withContext(Dispatchers.IO) {
        lock.withLock {
            cached ?: FoodCatalog.parse(context.assets.open("food_catalog.tsv").reader()).also { cached = it }
        }
    }
}

@Composable
internal fun FoodDiary(store: WorkoutStore) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val model = remember(context) { FoodPhotoModel(context) }
    DisposableEffect(model) { onDispose { model.close() } }
    val catalogResult by produceState<Result<FoodCatalog>?>(null, context) {
        value = try {
            Result.success(OfflineFoodCatalog.load(context))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
    val catalog = catalogResult?.getOrNull()
    var dateKey by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    val date = LocalDate.parse(dateKey)
    var revision by remember { mutableIntStateOf(0) }
    val entries by key(dateKey) {
        produceState(emptyList<Meal>(), store, revision) {
            value = withContext(Dispatchers.IO) { store.meals(dateKey) }
        }
    }
    val totals = remember(entries) {
        entries.fold(Nutrients(0.0, 0.0, 0.0, 0.0)) { sum, entry -> sum + entry.totals }
    }
    var photo by remember { mutableStateOf<Bitmap?>(null) }
    var platePhoto by remember { mutableStateOf<Bitmap?>(null) }
    var loading by remember { mutableStateOf(false) }
    var areaOpen by remember { mutableStateOf(false) }
    var packagedOpen by rememberSaveable { mutableStateOf(false) }
    var matches by remember { mutableStateOf<PhotoFoods?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    var running by remember { mutableStateOf(false) }
    var selectedId by rememberSaveable { mutableStateOf<Int?>(null) }
    val selected = selectedId?.let { catalog?.byId(it) }
    var portion by rememberSaveable { mutableStateOf(PortionSize.REGULAR.name) }
    var customGrams by rememberSaveable { mutableStateOf<Double?>(null) }
    var pickerOpen by rememberSaveable { mutableStateOf(false) }
    var customOpen by rememberSaveable { mutableStateOf(false) }
    var gramsOpen by rememberSaveable { mutableStateOf(false) }
    var delete by remember { mutableStateOf<Meal?>(null) }

    fun select(food: CatalogFood) {
        selectedId = food.id
        portion = PortionSize.REGULAR.name
        customGrams = null
        pickerOpen = false
        status = null
    }

    fun log(name: String, grams: Double, nutrients: Nutrients) {
        store.addMeal(dateKey, name, grams, nutrients)
        revision++
        selectedId = null
        photo = null
        matches = null
        status = "Added to your diary."
    }

    fun scan(load: () -> Bitmap) {
        val loadedCatalog = catalog ?: return
        if (running) return
        matches = null
        status = null
        photo = null
        selectedId = null
        running = true
        scope.launch {
            try {
                val bitmap = withContext(Dispatchers.IO) { load() }
                photo = bitmap
                val result = withContext(Dispatchers.Default) {
                    loadedCatalog.forPhoto(model.classify(bitmap))
                }
                matches = result
                result.primary?.let(::select)
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                Log.w("FitnessFood", "Could not scan image", exception)
                status = "Couldn't scan that photo. Try another or search foods."
            } catch (exception: LinkageError) {
                Log.w("FitnessFood", "Image classifier unavailable", exception)
                status = "Photo recognition is unavailable on this device. You can still search foods."
            } finally {
                running = false
            }
        }
    }

    val images = rememberFoodImageActions(
        onPhoto = { bitmap ->
            platePhoto = bitmap
            scan { bitmap }
        },
        onError = { status = it },
        onLoading = { loading = it }
    )
    val busy = running || loading

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("Food diary", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
        if (selected != null) {
            val size = PortionSize.valueOf(portion)
            val grams = customGrams ?: size.grams(selected.grams)
            val estimate = selected.nutrients.forGrams(grams)
            EstimateCard(
                food = selected,
                photo = photo,
                estimate = estimate,
                grams = grams,
                size = size.takeIf { customGrams == null },
                onSize = { portion = it.name; customGrams = null },
                editWeight = { gramsOpen = true },
                changeFood = { pickerOpen = true },
                save = { log(selected.name, grams, estimate) }
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(enabled = !busy, onClick = images.choose) { Text("Choose another photo") }
                TextButton(enabled = !busy, onClick = images.take) { Text("Take photo") }
            }
        } else {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primary.copy(alpha = .08f))
            ) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Add food from a photo", style = MaterialTheme.typography.titleLarge)
                    Text("Get a calorie and macro estimate from a food photo.")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = images.choose, enabled = catalog != null && !busy) { Text("Choose photo") }
                        OutlinedButton(onClick = images.take, enabled = catalog != null && !busy) { Text("Take photo") }
                    }
                    if (busy) {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        Text("Analyzing photo on this phone…")
                    }
                    if (catalogResult?.isFailure == true) {
                        Text("The local food catalog couldn't load. You can enter nutrition manually.")
                    }
                }
            }
            if (!busy) {
                matches?.let { result ->
                    if (result.options.isNotEmpty()) {
                        Text("Which food is this?", style = MaterialTheme.typography.titleMedium)
                        result.options.take(3).forEach { food ->
                            OutlinedButton(onClick = { select(food) }, modifier = Modifier.fillMaxWidth()) { Text(food.name) }
                        }
                    } else {
                        Text("No reliable nutrition match. Search for the food or try a clearer photo.")
                    }
                }
                TextButton(onClick = { pickerOpen = true }) { Text("Search or add manually") }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(enabled = !busy, onClick = { packagedOpen = true }) { Text("Scan package") }
            if (platePhoto != null) TextButton(enabled = !busy, onClick = { areaOpen = true }) { Text("Pick food in photo") }
        }
        status?.let { Text(it, color = MaterialTheme.colorScheme.primary) }

        HorizontalDivider()
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { dateKey = date.minusDays(1).toString() }) { Text("Previous") }
            Text(
                if (date == LocalDate.now()) "Today" else date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)),
                style = MaterialTheme.typography.titleMedium
            )
            TextButton(onClick = { dateKey = date.plusDays(1).toString() }, enabled = date < LocalDate.now()) { Text("Next") }
        }
        Text(totals.kcal.roundToInt().toString() + " kcal logged", style = MaterialTheme.typography.headlineSmall)
        Macros(totals)
        if (entries.isEmpty()) Text("No food logged for this date.")
        entries.forEach { entry ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(entry.name, style = MaterialTheme.typography.titleMedium)
                    Text(gramText(entry.grams) + " g · " + entry.totals.kcal.roundToInt() + " kcal")
                    Text("Protein " + decimal(entry.totals.protein) + " g · Carbs " + decimal(entry.totals.carbs) + " g · Fat " + decimal(entry.totals.fat) + " g")
                    TextButton(onClick = { delete = entry }) { Text("Remove") }
                }
            }
        }
    }

    if (packagedOpen) PackagedFoodDialog(close = { packagedOpen = false }, log = { name, grams, nutrients ->
        log(name, grams, nutrients)
        packagedOpen = false
    })
    if (areaOpen) platePhoto?.let { bitmap ->
        PhotoAreaPicker(bitmap, close = { areaOpen = false }, scan = { rect ->
            areaOpen = false
            scan { cropFoodArea(bitmap, rect) }
        })
    }

    if (pickerOpen) FoodPicker(
        catalog = catalog,
        suggestions = matches?.options.orEmpty(),
        initialQuery = matches?.label.orEmpty().takeIf { matches?.options.isNullOrEmpty() }.orEmpty(),
        select = ::select,
        manual = { pickerOpen = false; customOpen = true },
        close = { pickerOpen = false }
    )

    if (customOpen) CustomFoodDialog(
        initialName = selected?.name ?: matches?.label.orEmpty(),
        close = { customOpen = false },
        save = { name, grams, nutrients -> log(name, grams, nutrients); customOpen = false }
    )

    if (gramsOpen && selected != null) {
        val grams = customGrams ?: PortionSize.valueOf(portion).grams(selected.grams)
        GramsDialog(grams, close = { gramsOpen = false }, apply = { customGrams = it; gramsOpen = false })
    }

    delete?.let { entry ->
        AlertDialog(
            onDismissRequest = { delete = null },
            title = { Text("Remove " + entry.name + "?") },
            confirmButton = { TextButton(onClick = { store.deleteMeal(entry.id); revision++; delete = null }) { Text("Remove food") } },
            dismissButton = { TextButton(onClick = { delete = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun EstimateCard(
    food: CatalogFood,
    photo: Bitmap?,
    estimate: Nutrients,
    grams: Double,
    size: PortionSize?,
    onSize: (PortionSize) -> Unit,
    editWeight: () -> Unit,
    changeFood: () -> Unit,
    save: () -> Unit
) {
    val image = remember(photo) { photo?.asImageBitmap() }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                image?.let {
                    Image(it, "Selected food photo", Modifier.size(64.dp).clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Crop)
                }
                Column(Modifier.weight(1f)) {
                    Text("Nutrition estimate", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                    Text(food.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                }
            }
            Text(estimate.kcal.roundToInt().toString() + " kcal", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
            Macros(estimate)
            HorizontalDivider()
            val description = when {
                size == null -> "Your portion"
                size != PortionSize.REGULAR -> size.label + " portion estimate"
                food.portion.isBlank() -> "Reference portion"
                else -> "Assumed serving · " + food.portion
            }
            Text(description + " · " + gramText(grams) + " g", style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PortionSize.entries.forEach { option ->
                    FilterChip(selected = option == size, onClick = { onSize(option) }, label = { Text(option.label) })
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = editWeight) { Text("Edit grams") }
                TextButton(onClick = changeFood) { Text("Change food") }
            }
            Button(onClick = save, modifier = Modifier.fillMaxWidth()) { Text("Log food") }
        }
    }
}

@Composable
private fun Macros(nutrients: Nutrients) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("Protein" to nutrients.protein, "Carbs" to nutrients.carbs, "Fat" to nutrients.fat).forEach { (label, value) ->
            Column(Modifier.weight(1f)) {
                Text(decimal(value) + " g", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun FoodPicker(
    catalog: FoodCatalog?,
    suggestions: List<CatalogFood>,
    initialQuery: String,
    select: (CatalogFood) -> Unit,
    manual: () -> Unit,
    close: () -> Unit
) {
    var query by rememberSaveable { mutableStateOf(initialQuery) }
    val results by key(query, catalog, suggestions) {
        produceState<List<CatalogFood>?>(if (query.isBlank()) suggestions else null) {
            if (query.isNotBlank()) {
                delay(120)
                value = withContext(Dispatchers.Default) { catalog?.search(query).orEmpty() }
            }
        }
    }
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Find your food") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (catalog != null) {
                    OutlinedTextField(
                        query, { query = it.take(100) }, singleLine = true, label = { Text("Search foods") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (results?.isEmpty() == true && query.isNotBlank()) Text("No catalog results.")
                    results.orEmpty().forEach { food ->
                        OutlinedButton(onClick = { select(food) }, modifier = Modifier.fillMaxWidth()) { Text(food.name) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = manual) { Text("Enter nutrition manually") } },
        dismissButton = { TextButton(onClick = close) { Text("Cancel") } }
    )
}

@Composable
private fun GramsDialog(currentGrams: Double, close: () -> Unit, apply: (Double) -> Unit) {
    var value by rememberSaveable { mutableStateOf(gramText(currentGrams)) }
    val grams = validNumber(value, 10000.0)?.takeIf { it > 0 }
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Adjust portion") },
        text = { NutritionField("Portion in grams", value, { value = it }, Modifier.fillMaxWidth()) },
        confirmButton = { TextButton(enabled = grams != null, onClick = { grams?.let(apply) }) { Text("Apply") } },
        dismissButton = { TextButton(onClick = close) { Text("Cancel") } }
    )
}

@Composable
private fun CustomFoodDialog(initialName: String, close: () -> Unit, save: (String, Double, Nutrients) -> Unit) {
    var name by rememberSaveable { mutableStateOf(initialName) }
    var grams by rememberSaveable { mutableStateOf("") }
    var kcal by rememberSaveable { mutableStateOf("") }
    var protein by rememberSaveable { mutableStateOf("") }
    var carbs by rememberSaveable { mutableStateOf("") }
    var fat by rememberSaveable { mutableStateOf("") }
    val amount = validNumber(grams, 10000.0)?.takeIf { it > 0 }
    val values = listOf(kcal, protein, carbs, fat).map { validNumber(it, 100000.0) }
    val totals = if (values.all { it != null }) {
        val (energy, p, c, f) = values.filterNotNull()
        Nutrients(energy, p, c, f)
    } else null
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Enter a food") },
        text = {
            Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Enter nutrition for the portion you ate.")
                OutlinedTextField(name, { name = it.take(100) }, singleLine = true, label = { Text("Food name") }, modifier = Modifier.fillMaxWidth())
                NutritionField("Portion in grams", grams, { grams = it }, Modifier.fillMaxWidth())
                NutritionField("Calories (kcal)", kcal, { kcal = it }, Modifier.fillMaxWidth())
                NutritionField("Protein (g)", protein, { protein = it }, Modifier.fillMaxWidth())
                NutritionField("Carbs (g)", carbs, { carbs = it }, Modifier.fillMaxWidth())
                NutritionField("Fat (g)", fat, { fat = it }, Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank() && amount != null && totals != null,
                onClick = { if (amount != null && totals != null) save(name.trim(), amount, totals) }
            ) { Text("Log food") }
        },
        dismissButton = { TextButton(onClick = close) { Text("Cancel") } }
    )
}

private fun validNumber(text: String, maximum: Double) =
    text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it in 0.0..maximum }

private fun decimal(value: Double) = String.format(Locale.getDefault(), "%.1f", value)
private fun gramText(value: Double) = if (value % 1.0 == 0.0) value.roundToInt().toString() else decimal(value)

@Composable
private fun NutritionField(label: String, value: String, update: (String) -> Unit, modifier: Modifier = Modifier) {
    OutlinedTextField(
        value, { if (it.length <= 10) update(it) }, modifier = modifier, singleLine = true,
        label = { Text(label) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
    )
}


