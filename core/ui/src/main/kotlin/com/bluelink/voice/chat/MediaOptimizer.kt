package com.bluelink.voice.chat

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

enum class OptimizationPreset(
    val label: String,
    val maxDimensionPx: Int,
    val quality: Int,
    val summary: String
) {
    COMPACT("Compact", 720, 68, "Fastest transfer (~40–70 KB)"),
    BALANCED("Balanced", 1080, 78, "Crisp & light (~90–160 KB)"),
    HIGH("HD", 1440, 86, "High detail (~220–380 KB)")
}

data class OptimizedMediaResult(
    val file: File,
    val mediaType: ChatMediaType,
    val mimeType: String,
    val width: Int,
    val height: Int,
    val durationMs: Long,
    val originalBytes: Long,
    val optimizedBytes: Long,
    val sha256Hex: String
) {
    val savedPercent: Int
        get() = if (originalBytes <= 0L || optimizedBytes >= originalBytes) {
            0
        } else {
            (((originalBytes - optimizedBytes).toDouble() / originalBytes.toDouble()) * 100.0)
                .roundToInt()
                .coerceIn(0, 99)
        }

    val estimatedBluetoothSeconds: Int
        get() = ((optimizedBytes / 110_000.0).roundToInt()).coerceAtLeast(1)
}

object MediaOptimizer {

    fun captureCacheDir(context: Context): File {
        return File(context.cacheDir, "chat_capture").apply { mkdirs() }
    }

    suspend fun optimizePhotoFromFile(
        context: Context,
        sourceFile: File,
        preset: OptimizationPreset
    ): OptimizedMediaResult = withContext(Dispatchers.IO) {
        require(sourceFile.exists() && sourceFile.length() > 0L) {
            "Captured photo file is empty or missing"
        }
        val originalBytes = sourceFile.length()
        optimizeDecodedPhoto(context, sourceFile, originalBytes, preset)
    }

    suspend fun optimizePhotoFromUri(
        context: Context,
        uri: Uri,
        preset: OptimizationPreset
    ): OptimizedMediaResult = withContext(Dispatchers.IO) {
        val tempInput = File(captureCacheDir(context), "pick_${UUID.randomUUID()}.tmp")
        context.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(tempInput).use { output ->
                input.copyTo(output)
            }
        } ?: error("Unable to open selected image")

        try {
            val originalBytes = tempInput.length()
            optimizeDecodedPhoto(context, tempInput, originalBytes, preset)
        } finally {
            tempInput.delete()
        }
    }

    suspend fun inspectCapturedVideo(
        videoFile: File,
        estimatedUncompressedBytes: Long? = null
    ): OptimizedMediaResult = withContext(Dispatchers.IO) {
        require(videoFile.exists() && videoFile.length() > 0L) {
            "Recorded video file is missing or empty"
        }
        val sizeBytes = videoFile.length()
        var width = 640
        var height = 480
        var durationMs = 0L

        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(videoFile.absolutePath)
            val rawW = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 640
            val rawH = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 480
            val rot = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            if (rot == 90 || rot == 270) {
                width = rawH
                height = rawW
            } else {
                width = rawW
                height = rawH
            }
        } finally {
            runCatching { retriever.release() }
        }

        // Baseline ~12 Mbps phone camera recording vs our 650 kbps target bitrate
        val baselineBytes = estimatedUncompressedBytes
            ?: max(sizeBytes, ((durationMs.coerceAtLeast(1000L) / 1000.0) * 1_500_000.0).toLong())

        OptimizedMediaResult(
            file = videoFile,
            mediaType = ChatMediaType.VIDEO,
            mimeType = "video/mp4",
            width = width,
            height = height,
            durationMs = durationMs,
            originalBytes = baselineBytes,
            optimizedBytes = sizeBytes,
            sha256Hex = ChatCodec.sha256Hex(videoFile)
        )
    }

    private fun optimizeDecodedPhoto(
        context: Context,
        sourceFile: File,
        originalBytes: Long,
        preset: OptimizationPreset
    ): OptimizedMediaResult {
        val orientation = runCatching {
            ExifInterface(sourceFile.absolutePath)
                .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(sourceFile.absolutePath, bounds)
        val rawW = bounds.outWidth.coerceAtLeast(1)
        val rawH = bounds.outHeight.coerceAtLeast(1)

        var inSampleSize = 1
        while ((rawW / (inSampleSize * 2)) >= preset.maxDimensionPx &&
            (rawH / (inSampleSize * 2)) >= preset.maxDimensionPx
        ) {
            inSampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply {
            this.inSampleSize = inSampleSize
            this.inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = BitmapFactory.decodeFile(sourceFile.absolutePath, decodeOpts)
            ?: error("Unable to decode image")

        val oriented = applyExifOrientation(decoded, orientation)
        if (oriented !== decoded) {
            decoded.recycle()
        }

        val maxSide = max(oriented.width, oriented.height)
        val finalBitmap = if (maxSide > preset.maxDimensionPx) {
            val scale = preset.maxDimensionPx.toFloat() / maxSide.toFloat()
            val targetW = (oriented.width * scale).roundToInt().coerceAtLeast(1)
            val targetH = (oriented.height * scale).roundToInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(oriented, targetW, targetH, true).also {
                if (it !== oriented) oriented.recycle()
            }
        } else {
            oriented
        }

        val outFile = File(
            captureCacheDir(context),
            "opt_${preset.name.lowercase(Locale.US)}_${UUID.randomUUID()}.webp"
        )
        val compressFormat = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Bitmap.CompressFormat.WEBP_LOSSY
        } else {
            @Suppress("DEPRECATION")
            Bitmap.CompressFormat.WEBP
        }

        try {
            FileOutputStream(outFile).use { fos ->
                check(finalBitmap.compress(compressFormat, preset.quality, fos)) {
                    "Failed compressing optimized photo"
                }
            }
            val finalW = finalBitmap.width
            val finalH = finalBitmap.height
            val optBytes = outFile.length()
            val sha = ChatCodec.sha256Hex(outFile)
            return OptimizedMediaResult(
                file = outFile,
                mediaType = ChatMediaType.IMAGE,
                mimeType = "image/webp",
                width = finalW,
                height = finalH,
                durationMs = 0L,
                originalBytes = originalBytes,
                optimizedBytes = optBytes,
                sha256Hex = sha
            )
        } finally {
            finalBitmap.recycle()
        }
    }

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            else -> return bitmap
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    fun formatBytes(bytes: Long): String {
        return when {
            bytes < 1024L -> "$bytes B"
            bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
            else -> String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
        }
    }
}
