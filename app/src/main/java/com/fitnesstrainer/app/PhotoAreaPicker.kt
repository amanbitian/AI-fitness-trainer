package com.fitnesstrainer.app

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

internal fun cropFoodArea(bitmap: Bitmap, bounds: Rect): Bitmap {
    val x = (bounds.left * bitmap.width).roundToInt().coerceIn(0, bitmap.width - 1)
    val y = (bounds.top * bitmap.height).roundToInt().coerceIn(0, bitmap.height - 1)
    val right = (bounds.right * bitmap.width).roundToInt().coerceIn(x + 1, bitmap.width)
    val bottom = (bounds.bottom * bitmap.height).roundToInt().coerceIn(y + 1, bitmap.height)
    return Bitmap.createBitmap(bitmap, x, y, right - x, bottom - y)
}

@Composable
internal fun PhotoAreaPicker(photo: Bitmap, close: () -> Unit, scan: (Rect) -> Unit) {
    var bounds by remember(photo) { mutableStateOf<Rect?>(null) }
    val image = remember(photo) { photo.asImageBitmap() }
    val ratio = photo.width.toFloat() / photo.height
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Pick one food") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Drag a box around one item in the photo.")
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val height = minOf(maxWidth / ratio, 290.dp)
                    Box(
                        Modifier.align(Alignment.Center).size(width = height * ratio, height = height)
                            .pointerInput(photo) {
                                var origin = Offset.Zero
                                var current = Offset.Zero
                                detectDragGestures(
                                    onDragStart = { point ->
                                        origin = point
                                        current = point
                                        bounds = null
                                    }
                                ) { change, delta ->
                                    change.consume()
                                    current += delta
                                    fun x(pixel: Float) = (pixel / size.width).coerceIn(0f, 1f)
                                    fun y(pixel: Float) = (pixel / size.height).coerceIn(0f, 1f)
                                    bounds = Rect(x(min(origin.x, current.x)), y(min(origin.y, current.y)),
                                        x(max(origin.x, current.x)), y(max(origin.y, current.y)))
                                }
                            }
                    ) {
                        Image(image, contentDescription = "Photo of the plate", modifier = Modifier.fillMaxSize())
                        Canvas(Modifier.matchParentSize()) {
                            val selected = bounds ?: return@Canvas
                            val left = selected.left * size.width
                            val top = selected.top * size.height
                            val width = selected.width * size.width
                            val heightPx = selected.height * size.height
                            val origin = Offset(left, top)
                            val rectangle = androidx.compose.ui.geometry.Size(width, heightPx)
                            drawRect(Color.Black.copy(alpha = .65f), origin, rectangle, style = Stroke(width = 5.dp.toPx()))
                            drawRect(Color.White, origin, rectangle, style = Stroke(width = 2.dp.toPx()))
                        }
                    }
                }
            }
        },
        dismissButton = { TextButton(onClick = close) { Text("Cancel") } },
        confirmButton = {
            val area = bounds?.takeIf { it.width >= .06f && it.height >= .06f }
            TextButton(enabled = area != null, onClick = { area?.let(scan) }) { Text("Scan selected area") }
        }
    )
}
