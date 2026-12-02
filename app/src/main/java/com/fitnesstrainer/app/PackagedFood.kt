package com.fitnesstrainer.app

import android.content.Context
import org.json.JSONObject
import java.util.Locale

internal fun canonicalBarcode(input: String): String? {
    val raw = input.trim()
    if (raw.length !in setOf(8, 12, 13, 14) || raw.any { it !in '0'..'9' }) return null
    val checksum = raw.reversed().withIndex().sumOf { (index, digit) ->
        digit.digitToInt() * if (index % 2 == 0) 1 else 3
    }
    return raw.padStart(14, '0').takeIf { checksum % 10 == 0 }
}

internal data class PackagedFood(
    val name: String,
    val portion: Double,
    val per100Grams: Nutrients,
    val source: String,
    val sourceId: Int? = null
)

internal class PackagedFoodCatalog(context: Context) {
    private val app = context.applicationContext
    private val saved = app.getSharedPreferences("packaged_foods", Context.MODE_PRIVATE)
    private val starter by lazy {
        app.assets.open("barcode_catalog.tsv").bufferedReader(Charsets.UTF_8).useLines { lines ->
            lines.drop(1).associate { line ->
                val columns = line.split('\t')
                val (code, name, brand, market, portion) = columns
                val display = name.lowercase(Locale.ROOT).replaceFirstChar { it.titlecase(Locale.ROOT) }
                val label = listOfNotNull(brand.takeIf { it.isNotBlank() }, "USDA", market.takeIf { it.isNotBlank() })
                    .joinToString(" · ")
                code to PackagedFood(
                    display, portion.toDouble(),
                    Nutrients(columns[5].toDouble(), columns[6].toDouble(), columns[7].toDouble(), columns[8].toDouble()),
                    label, columns[9].toInt()
                )
            }
        }
    }

    fun find(code: String): PackagedFood? {
        val key = canonicalBarcode(code) ?: return null
        val userFood = saved.getString(key, null)?.let { value ->
            runCatching {
                val data = JSONObject(value)
                PackagedFood(
                    data.getString("name"), data.getDouble("portion"), Nutrients(
                        data.getDouble("kcal"), data.getDouble("protein"), data.getDouble("carbs"), data.getDouble("fat")
                    ), "Saved on this device"
                )
            }.getOrNull()
        }
        return userFood ?: starter[key]
    }

    fun save(code: String, pack: PackagedFood) {
        val key = canonicalBarcode(code) ?: return
        val data = JSONObject().apply {
            put("name", pack.name)
            put("portion", pack.portion)
            put("kcal", pack.per100Grams.kcal)
            put("protein", pack.per100Grams.protein)
            put("carbs", pack.per100Grams.carbs)
            put("fat", pack.per100Grams.fat)
        }
        saved.edit().putString(key, data.toString()).apply()
    }
}

internal data class ParsedNutrition(
    val referenceGrams: Double?,
    val kcal: Double?,
    val protein: Double?,
    val carbs: Double?,
    val fat: Double?
) {
    val hasValues get() = listOf(kcal, protein, carbs, fat).any { it != null }
}

private val per100Grams = Regex("""(?:\bper\s+|/\s*)100\s*(?:g|grams?)\b""")
private val servingMass = Regex("""(?:serving size\b|\bper serving\b)[^\d\n]{0,35}(\d+(?:[.,]\d+)?)\s*(?:g|grams?)\b""")
private val servingBasis = Regex("""\bper\s+serving\b""")
private val fluidBasis = Regex("""\b(?:per\s+|/\s*)100\s*m[lℓ]\b|serving size[^\n]{0,26}\d\s*m[lℓ]\b""")
private val numericLabelToken = Regex("""-?\d+(?:[.,]\d+)?\s*(?:kcal|kj|grams?\b|g\b|%)?""")

internal fun parseNutritionLabel(text: String): ParsedNutrition {
    val normalized = text.lowercase(Locale.ROOT).replace('\u00a0', ' ')
    val lines = normalized.lineSequence().map(String::trim).filter(String::isNotEmpty).toList()
    val per100 = per100Grams.containsMatchIn(normalized)
    val twoColumns = per100 && servingBasis.containsMatchIn(normalized)
    val per100Column = lines.firstNotNullOfOrNull { line ->
        val per100At = per100Grams.find(line)?.range?.first
        val servingAt = servingBasis.find(line)?.range?.first
        if (per100At == null || servingAt == null) null else if (per100At < servingAt) 0 else 1
    }
    val basis = when {
        twoColumns && per100Column == null || fluidBasis.containsMatchIn(normalized) -> null
        per100 -> 100.0
        else -> servingMass.findAll(normalized).mapNotNull { it.groupValues[1].labelNumber() }.distinct().singleOrNull()
    }
    if ((twoColumns && per100Column == null) || fluidBasis.containsMatchIn(normalized)) {
        return ParsedNutrition(null, null, null, null, null)
    }

    fun nutrient(label: Regex, energy: Boolean = false): Double? =
        lines.asSequence().mapNotNull { line ->
            val match = label.find(line) ?: return@mapNotNull null
            val rest = line.substring(match.range.last + 1).trim()
            if (rest.startsWith("less than") || rest.startsWith("<")) return@mapNotNull null
            val tokens = numericLabelToken.findAll(rest).map { it.value.trim() }.filterNot { it.endsWith('%') }.toList()
            val withKcal = tokens.filter { it.endsWith("kcal") }
            val explicitKj = tokens.filter { it.endsWith("kj") }
            val chosen = if (energy && withKcal.isNotEmpty()) withKcal else tokens
            val token = if (per100Column == null) chosen.singleOrNull()
                else chosen.takeIf { it.size == 2 }?.get(per100Column)
            if (token == null) return@mapNotNull null
            if (energy && (token.endsWith("kj") || (explicitKj.isNotEmpty() && withKcal.isEmpty()))) return@mapNotNull null
            if (energy && !line.startsWith("calories") && "kcal" !in line) return@mapNotNull null
            if (!energy && !token.endsWith("g") && !token.endsWith("gram") && !token.endsWith("grams") &&
                !Regex("""\(\s*g\s*\)""").containsMatchIn(line)) return@mapNotNull null
            val number = token.takeWhile { it in "-0123456789.," }
            if (Regex("""\d,\d{3}$""").containsMatchIn(number)) return@mapNotNull null
            number.labelNumber()
        }.distinct().toList().singleOrNull()

    return ParsedNutrition(
        basis?.takeIf { it > 0 },
        nutrient(Regex("""^(?:energy|calories)\b"""), energy = true),
        nutrient(Regex("""^protein\b""")),
        nutrient(Regex("""^(?:total\s+)?carbohydrates?\b""")),
        nutrient(Regex("""^(?:total\s+)?fat\b"""))
    )
}

private fun String.labelNumber(): Double? = replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0 }
