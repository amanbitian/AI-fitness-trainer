package com.fitnesstrainer.app

import org.junit.Assert.*
import org.junit.Test

class PackagedFoodTest {
    @Test fun normalizesUpcAndEanToTheSameValidatedKey() {
        assertEquals("00016000275287", canonicalBarcode("016000275287"))
        assertEquals("00016000275287", canonicalBarcode("0016000275287"))
        assertNull(canonicalBarcode("016000275288"))
        assertNull(canonicalBarcode("01600x275287"))
    }

    @Test fun readsOneMassBasedColumnAndIgnoresDailyValuesAndFatSubtypes() {
        val result = parseNutritionLabel("""
            Nutrition information per 100 g
            Energy 1569 kJ / 375 kcal
            Carbohydrates (g) 62.5
            Protein 12 g 24%
            Total Fat 8 g 10%
            Saturated Fat 2 g
        """.trimIndent())
        assertEquals(ParsedNutrition(100.0, 375.0, 12.0, 62.5, 8.0), result)
    }

    @Test fun readsServingGramsAndLeavesAmbiguousOrIncompatibleFieldsEmpty() {
        val result = parseNutritionLabel("""
            Serving size: 30 g
            Calories 120
            Total carbohydrate 17 g
            Protein 20 mg
            Total fat 5 g 10 g
        """.trimIndent())
        assertEquals(ParsedNutrition(30.0, 120.0, null, 17.0, null), result)
        assertFalse(parseNutritionLabel("Per 100 ml\nCalories 100\nFat 5 g").hasValues)
        assertFalse(parseNutritionLabel("Per 100 g\nPer serving\nEnergy 400 kcal 200 kcal").hasValues)
        assertNull(parseNutritionLabel("Calories 1,000").kcal)
    }

    @Test fun selectsThePerHundredColumnOnlyWhenHeaderOrderIsClear() {
        assertEquals(ParsedNutrition(100.0, 400.0, 7.0, 63.0, 13.0), parseNutritionLabel("""
            Per serving | Per 100 g
            Energy (kcal) 120 400
            Protein (g) 2.1 7
            Carbohydrates (g) 18.9 63
            Total fat (g) 3.9 13
        """.trimIndent()))
    }
}
