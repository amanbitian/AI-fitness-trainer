package com.fitnesstrainer.app

import java.io.Reader
import java.text.Normalizer
import java.util.Locale
import kotlin.math.roundToInt

internal data class Nutrients(val kcal: Double, val protein: Double, val carbs: Double, val fat: Double) {
    operator fun plus(other: Nutrients) =
        Nutrients(kcal + other.kcal, protein + other.protein, carbs + other.carbs, fat + other.fat)

    fun forGrams(grams: Double) =
        Nutrients(kcal * grams / 100, protein * grams / 100, carbs * grams / 100, fat * grams / 100)
}

internal data class Meal(val id: Long, val name: String, val grams: Double, val totals: Nutrients)

internal data class CatalogFood(
    val id: Int,
    val name: String,
    val grams: Double,
    val portion: String,
    val nutrients: Nutrients,
    val aliases: List<String> = emptyList()
)

internal data class FoodGuess(val label: String, val score: Float)
internal data class PhotoFoods(val primary: CatalogFood?, val options: List<CatalogFood>, val label: String?)

internal enum class PortionSize(val label: String, private val scale: Double) {
    SMALL("Small", .75),
    REGULAR("Regular", 1.0),
    LARGE("Large", 1.5);

    fun grams(regularGrams: Double): Double =
        if (this == REGULAR) regularGrams else (regularGrams * scale).roundToInt().toDouble()
}

internal class FoodCatalog(foods: List<CatalogFood>) {
    private data class IndexedFood(val food: CatalogFood, val terms: List<String>)

    private val indexed = foods.sortedWith(compareBy({ it.name.length }, { it.name }))
        .map { IndexedFood(it, (listOf(it.name) + it.aliases).map(::foodKey).distinct()) }
    private val byId = foods.associateBy { it.id }
    private val byTerm = indexed.flatMap { entry -> entry.terms.map { it to entry.food } }
        .groupBy({ it.first }, { it.second })

    fun byId(id: Int): CatalogFood? = byId[id]

    fun search(query: String, limit: Int = 6): List<CatalogFood> {
        val key = foodKey(query)
        if (key.isEmpty() || limit <= 0) return emptyList()
        val exact = byTerm[key].orEmpty().take(limit)
        if (exact.size == limit) return exact
        val words = key.split(' ')
        val matches = List(3) { mutableListOf<CatalogFood>() }
        for (entry in indexed) {
            val rank = entry.terms.minOf { term ->
                when {
                    term == key -> 0
                    term.startsWith("$key ") -> 1
                    words.all { word -> term.hasFoodWord(word) } -> 2
                    term.contains(key) -> 3
                    else -> 4
                }
            }
            if (rank in 1..3 && matches[rank - 1].size < limit - exact.size) {
                matches[rank - 1].add(entry.food)
            }
            if (matches[0].size == limit - exact.size) break
        }
        return (exact.asSequence() + matches.asSequence().flatten()).take(limit).toList()
    }

    fun forPhoto(guesses: List<FoodGuess>): PhotoFoods {
        val ranked = guesses.asSequence()
            .filter { it.score.isFinite() && it.score >= .12f && foodKey(it.label) !in listOf("", "background") }
            .sortedByDescending { it.score }
            .toList()
        val top = ranked.firstOrNull() ?: return PhotoFoods(null, emptyList(), null)
        fun exact(label: String) = byTerm[foodKey(label)]?.singleOrNull()
        val first = exact(top.label)
        val runnerUp = ranked.drop(1).firstOrNull { first == null || exact(it.label)?.id != first.id }
        val confident = top.score >= .30f && (runnerUp == null || top.score - runnerUp.score >= .08f)
        val related = when (foodKey(top.label)) {
            "hyderabadi biryani" -> listOf(2706538, 2706490, 2708985)
            "dal makhani" -> listOf(2707427)
            else -> emptyList()
        }
        val options = byTerm[foodKey(top.label)].orEmpty() + related.mapNotNull(::byId) +
            ranked.drop(1).flatMap { byTerm[foodKey(it.label)].orEmpty() } + search(top.label, limit = 4)
        return PhotoFoods(first.takeIf { confident }, options.distinctBy { it.id }.take(5), top.label)
    }

    companion object {
        fun parse(reader: Reader): FoodCatalog = reader.buffered().useLines { lines ->
            val foods = lines.drop(1).map { line ->
                val columns = line.split('\t')
                require(columns.size == 9) { "Invalid catalog row." }
                CatalogFood(
                    columns[0].toInt(), columns[1], columns[2].toDouble(), columns[3],
                    Nutrients(columns[4].toDouble(), columns[5].toDouble(), columns[6].toDouble(), columns[7].toDouble()),
                    columns[8].split('|').filter(String::isNotBlank)
                )
            }.toList()
            FoodCatalog(foods)
        }
    }
}

private fun String.hasFoodWord(word: String): Boolean {
    var start = indexOf(word)
    while (start >= 0) {
        val end = start + word.length
        if ((start == 0 || this[start - 1] == ' ') && (end == length || this[end] == ' ')) return true
        start = indexOf(word, start + 1)
    }
    return false
}

private val accentMarks = Regex("\\p{M}+")
private val wordBreaks = Regex("[^\\p{L}\\p{N}]+")
private fun foodKey(text: String): String =
    Normalizer.normalize(text, Normalizer.Form.NFKD).lowercase(Locale.ROOT)
        .replace(accentMarks, "").replace(wordBreaks, " ").trim()

