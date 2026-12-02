package com.fitnesstrainer.app

import java.io.StringReader
import org.junit.Assert.*
import org.junit.Test

class FoodCatalogTest {
    private val burger = CatalogFood(1, "Hamburger", 145.0, "1 hamburger", Nutrients(288.0, 17.5, 20.7, 14.4))
    private val cheese = CatalogFood(2, "Cheeseburger", 165.0, "1 cheeseburger", Nutrients(296.0, 17.9, 18.7, 16.2))
    private val dal = CatalogFood(3, "Dal", 240.0, "1 cup", Nutrients(131.0, 7.0, 19.0, 3.0), listOf("Daal"))
    private val catalog = FoodCatalog(listOf(burger, cheese, dal))

    @Test fun confidentMatchImmediatelyUsesTheReferenceServing() {
        val match = catalog.forPhoto(listOf(FoodGuess("Hamburger", .72f), FoodGuess("Cheeseburger", .20f)))
        assertEquals(burger, match.primary)
        val grams = PortionSize.REGULAR.grams(match.primary!!.grams)
        val estimate = match.primary.nutrients.forGrams(grams)
        assertEquals(145.0, grams, 0.001)
        assertEquals(417.6, estimate.kcal, 0.001)
        assertEquals(25.375, estimate.protein, 0.001)
        assertEquals(30.015, estimate.carbs, 0.001)
        assertEquals(20.88, estimate.fat, 0.001)
    }

    @Test fun closeOrUnsupportedPhotoLabelsDoNotSilentlyAssignNutrition() {
        val close = catalog.forPhoto(listOf(FoodGuess("Hamburger", .46f), FoodGuess("Cheeseburger", .43f)))
        assertNull(close.primary)
        assertEquals(listOf(burger, cheese), close.options)
        val unsupported = catalog.forPhoto(listOf(FoodGuess("Unlisted dish", .76f), FoodGuess("Hamburger", .20f)))
        assertNull(unsupported.primary)
        assertEquals(listOf(burger), unsupported.options)
    }

    @Test fun searchesAliasesAndParsesAReferenceServingWithoutAnAlias() {
        assertEquals(listOf(dal), catalog.search("daal"))
        val tsv = "fdc_id\tname\tgrams\tportion\tkcal\tprotein\tcarbs\tfat\taliases\n" +
            "42\tPlain waffle\t35\t1 waffle\t291\t7.9\t34.1\t14.1\t\n"
        val parsed = FoodCatalog.parse(StringReader(tsv)).search("waffle").single()
        assertEquals(42, parsed.id)
        assertEquals(35.0, parsed.grams, 0.001)
        assertTrue(parsed.aliases.isEmpty())
    }

    @Test fun aQuickPortionChangeRecalculatesAllFourValues() {
        val small = burger.nutrients.forGrams(PortionSize.SMALL.grams(burger.grams))
        val large = burger.nutrients.forGrams(PortionSize.LARGE.grams(burger.grams))
        assertEquals(313.92, small.kcal, 0.001)
        assertEquals(627.84, large.kcal, 0.001)
        assertEquals(small.protein * 2, large.protein, 0.001)
        assertEquals(small.carbs * 2, large.carbs, 0.001)
        assertEquals(small.fat * 2, large.fat, 0.001)
    }
}
