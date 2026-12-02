package com.fitnesstrainer.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.SystemClock
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class FoodVisionDeviceTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun readsAnEanImageAndFindsTheBundledProduct() = runBlocking {
        val lookup = "00016000119413"
        val image = eanBitmap("0016000119413")
        try {
            assertEquals(listOf(lookup), readBarcodes(image))
            val product = PackagedFoodCatalog(context).find(lookup)
            assertNotNull(product)
            assertEquals(19.0, product!!.portion, .001)
            assertEquals(69.92, product.per100Grams.forGrams(product.portion).kcal, .001)
        } finally {
            image.recycle()
        }
    }

    @Test fun readsNutritionPanelWithBundledOcr() = runBlocking {
        val image = Bitmap.createBitmap(1000, 720, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(image)
            canvas.drawColor(Color.WHITE)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 64f }
            listOf("Per 100 g", "Energy 375 kcal", "Protein 12 g", "Carbohydrates 62.5 g", "Total fat 8 g")
                .forEachIndexed { index, text -> canvas.drawText(text, 48f, 96f + index * 110f, paint) }
            assertEquals(ParsedNutrition(100.0, 375.0, 12.0, 62.5, 8.0), parseNutritionLabel(readPackageText(image)))
        } finally {
            image.recycle()
        }
    }

    @Test fun keepsFoodClassificationConsistentAcrossWarmScans(): Unit = runBlocking {
        val image = Bitmap.createBitmap(640, 480, Bitmap.Config.ARGB_8888)
        image.eraseColor(0xfffcce5d.toInt())
        try {
            FoodPhotoModel(context).use { model ->
                val started = SystemClock.elapsedRealtime()
                val initial = model.classify(image)
                val cold = SystemClock.elapsedRealtime() - started
                val warm = List(5) {
                    val before = SystemClock.elapsedRealtime()
                    assertEquals(initial, model.classify(image))
                    SystemClock.elapsedRealtime() - before
                }
                Log.i("FitnessFoodBench", "classifier cold_ms=$cold warm_ms=$warm")
            }
        } finally {
            image.recycle()
        }
    }

    private fun eanBitmap(code: String): Bitmap {
        val left = listOf("0001101", "0011001", "0010011", "0111101", "0100011",
            "0110001", "0101111", "0111011", "0110111", "0001011")
        check(code.length == 13 && code.startsWith('0'))
        val encoded = buildString {
            append("101")
            code.substring(1, 7).forEach { append(left[it.digitToInt()]) }
            append("01010")
            code.substring(7).forEach { digit ->
                left[digit.digitToInt()].forEach { append(if (it == '0') '1' else '0') }
            }
            append("101")
        }
        val image = Bitmap.createBitmap(900, 300, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(image)
        canvas.drawColor(Color.WHITE)
        val paint = Paint().apply { color = Color.BLACK }
        encoded.forEachIndexed { index, bar ->
            if (bar == '1') {
                val x = 70f + 8f * index
                canvas.drawRect(x, 30f, x + 8f, 270f, paint)
            }
        }
        return image
    }
}
