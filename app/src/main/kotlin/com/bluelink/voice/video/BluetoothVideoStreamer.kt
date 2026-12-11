package com.bluelink.voice.video

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.os.Build
import android.util.Log
import android.util.Size
import androidx.camera.compose.CameraXViewfinder
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceRequest
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executors
import kotlin.math.abs

@Composable
fun LocalVideoCameraPreview(
    useFrontCamera: Boolean,
    isStreamingActive: Boolean,
    onEncodedFrame: (width: Int, height: Int, rotationDegrees: Int, encodedBytes: ByteArray) -> Boolean,
    modifier: Modifier = Modifier,
    isTransportBusy: () -> Boolean = { false }
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var surfaceRequest by remember { mutableStateOf<SurfaceRequest?>(null) }
    var boundProvider by remember { mutableStateOf<ProcessCameraProvider?>(null) }

    val latestOnEncodedFrame by rememberUpdatedState(onEncodedFrame)
    val latestIsTransportBusy by rememberUpdatedState(isTransportBusy)

    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    val frameEncoder = remember {
        AdaptiveVideoFrameEncoder(
            isTransportBusy = { latestIsTransportBusy() },
            onEncodedFrame = { w, h, rot, bytes -> latestOnEncodedFrame(w, h, rot, bytes) }
        )
    }

    DisposableEffect(Unit) {
        onDispose {
            analysisExecutor.shutdown()
            frameEncoder.release()
            runCatching { boundProvider?.unbindAll() }
        }
    }

    LaunchedEffect(useFrontCamera, isStreamingActive) {
        if (!isStreamingActive) {
            surfaceRequest = null
            runCatching { boundProvider?.unbindAll() }
            return@LaunchedEffect
        }
        try {
            val provider = ProcessCameraProvider.awaitInstance(context)
            boundProvider = provider
            provider.unbindAll()

            val selector = if (useFrontCamera) {
                CameraSelector.DEFAULT_FRONT_CAMERA
            } else {
                CameraSelector.DEFAULT_BACK_CAMERA
            }

            val preview = Preview.Builder().build().apply {
                setSurfaceProvider { req -> surfaceRequest = req }
            }

            val resolutionSelector = ResolutionSelector.Builder()
                .setResolutionStrategy(
                    ResolutionStrategy(
                        Size(320, 240),
                        ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER
                    )
                )
                .build()

            val imageAnalysis = ImageAnalysis.Builder()
                .setResolutionSelector(resolutionSelector)
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_YUV_420_888)
                .build()
                .apply {
                    setAnalyzer(analysisExecutor) { imageProxy ->
                        frameEncoder.processImageProxy(imageProxy)
                    }
                }

            provider.bindToLifecycle(lifecycleOwner, selector, preview, imageAnalysis)
        } catch (e: Exception) {
            Log.e("LocalVideoCamera", "Failed binding CameraX video call preview", e)
        }
    }

    Box(
        modifier = modifier.background(Color(0xFF0F172A)),
        contentAlignment = Alignment.Center
    ) {
        val req = surfaceRequest
        if (req != null) {
            CameraXViewfinder(
                surfaceRequest = req,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            CircularProgressIndicator(color = Color(0xFF38BDF8))
        }
    }
}

private class AdaptiveVideoFrameEncoder(
    private val isTransportBusy: () -> Boolean,
    private val onEncodedFrame: (width: Int, height: Int, rotationDegrees: Int, encodedBytes: ByteArray) -> Boolean
) {
    private val tierShortSides = intArrayOf(112, 144, 176)
    private var currentTier = 1
    private var currentQuality = 36
    private var currentIntervalMs = 125L
    private var lastSentTimeMs = 0L
    private var consecutiveSmoothFrames = 0

    private var argbPixels = IntArray(0)
    private var reusableBitmap: Bitmap? = null
    private val outputStream = ByteArrayOutputStream(4096)

    private val prevLumaSample = ByteArray(LUMA_SAMPLE_COUNT)
    private val currLumaSample = ByteArray(LUMA_SAMPLE_COUNT)
    private var hasPrevLumaSample = false

    fun processImageProxy(imageProxy: ImageProxy) {
        try {
            val now = System.currentTimeMillis()
            if (now - lastSentTimeMs < currentIntervalMs) {
                return
            }

            // Skip CPU encoding completely when RFCOMM audio/video queue is congested
            if (isTransportBusy()) {
                onBackpressure()
                return
            }

            val srcW = imageProxy.width
            val srcH = imageProxy.height
            if (srcW < 16 || srcH < 16) return

            // Motion-adaptive temporal skip: save Bluetooth airtime on static scenes
            val avgLumaDelta = sampleLumaDelta(imageProxy, srcW, srcH)
            if (hasPrevLumaSample && avgLumaDelta < STATIC_LUMA_DELTA_THRESHOLD && (now - lastSentTimeMs) < MAX_STATIC_KEYFRAME_INTERVAL_MS) {
                return
            }

            val targetShortSide = tierShortSides[currentTier]
            val (scaledW, scaledH) = computeScaledDimensions(srcW, srcH, targetShortSide)
            val rotation = ((imageProxy.imageInfo.rotationDegrees % 360) + 360) % 360
            val (outW, outH) = if (rotation == 90 || rotation == 270) {
                scaledH to scaledW
            } else {
                scaledW to scaledH
            }

            val pixelCount = outW * outH
            if (argbPixels.size < pixelCount) {
                argbPixels = IntArray(pixelCount)
            }

            fillRotatedArgbFromYuv(
                image = imageProxy,
                srcW = srcW,
                srcH = srcH,
                scaledW = scaledW,
                scaledH = scaledH,
                rotationDegrees = rotation
            )

            val bitmap = ensureBitmap(outW, outH)
            bitmap.setPixels(argbPixels, 0, outW, 0, 0, outW, outH)

            outputStream.reset()
            val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Bitmap.CompressFormat.WEBP_LOSSY
            } else {
                @Suppress("DEPRECATION")
                Bitmap.CompressFormat.WEBP
            }
            if (!bitmap.compress(format, currentQuality, outputStream)) {
                return
            }

            val encodedBytes = outputStream.toByteArray()
            // Rotation is baked into pixel coordinates during downscaling so receiver avoids extra rotate/copy
            val sent = onEncodedFrame(outW, outH, 0, encodedBytes)
            if (sent) {
                lastSentTimeMs = now
                currLumaSample.copyInto(prevLumaSample)
                hasPrevLumaSample = true
                adaptAfterSend(encodedBytes.size)
            } else {
                onBackpressure()
            }
        } catch (e: Exception) {
            Log.w("AdaptiveVideoEncoder", "Frame encode error: ${e.message}")
        } finally {
            imageProxy.close()
        }
    }

    private fun adaptAfterSend(payloadBytes: Int) {
        when {
            payloadBytes > TARGET_MAX_FRAME_BYTES -> {
                consecutiveSmoothFrames = 0
                currentQuality = (currentQuality - 5).coerceAtLeast(MIN_WEBP_QUALITY)
                if (currentQuality <= 26 && currentTier > 0) {
                    currentTier--
                }
                currentIntervalMs = 185L
            }
            payloadBytes < TARGET_IDEAL_FRAME_BYTES -> {
                consecutiveSmoothFrames++
                currentQuality = (currentQuality + 2).coerceAtMost(MAX_WEBP_QUALITY)
                if (consecutiveSmoothFrames >= 6 && currentTier < tierShortSides.lastIndex) {
                    currentTier++
                    consecutiveSmoothFrames = 0
                }
                currentIntervalMs = 105L
            }
            else -> {
                consecutiveSmoothFrames = (consecutiveSmoothFrames + 1).coerceAtMost(6)
                currentIntervalMs = 125L
            }
        }
    }

    private fun onBackpressure() {
        consecutiveSmoothFrames = 0
        currentQuality = (currentQuality - 4).coerceAtLeast(MIN_WEBP_QUALITY)
        if (currentQuality <= 28 && currentTier > 0) {
            currentTier--
        }
        currentIntervalMs = 240L
    }

    private fun sampleLumaDelta(image: ImageProxy, srcW: Int, srcH: Int): Int {
        val yPlane = image.planes[0]
        val yBuf = yPlane.buffer
        val yRowStride = yPlane.rowStride
        val yPixelStride = yPlane.pixelStride
        val yLimit = yBuf.limit()

        var idx = 0
        var deltaSum = 0
        for (gy in 0 until LUMA_GRID_SIZE) {
            val sy = ((gy * 2 + 1) * srcH) / (LUMA_GRID_SIZE * 2)
            val rowBase = sy * yRowStride
            for (gx in 0 until LUMA_GRID_SIZE) {
                val sx = ((gx * 2 + 1) * srcW) / (LUMA_GRID_SIZE * 2)
                val offset = (rowBase + sx * yPixelStride).coerceIn(0, yLimit - 1)
                val luma = yBuf.get(offset).toInt() and 0xFF
                currLumaSample[idx] = luma.toByte()
                if (hasPrevLumaSample) {
                    deltaSum += abs(luma - (prevLumaSample[idx].toInt() and 0xFF))
                }
                idx++
            }
        }
        return if (hasPrevLumaSample) deltaSum / LUMA_SAMPLE_COUNT else Int.MAX_VALUE
    }

    private fun computeScaledDimensions(srcW: Int, srcH: Int, targetShortSide: Int): Pair<Int, Int> {
        return if (srcW <= srcH) {
            val w = targetShortSide.coerceAtMost(srcW).coerceAtLeast(16) and 0xFFFE
            val h = ((srcH * w) / srcW).coerceAtLeast(16) and 0xFFFE
            w to h
        } else {
            val h = targetShortSide.coerceAtMost(srcH).coerceAtLeast(16) and 0xFFFE
            val w = ((srcW * h) / srcH).coerceAtLeast(16) and 0xFFFE
            w to h
        }
    }

    private fun fillRotatedArgbFromYuv(
        image: ImageProxy,
        srcW: Int,
        srcH: Int,
        scaledW: Int,
        scaledH: Int,
        rotationDegrees: Int
    ) {
        val yPlane = image.planes[0]
        val uPlane = image.planes[1]
        val vPlane = image.planes[2]

        val yBuf = yPlane.buffer
        val uBuf = uPlane.buffer
        val vBuf = vPlane.buffer

        val yRowStride = yPlane.rowStride
        val yPixelStride = yPlane.pixelStride
        val uRowStride = uPlane.rowStride
        val uPixelStride = uPlane.pixelStride
        val vRowStride = vPlane.rowStride
        val vPixelStride = vPlane.pixelStride

        val yLimit = yBuf.limit()
        val uLimit = uBuf.limit()
        val vLimit = vBuf.limit()
        val maxUvW = (srcW / 2 - 1).coerceAtLeast(0)
        val maxUvH = (srcH / 2 - 1).coerceAtLeast(0)

        val (outW, outH) = if (rotationDegrees == 90 || rotationDegrees == 270) {
            scaledH to scaledW
        } else {
            scaledW to scaledH
        }

        var outIdx = 0
        for (oy in 0 until outH) {
            for (ox in 0 until outW) {
                val dx: Int
                val dy: Int
                when (rotationDegrees) {
                    90 -> {
                        dx = oy
                        dy = scaledH - 1 - ox
                    }
                    180 -> {
                        dx = scaledW - 1 - ox
                        dy = scaledH - 1 - oy
                    }
                    270 -> {
                        dx = scaledW - 1 - oy
                        dy = ox
                    }
                    else -> {
                        dx = ox
                        dy = oy
                    }
                }

                val srcX = ((dx * srcW) / scaledW).coerceIn(0, srcW - 1)
                val srcY = ((dy * srcH) / scaledH).coerceIn(0, srcH - 1)
                val uvX = (srcX ushr 1).coerceIn(0, maxUvW)
                val uvY = (srcY ushr 1).coerceIn(0, maxUvH)

                val yOffset = (srcY * yRowStride + srcX * yPixelStride).coerceIn(0, yLimit - 1)
                val uOffset = (uvY * uRowStride + uvX * uPixelStride).coerceIn(0, uLimit - 1)
                val vOffset = (uvY * vRowStride + uvX * vPixelStride).coerceIn(0, vLimit - 1)

                val yVal = (yBuf.get(yOffset).toInt() and 0xFF) - 16
                val uVal = (uBuf.get(uOffset).toInt() and 0xFF) - 128
                val vVal = (vBuf.get(vOffset).toInt() and 0xFF) - 128

                val y1192 = if (yVal < 0) 0 else 1192 * yVal
                val r = ((y1192 + 1634 * vVal) shr 10).coerceIn(0, 255)
                val g = ((y1192 - 833 * vVal - 400 * uVal) shr 10).coerceIn(0, 255)
                val b = ((y1192 + 2066 * uVal) shr 10).coerceIn(0, 255)

                argbPixels[outIdx++] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
    }

    private fun ensureBitmap(width: Int, height: Int): Bitmap {
        val existing = reusableBitmap
        if (existing != null && !existing.isRecycled && existing.width == width && existing.height == height) {
            return existing
        }
        existing?.recycle()
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
            reusableBitmap = it
        }
    }

    fun release() {
        reusableBitmap?.recycle()
        reusableBitmap = null
        argbPixels = IntArray(0)
    }

    companion object {
        private const val LUMA_GRID_SIZE = 8
        private const val LUMA_SAMPLE_COUNT = LUMA_GRID_SIZE * LUMA_GRID_SIZE
        private const val STATIC_LUMA_DELTA_THRESHOLD = 3
        private const val MAX_STATIC_KEYFRAME_INTERVAL_MS = 700L
        private const val TARGET_IDEAL_FRAME_BYTES = 1400
        private const val TARGET_MAX_FRAME_BYTES = 2600
        private const val MIN_WEBP_QUALITY = 22
        private const val MAX_WEBP_QUALITY = 46
    }
}

fun decodeRemoteVideoBitmap(frame: AssembledVideoFrame): Bitmap? {
    return runCatching {
        val options = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        val raw = BitmapFactory.decodeByteArray(frame.imageBytes, 0, frame.imageBytes.size, options)
            ?: return null
        val rot = ((frame.rotationDegrees % 360) + 360) % 360
        if (rot == 0) {
            raw
        } else {
            val matrix = Matrix().apply { postRotate(rot.toFloat()) }
            Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true).also {
                if (it !== raw) raw.recycle()
            }
        }
    }.getOrNull()
}
