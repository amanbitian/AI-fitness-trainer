package com.fitnesstrainer.app

import android.content.Context
import android.graphics.Bitmap
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.imageclassifier.ImageClassifier
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

internal class FoodPhotoModel(context: Context) : AutoCloseable {
    private val appContext = context.applicationContext
    private val worker = Executors.newSingleThreadExecutor()
    private val dispatcher = worker.asCoroutineDispatcher()
    private val started = AtomicBoolean(false)
    private var classifier: ImageClassifier? = null

    suspend fun classify(bitmap: Bitmap): List<FoodGuess> {
        started.set(true)
        return withContext(dispatcher) {
            val client = classifier ?: createClassifier().also { classifier = it }
            // MPImage owns the copy. Compose can keep displaying the original.
            BitmapImageBuilder(bitmap.copy(Bitmap.Config.ARGB_8888, false)).build().use { input ->
                client.classify(input).classificationResult().classifications().flatMap { it.categories() }
                    .map { FoodGuess(it.displayName().ifBlank { it.categoryName() }, it.score()) }
            }
        }
    }

    private fun createClassifier(): ImageClassifier {
        val options = ImageClassifier.ImageClassifierOptions.builder()
            .setBaseOptions(BaseOptions.builder().setModelAssetPath("food_classifier.tflite").build())
            .setDisplayNamesLocale("en")
            .setMaxResults(5)
            .setScoreThreshold(.12f)
            .build()
        return ImageClassifier.createFromOptions(appContext, options)
    }

    override fun close() {
        if (started.get()) worker.execute {
            classifier?.close()
            classifier = null
        }
        dispatcher.close()
    }
}
