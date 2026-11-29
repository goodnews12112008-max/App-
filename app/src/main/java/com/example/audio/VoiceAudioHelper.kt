package com.example.audio

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Records short AAC (.m4a) voice notes into app cache so they can be sent inline
 * to Firebase AI Logic (gemini-4-hydrogen) for transcription and call-note extraction.
 */
class VoiceAudioRecorder(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var currentFile: File? = null

    val isRecording: Boolean
        get() = recorder != null

    fun startRecording(): Result<Unit> {
        return try {
            stopAndDelete()
            val dir = File(context.cacheDir, "voice_notes").apply { mkdirs() }
            val outFile = File(dir, "voice_${System.currentTimeMillis()}.m4a")
            val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            mr.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioSamplingRate(24000)
                setAudioEncodingBitRate(64000)
                setMaxDuration(180_000) // 3 minutes max keeps payload well under 20MB
                setOutputFile(outFile.absolutePath)
                prepare()
                start()
            }
            recorder = mr
            currentFile = outFile
            Result.success(Unit)
        } catch (e: Exception) {
            stopAndDelete()
            Result.failure(e)
        }
    }

    fun stopAndReadBytes(): Result<ByteArray> {
        val mr = recorder
        val file = currentFile
        recorder = null
        currentFile = null
        return try {
            mr?.apply {
                stop()
                release()
            }
            if (file == null || !file.exists() || file.length() == 0L) {
                Result.failure(IllegalStateException("No audio was captured. Please hold or speak clearly and try again."))
            } else if (file.length() > 15L * 1024L * 1024L) {
                file.delete()
                Result.failure(IllegalStateException("Voice recording exceeded the 15 MB inline limit. Please record a shorter clip."))
            } else {
                val bytes = file.readBytes()
                file.delete()
                Result.success(bytes)
            }
        } catch (e: Exception) {
            runCatching { mr?.release() }
            runCatching { file?.delete() }
            Result.failure(e)
        }
    }

    fun stopAndDelete() {
        val mr = recorder
        val file = currentFile
        recorder = null
        currentFile = null
        runCatching { mr?.stop() }
        runCatching { mr?.release() }
        runCatching { file?.delete() }
    }
}

object ImageMediaHelper {
    /**
     * Safely decodes a Photo Picker image URI and scales it so its longest edge is <= 1280px,
     * keeping inline payloads compact and avoiding OutOfMemory errors.
     */
    fun decodeScaledBitmap(context: Context, uri: Uri, maxEdgePx: Int = 1280): Result<Bitmap> {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            } ?: return Result.failure(IllegalStateException("Could not open selected image."))

            val rawW = bounds.outWidth
            val rawH = bounds.outHeight
            if (rawW <= 0 || rawH <= 0) {
                return Result.failure(IllegalStateException("Selected file is not a valid image."))
            }

            var sampleSize = 1
            while (max(rawW / sampleSize, rawH / sampleSize) > maxEdgePx * 2) {
                sampleSize *= 2
            }

            val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, opts)
            } ?: return Result.failure(IllegalStateException("Failed to decode image."))

            val maxCurrent = max(decoded.width, decoded.height)
            val finalBitmap = if (maxCurrent > maxEdgePx) {
                val ratio = maxEdgePx.toFloat() / maxCurrent.toFloat()
                val targetW = (decoded.width * ratio).roundToInt().coerceAtLeast(1)
                val targetH = (decoded.height * ratio).roundToInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(decoded, targetW, targetH, true).also {
                    if (it != decoded) decoded.recycle()
                }
            } else {
                decoded
            }
            Result.success(finalBitmap)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun createShareablePngUri(context: Context, bitmap: Bitmap, filenamePrefix: String = "agency_concept"): Result<Uri> {
        return try {
            val dir = File(context.cacheDir, "shared_images").apply { mkdirs() }
            val file = File(dir, "${filenamePrefix}_${System.currentTimeMillis()}.png")
            FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file,
            )
            Result.success(uri)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun savePngToGallery(context: Context, bitmap: Bitmap, displayName: String): Result<String> {
        return try {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                val uri = createShareablePngUri(context, bitmap, displayName).getOrThrow()
                return Result.success("Prepared image for sharing/export ($uri)")
            }
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "$displayName.png")
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/AgencyManager")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val itemUri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: return Result.failure(IllegalStateException("Could not create MediaStore entry."))
            resolver.openOutputStream(itemUri)?.use { out ->
                if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                    throw IllegalStateException("PNG compression failed.")
                }
            } ?: return Result.failure(IllegalStateException("Could not open MediaStore output stream."))

            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(itemUri, values, null, null)
            Result.success("Saved to Pictures/AgencyManager/$displayName.png")
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
