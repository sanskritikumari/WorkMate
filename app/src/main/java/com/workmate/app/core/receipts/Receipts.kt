package com.workmate.app.core.receipts

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.workmate.app.di.IoDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Base64
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** Where receipt photos live on the phone (app-private storage, never in the gallery). */
@Singleton
class ReceiptStore @Inject constructor(@ApplicationContext private val context: Context) {
    private val dir get() = File(context.filesDir, "receipts").apply { mkdirs() }

    /** Moves a prepared photo into permanent storage under the claim's id. */
    fun keep(id: String, source: File): File {
        val target = File(dir, "$id.jpg")
        source.copyTo(target, overwrite = true)
        if (source.absolutePath.startsWith(context.cacheDir.absolutePath)) source.delete()
        return target
    }

    fun base64(file: File): String? = file.takeIf { it.exists() }?.let { Base64.getEncoder().encodeToString(it.readBytes()) }

    /** A fresh file in the cache for the camera to write into (shared through the FileProvider). */
    fun newCameraFile(): File = File(File(context.cacheDir, "camera").apply { mkdirs() }, "photo-${UUID.randomUUID()}.jpg")

    fun clearAll() { File(context.filesDir, "receipts").deleteRecursively() }
}

/** Turns a camera or gallery picture into an upright JPEG of at most 1280 px and ~250 KB. */
@Singleton
class ReceiptImages @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val io: CoroutineDispatcher
) {
    suspend fun prepare(uri: Uri): File = withContext(io) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_PX) sample *= 2
        val decoded = context.contentResolver.openInputStream(uri).use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: error("Not an image")
        val rotation = context.contentResolver.openInputStream(uri).use { s ->
            when (s?.let { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL) }) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        }
        val scale = minOf(1f, MAX_PX.toFloat() / maxOf(decoded.width, decoded.height))
        val matrix = Matrix().apply { postScale(scale, scale); postRotate(rotation) }
        val bitmap = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
        var quality = 75
        var bytes: ByteArray
        do {
            bytes = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, quality, it) }.toByteArray()
            quality -= 15
        } while (bytes.size > MAX_BYTES && quality >= 30)
        File(File(context.cacheDir, "receipts").apply { mkdirs() }, "receipt-${UUID.randomUUID()}.jpg").apply { writeBytes(bytes) }
    }

    companion object {
        const val MAX_PX = 1280
        const val MAX_BYTES = 250_000
    }
}

/** Reads the text on a receipt photo, entirely on the phone. */
interface ReceiptScanner {
    suspend fun readText(file: File): String?
}

/** Google ML Kit text recognition with the bundled Latin model: works offline, no Play services needed. */
class MlKitReceiptScanner @Inject constructor(@ApplicationContext private val context: Context) : ReceiptScanner {
    override suspend fun readText(file: File): String? = runCatching {
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            recognizer.process(InputImage.fromFilePath(context, Uri.fromFile(file))).await().text
        } finally {
            recognizer.close()
        }
    }.getOrNull()
}
