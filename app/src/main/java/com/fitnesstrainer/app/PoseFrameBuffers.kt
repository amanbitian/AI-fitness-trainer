package com.fitnesstrainer.app

import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.PixelFormat
import androidx.camera.core.ImageProxy
import java.nio.ByteBuffer

/** Scratch space owned by the analysis worker. Each preview bitmap remains immutable after delivery. */
internal class PoseFrameBuffers : AutoCloseable {
    private var packedSource: Bitmap? = null
    private val rotationMatrix = Matrix()

    fun upright(frame: ImageProxy): Bitmap {
        val rotation = frame.imageInfo.rotationDegrees
        if (rotation == 0) return frame.toBitmap()

        val plane = frame.planes.firstOrNull()
        val tightlyPacked = frame.format == PixelFormat.RGBA_8888 && plane != null &&
            plane.pixelStride == RGBA_BYTES_PER_PIXEL && plane.rowStride == frame.width * RGBA_BYTES_PER_PIXEL &&
            plane.buffer.limit() >= frame.width * frame.height * RGBA_BYTES_PER_PIXEL
        if (tightlyPacked) return rotatePacked(plane.buffer, frame.width, frame.height, rotation)
        val source = frame.toBitmap()
        return try {
            rotate(source, rotation)
        } finally {
            source.recycle()
        }
    }

    fun rotatePacked(pixels: ByteBuffer, width: Int, height: Int, rotation: Int): Bitmap {
        require(rotation != 0)
        val source = sourceBitmap(width, height)
        pixels.rewind()
        source.copyPixelsFromBuffer(pixels)
        return rotate(source, rotation)
    }

    private fun rotate(source: Bitmap, rotation: Int): Bitmap {
        rotationMatrix.setRotate(rotation.toFloat())
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, rotationMatrix, false)
    }

    private fun sourceBitmap(width: Int, height: Int): Bitmap {
        packedSource?.takeIf { it.width == width && it.height == height }?.let { return it }
        packedSource?.recycle()
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { packedSource = it }
    }

    override fun close() {
        packedSource?.recycle()
        packedSource = null
    }

    private companion object {
        const val RGBA_BYTES_PER_PIXEL = 4
    }
}

