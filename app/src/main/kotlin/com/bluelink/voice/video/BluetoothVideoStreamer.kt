package com.bluelink.voice.video

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.YuvImage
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executors

@Composable
fun LocalVideoCameraPreview(
    useFrontCamera: Boolean,
    isStreamingActive: Boolean,
    onEncodedFrame: (width: Int, height: Int, rotationDegrees: Int, jpegBytes: ByteArray) -> Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var surfaceRequest by remember { mutableStateOf<SurfaceRequest?>(null) }
    var boundProvider by remember { mutableStateOf<ProcessCameraProvider?>(null) }

    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    val frameEncoder = remember {
        AdaptiveVideoFrameEncoder(onEncodedFrame = onEncodedFrame)
    }

    DisposableEffect(Unit) {
        onDispose {
            analysisExecutor.shutdown()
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
    private val onEncodedFrame: (width: Int, height: Int, rotationDegrees: Int, jpegBytes: ByteArray) -> Boolean
) {
    private var lastSentTimeMs = 0L
    private var currentQuality = 46
    private var currentIntervalMs = 140L

    fun processImageProxy(imageProxy: ImageProxy) {
        try {
            val now = System.currentTimeMillis()
            if (now - lastSentTimeMs < currentIntervalMs) {
                return
            }

            val srcW = imageProxy.width
            val srcH = imageProxy.height
            if (srcW <= 0 || srcH <= 0) return

            // Subsample if hardware delivered larger than ~260px on short side
            val step = when {
                minOf(srcW, srcH) >= 480 -> 2
                else -> 1
            }
            val outW = (srcW / step) and 0xFFFE
            val outH = (srcH / step) and 0xFFFE
            if (outW < 16 || outH < 16) return

            val nv21 = yuv420ToNv21(imageProxy, outW, outH, step)
            val stream = ByteArrayOutputStream(8192)
            val yuvImage = YuvImage(nv21, ImageFormat.NV21, outW, outH, null)
            if (!yuvImage.compressToJpeg(Rect(0, 0, outW, outH), currentQuality, stream)) {
                return
            }

            val jpegBytes = stream.toByteArray()
            val sent = onEncodedFrame(
                outW,
                outH,
                imageProxy.imageInfo.rotationDegrees,
                jpegBytes
            )
            if (sent) {
                lastSentTimeMs = now
                // Adapt quality and fps smoothly to protect Bluetooth RFCOMM voice audio
                if (jpegBytes.size > 6500) {
                    currentQuality = (currentQuality - 4).coerceAtLeast(32)
                    currentIntervalMs = 200L
                } else if (jpegBytes.size < 3200) {
                    currentQuality = (currentQuality + 2).coerceAtMost(54)
                    currentIntervalMs = 135L
                } else {
                    currentIntervalMs = 155L
                }
            } else {
                // Transport busy: back off slightly
                currentIntervalMs = 220L
            }
        } catch (e: Exception) {
            Log.w("AdaptiveVideoEncoder", "Frame encode error: ${e.message}")
        } finally {
            imageProxy.close()
        }
    }

    private fun yuv420ToNv21(
        image: ImageProxy,
        outW: Int,
        outH: Int,
        step: Int
    ): ByteArray {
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

        val nv21 = ByteArray(outW * outH * 3 / 2)
        var pos = 0
        for (row in 0 until outH) {
            val srcRowOffset = (row * step) * yRowStride
            for (col in 0 until outW) {
                nv21[pos++] = yBuf.get(srcRowOffset + (col * step) * yPixelStride)
            }
        }

        val chromaH = outH / 2
        val chromaW = outW / 2
        for (row in 0 until chromaH) {
            val srcChromaRow = row * step
            val vRowOffset = srcChromaRow * vRowStride
            val uRowOffset = srcChromaRow * uRowStride
            for (col in 0 until chromaW) {
                val srcChromaCol = col * step
                nv21[pos++] = vBuf.get(vRowOffset + srcChromaCol * vPixelStride)
                nv21[pos++] = uBuf.get(uRowOffset + srcChromaCol * uPixelStride)
            }
        }
        return nv21
    }
}

fun decodeRemoteVideoBitmap(frame: AssembledVideoFrame): Bitmap? {
    return runCatching {
        val raw = BitmapFactory.decodeByteArray(frame.imageBytes, 0, frame.imageBytes.size)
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
