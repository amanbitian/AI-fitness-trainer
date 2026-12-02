package com.fitnesstrainer.app

import android.graphics.Bitmap
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal suspend fun readBarcodes(bitmap: Bitmap): List<String> {
    val options = BarcodeScannerOptions.Builder()
        .setBarcodeFormats(Barcode.FORMAT_EAN_13, Barcode.FORMAT_EAN_8, Barcode.FORMAT_UPC_A)
        .build()
    return BarcodeScanning.getClient(options).use { client ->
        client.process(InputImage.fromBitmap(bitmap, 0)).awaitResult()
            .mapNotNull { it.rawValue?.let(::canonicalBarcode) }.distinct()
    }
}

internal suspend fun readPackageText(bitmap: Bitmap): String =
    TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS).use { client ->
        client.process(InputImage.fromBitmap(bitmap, 0)).awaitResult().text
    }

private suspend fun <T> Task<T>.awaitResult(): T = suspendCancellableCoroutine { continuation ->
    addOnSuccessListener { if (continuation.isActive) continuation.resume(it) }
    addOnFailureListener { if (continuation.isActive) continuation.resumeWithException(it) }
    addOnCanceledListener { continuation.cancel() }
}

@Composable
internal fun PackagedFoodDialog(close: () -> Unit, log: (String, Double, Nutrients) -> Unit) {
    val context = LocalContext.current
    val catalog = remember(context) { PackagedFoodCatalog(context) }
    val scope = rememberCoroutineScope()
    var status by rememberSaveable { mutableStateOf<String?>(null) }
    var source by rememberSaveable { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    var processing by remember { mutableStateOf(false) }
    val busy = loading || processing
    var code by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("") }
    var reference by rememberSaveable { mutableStateOf("") }
    var amount by rememberSaveable { mutableStateOf("") }
    var energy by rememberSaveable { mutableStateOf("") }
    var protein by rememberSaveable { mutableStateOf("") }
    var carbs by rememberSaveable { mutableStateOf("") }
    var fat by rememberSaveable { mutableStateOf("") }
    var rememberBarcode by rememberSaveable { mutableStateOf(false) }
    var showReview by rememberSaveable { mutableStateOf(false) }
    val canonical = canonicalBarcode(code)

    fun fill(food: PackagedFood) {
        name = food.name
        reference = "100"
        amount = food.portion.numberText()
        energy = food.per100Grams.kcal.numberText()
        protein = food.per100Grams.protein.numberText()
        carbs = food.per100Grams.carbs.numberText()
        fat = food.per100Grams.fat.numberText()
        source = food.source
        showReview = true
        status = "Check the product and your portion before logging."
    }

    fun resetReview() {
        name = ""
        reference = ""
        amount = ""
        energy = ""
        protein = ""
        carbs = ""
        fat = ""
        source = null
        showReview = false
    }

    val images = rememberFoodImageActions(
        onLoading = { loading = it },
        onError = { status = it },
        onPhoto = { bitmap ->
            processing = true
            val referenceCode = canonical
            scope.launch {
                try {
                    val codes = readBarcodes(bitmap)
                    if (codes.size > 1) {
                        status = "More than one barcode found. Try a photo of one package."
                    } else {
                        val detected = codes.singleOrNull()
                        if (detected != null && detected != referenceCode) resetReview()
                        if (detected != null) code = detected
                        val existing = detected?.let { withContext(Dispatchers.IO) { catalog.find(it) } }
                        if (existing != null) fill(existing)
                        else {
                            val fields = withContext(Dispatchers.Default) { parseNutritionLabel(readPackageText(bitmap)) }
                            if (fields.hasValues) {
                                reference = fields.referenceGrams?.numberText().orEmpty()
                                if (amount.isBlank() || referenceCode != detected && detected != null) amount = reference
                                energy = fields.kcal?.numberText().orEmpty()
                                protein = fields.protein?.numberText().orEmpty()
                                carbs = fields.carbs?.numberText().orEmpty()
                                fat = fields.fat?.numberText().orEmpty()
                                source = "Read from your label photo"
                                showReview = true
                                status = "Check the values and reference weight against the label."
                            } else {
                                showReview = true
                                status = if (detected != null) "Barcode found. Photograph the nutrition panel or enter its values."
                                else "No clear barcode or nutrition values. Try a sharper photo or enter them below."
                            }
                        }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    status = "Couldn't read that package. Try another photo or enter the values."
                    showReview = true
                } finally {
                    processing = false
                }
            }
        }
    )

    val referenceGrams = reference.decimalValue()?.takeIf { it > 0 }
    val portion = amount.decimalValue()?.takeIf { it > 0 }
    val numbers = listOf(energy, protein, carbs, fat).map { it.decimalValue() }
    val entered = if (numbers.all { it != null } && referenceGrams != null) {
        val (k, p, c, f) = numbers.filterNotNull()
        Nutrients(k, p, c, f).takeIf { k <= referenceGrams * 10 && p + c + f <= referenceGrams * 1.10 + 1 }
    } else null
    val per100 = if (entered != null && referenceGrams != null) entered.forGrams(10000 / referenceGrams) else null
    val totals = portion?.let { per100?.forGrams(it) }

    AlertDialog(
        onDismissRequest = close,
        title = { Text("Scan package") },
        text = {
            Column(Modifier.heightIn(max = 510.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text("Take a clear photo of the barcode or nutrition panel.")
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(enabled = !busy, onClick = images.choose) { Text("Choose photo") }
                    OutlinedButton(enabled = !busy, onClick = images.take) { Text("Take photo") }
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                OutlinedTextField(
                    code, { next ->
                        val cleaned = next.filter { it in '0'..'9' }.take(14)
                        if (cleaned != code) {
                            resetReview()
                            status = null
                            rememberBarcode = false
                            code = cleaned
                        }
                    }, enabled = !busy, singleLine = true, label = { Text("Barcode number") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(enabled = !busy && canonical != null, onClick = {
                        val valid = canonical ?: return@TextButton
                        processing = true
                        scope.launch {
                            try {
                                val found = withContext(Dispatchers.IO) { catalog.find(valid) }
                                if (found != null) fill(found)
                                else {
                                    showReview = true
                                    status = "No offline product match. Photograph the nutrition panel or enter its values."
                                }
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                showReview = true
                                status = "Couldn't open the product catalog. You can still enter the label values."
                            } finally {
                                processing = false
                            }
                        }
                    }) { Text("Find product") }
                    if (!showReview) TextButton(enabled = !busy, onClick = { showReview = true }) { Text("Enter label") }
                }
                status?.let { Text(it) }
                if (showReview) {
                    source?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                    OutlinedTextField(
                        name, { name = it.take(150) }, enabled = !busy, label = { Text("Product name") },
                        singleLine = true, modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PackageNumber("Label weight (g)", reference, { reference = it }, busy, Modifier.weight(1f))
                        PackageNumber("Amount eaten (g)", amount, { amount = it }, busy, Modifier.weight(1f))
                    }
                    Text("Nutrition for the label weight", style = MaterialTheme.typography.titleSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PackageNumber("Calories (kcal)", energy, { energy = it }, busy, Modifier.weight(1f))
                        PackageNumber("Protein (g)", protein, { protein = it }, busy, Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PackageNumber("Carbs (g)", carbs, { carbs = it }, busy, Modifier.weight(1f))
                        PackageNumber("Fat (g)", fat, { fat = it }, busy, Modifier.weight(1f))
                    }
                    if (totals != null) Text("${totals.kcal.numberText()} kcal for your portion")
                    else if (referenceGrams != null && numbers.all { it != null } && entered == null) {
                        Text("Check that the calories and macros are for the label weight above.")
                    }
                    if (canonical != null) Row {
                        Checkbox(checked = rememberBarcode, onCheckedChange = { rememberBarcode = it }, enabled = !busy)
                        Text("Save barcode for future scans", modifier = Modifier.padding(top = 12.dp))
                    }
                }
            }
        },
        dismissButton = { TextButton(onClick = close) { Text("Close") } },
        confirmButton = {
            TextButton(enabled = !busy && name.isNotBlank() && totals != null, onClick = {
                if (portion != null && totals != null && per100 != null) {
                    val title = name.trim()
                    if (rememberBarcode && canonical != null) catalog.save(
                        canonical, PackagedFood(title, portion, per100, "Saved on this device")
                    )
                    log(title, portion, totals)
                }
            }) { Text("Log food") }
        }
    )
}

@Composable
private fun PackageNumber(label: String, value: String, change: (String) -> Unit, busy: Boolean, modifier: Modifier) {
    OutlinedTextField(
        value, { change(it.take(10)) }, enabled = !busy, label = { Text(label) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = modifier
    )
}

private fun Double.numberText(): String =
    java.math.BigDecimal.valueOf(this).stripTrailingZeros().toPlainString()

private fun String.decimalValue() =
    replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it in 0.0..10000.0 }
