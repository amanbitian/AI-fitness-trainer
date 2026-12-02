package com.fitnesstrainer.app

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

internal data class FoodImageActions(val choose: () -> Unit, val take: () -> Unit)

@Composable
internal fun rememberFoodImageActions(
    onPhoto: (Bitmap) -> Unit,
    onError: (String) -> Unit,
    onLoading: (Boolean) -> Unit = {}
): FoodImageActions {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val deliver by rememberUpdatedState(onPhoto)
    val report by rememberUpdatedState(onError)
    val loading by rememberUpdatedState(onLoading)
    var pendingName by rememberSaveable { mutableStateOf<String?>(null) }

    fun read(uri: Uri, temporary: File? = null) {
        scope.launch {
            loading(true)
            val photo = try {
                withContext(Dispatchers.IO) { decodeFoodPhoto(context, uri) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                report("Couldn't read that photo. Try another image.")
                null
            } finally {
                temporary?.delete()
                loading(false)
            }
            if (photo != null) deliver(photo)
        }
    }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let { read(it) }
    }
    val take = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { captured ->
        val file = pendingName?.let { File(foodCaptureDirectory(context), it) }
        pendingName = null
        if (file != null && captured) read(fileUri(context, file), file)
        else file?.delete()
    }

    fun openCamera() {
        try {
            val directory = foodCaptureDirectory(context).apply { mkdirs() }
            val expiration = System.currentTimeMillis() - 86_400_000L
            directory.listFiles()?.forEach { if (it.lastModified() < expiration) it.delete() }
            val file = File.createTempFile("food-", ".jpg", directory)
            pendingName = file.name
            take.launch(fileUri(context, file))
        } catch (_: ActivityNotFoundException) {
            pendingName?.let { File(foodCaptureDirectory(context), it).delete() }
            pendingName = null
            report("This device has no camera app. Choose an image instead.")
        } catch (_: Exception) {
            pendingName?.let { File(foodCaptureDirectory(context), it).delete() }
            pendingName = null
            report("Camera capture is unavailable. Choose an image instead.")
        }
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) openCamera() else report("Camera access was declined. You can still choose an image.")
    }
    return FoodImageActions(
        choose = { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
        take = {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                openCamera()
            } else permission.launch(Manifest.permission.CAMERA)
        }
    )
}

private fun foodCaptureDirectory(context: Context) = File(context.cacheDir, "food_capture")

private fun fileUri(context: Context, file: File): Uri =
    FileProvider.getUriForFile(context, "${context.packageName}.food-images", file)

private fun decodeFoodPhoto(context: Context, uri: Uri): Bitmap =
    ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        val largest = maxOf(info.size.width, info.size.height)
        if (largest > 1600) decoder.setTargetSize(
            (info.size.width * 1600.0 / largest).roundToInt().coerceAtLeast(1),
            (info.size.height * 1600.0 / largest).roundToInt().coerceAtLeast(1)
        )
    }
