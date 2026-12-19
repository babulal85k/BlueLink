package com.bluelink.voice.chat

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import android.widget.MediaController
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.compose.CameraXViewfinder
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceRequest
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.FlashAuto
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.bluelink.voice.permissions.PermissionManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.UUID

private const val MAX_VIDEO_SECONDS = 15

private enum class CameraMode {
    PHOTO,
    VIDEO
}

@Composable
fun CameraCaptureScreen(
    peerName: String,
    onClose: () -> Unit,
    onSendOptimizedMedia: (OptimizedMediaResult, String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()

    var hasCameraPermission by remember {
        mutableStateOf(PermissionManager.hasCameraPermission(context))
    }
    var hasAudioPermission by remember {
        mutableStateOf(PermissionManager.hasAudioPermission(context))
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        hasCameraPermission = PermissionManager.hasCameraPermission(context)
        hasAudioPermission = PermissionManager.hasAudioPermission(context)
    }

    var cameraMode by remember { mutableStateOf(CameraMode.PHOTO) }
    var useFrontCamera by remember { mutableStateOf(false) }
    var flashMode by remember { mutableIntStateOf(ImageCapture.FLASH_MODE_OFF) }
    var linearZoom by remember { mutableFloatStateOf(0f) }

    var surfaceRequest by remember { mutableStateOf<SurfaceRequest?>(null) }
    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var videoCapture by remember { mutableStateOf<VideoCapture<Recorder>?>(null) }
    var activeRecording by remember { mutableStateOf<Recording?>(null) }
    var isRecording by remember { mutableStateOf(false) }
    var recordingSeconds by remember { mutableIntStateOf(0) }

    var isProcessingCapture by remember { mutableStateOf(false) }
    var statusError by remember { mutableStateOf<String?>(null) }

    var rawCapturedPhoto by remember { mutableStateOf<File?>(null) }
    var selectedPreset by remember { mutableStateOf(OptimizationPreset.BALANCED) }
    var reviewedMedia by remember { mutableStateOf<OptimizedMediaResult?>(null) }

    fun cleanupCaptureFiles(keepResultFile: Boolean = false) {
        rawCapturedPhoto?.let { runCatching { it.delete() } }
        rawCapturedPhoto = null
        if (!keepResultFile) {
            reviewedMedia?.file?.let { runCatching { it.delete() } }
        }
        reviewedMedia = null
    }

    BackHandler {
        if (reviewedMedia != null) {
            cleanupCaptureFiles(keepResultFile = false)
        } else {
            activeRecording?.stop()
            cleanupCaptureFiles(keepResultFile = false)
            onClose()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { activeRecording?.stop() }
        }
    }

    // Re-optimize photo whenever the user changes compression preset
    LaunchedEffect(rawCapturedPhoto, selectedPreset) {
        val raw = rawCapturedPhoto ?: return@LaunchedEffect
        isProcessingCapture = true
        statusError = null
        try {
            val previousOpt = reviewedMedia?.file
            val result = MediaOptimizer.optimizePhotoFromFile(context, raw, selectedPreset)
            if (previousOpt != null && previousOpt.absolutePath != result.file.absolutePath) {
                runCatching { previousOpt.delete() }
            }
            reviewedMedia = result
        } catch (e: Exception) {
            statusError = e.message ?: "Failed to optimize photo"
        } finally {
            isProcessingCapture = false
        }
    }

    // Recording 15-second cap & live timer
    LaunchedEffect(isRecording) {
        if (isRecording) {
            recordingSeconds = 0
            while (isRecording) {
                delay(1000L)
                recordingSeconds++
                if (recordingSeconds >= MAX_VIDEO_SECONDS) {
                    activeRecording?.stop()
                    break
                }
            }
        }
    }

    // Bind CameraX whenever lens, mode, or permission changes while viewfinder is active
    LaunchedEffect(hasCameraPermission, useFrontCamera, cameraMode, reviewedMedia == null) {
        if (!hasCameraPermission || reviewedMedia != null) {
            return@LaunchedEffect
        }
        try {
            val provider = ProcessCameraProvider.awaitInstance(context)
            provider.unbindAll()

            val selector = if (useFrontCamera) {
                CameraSelector.DEFAULT_FRONT_CAMERA
            } else {
                CameraSelector.DEFAULT_BACK_CAMERA
            }

            val preview = Preview.Builder().build().apply {
                setSurfaceProvider { request ->
                    surfaceRequest = request
                }
            }

            if (cameraMode == CameraMode.PHOTO) {
                val imgCap = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                    .setFlashMode(flashMode)
                    .build()
                imageCapture = imgCap
                videoCapture = null
                boundCamera = provider.bindToLifecycle(lifecycleOwner, selector, preview, imgCap)
            } else {
                val qualitySelector = QualitySelector.from(
                    Quality.SD,
                    FallbackStrategy.lowerQualityOrHigherThan(Quality.SD)
                )
                val recorder = Recorder.Builder()
                    .setQualitySelector(qualitySelector)
                    .setTargetVideoEncodingBitRate(650_000)
                    .build()
                val vidCap = VideoCapture.withOutput(recorder)
                videoCapture = vidCap
                imageCapture = null
                boundCamera = provider.bindToLifecycle(lifecycleOwner, selector, preview, vidCap)
            }
            boundCamera?.cameraControl?.setLinearZoom(linearZoom)
        } catch (e: Exception) {
            Log.e("CameraCaptureScreen", "CameraX bind failed", e)
            statusError = "Camera unavailable: ${e.message}"
        }
    }

    LaunchedEffect(flashMode) {
        imageCapture?.flashMode = flashMode
    }

    LaunchedEffect(linearZoom) {
        boundCamera?.cameraControl?.setLinearZoom(linearZoom)
    }

    val review = reviewedMedia
    if (review != null) {
        OptimizedMediaPreviewSheet(
            media = review,
            peerName = peerName,
            selectedPreset = selectedPreset,
            isProcessing = isProcessingCapture,
            onPresetSelected = { preset -> selectedPreset = preset },
            onRetake = { cleanupCaptureFiles(keepResultFile = false) },
            onSend = { caption ->
                onSendOptimizedMedia(review, caption)
                cleanupCaptureFiles(keepResultFile = true)
            },
            modifier = modifier
        )
        return
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        if (!hasCameraPermission) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Default.PhotoCamera,
                    contentDescription = null,
                    tint = Color(0xFF38BDF8),
                    modifier = Modifier.size(56.dp)
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    text = "Camera Access Required",
                    color = Color.White,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Allow Camera (and Microphone for video audio) to capture compressed photos and short clips for offline encrypted Bluetooth chat.",
                    color = Color(0xFFCBD5E1),
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(Modifier.height(20.dp))
                Button(
                    onClick = {
                        permissionLauncher.launch(
                            arrayOf(
                                Manifest.permission.CAMERA,
                                Manifest.permission.RECORD_AUDIO
                            )
                        )
                    }
                ) {
                    Text("Grant Camera Permission")
                }
                Spacer(Modifier.height(10.dp))
                OutlinedButton(onClick = onClose) {
                    Text("Back to Chat", color = Color.White)
                }
            }
            return@Box
        }

        // CameraX Compose-native Viewfinder
        surfaceRequest?.let { request ->
            CameraXViewfinder(
                surfaceRequest = request,
                modifier = Modifier.fillMaxSize()
            )
        }

        // Top overlay controls
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 14.dp, vertical = 12.dp)
                .align(Alignment.TopCenter),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = {
                    activeRecording?.stop()
                    cleanupCaptureFiles(keepResultFile = false)
                    onClose()
                },
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.55f))
            ) {
                Icon(Icons.Default.Close, contentDescription = "Close Camera", tint = Color.White)
            }

            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color.Black.copy(alpha = 0.6f))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Compress,
                    contentDescription = null,
                    tint = Color(0xFF38BDF8),
                    modifier = Modifier.size(15.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (cameraMode == CameraMode.VIDEO) {
                        "650 kbps BT Video"
                    } else {
                        "BT WebP Optimizer"
                    },
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (cameraMode == CameraMode.PHOTO) {
                    val flashIcon = when (flashMode) {
                        ImageCapture.FLASH_MODE_ON -> Icons.Default.FlashOn
                        ImageCapture.FLASH_MODE_AUTO -> Icons.Default.FlashAuto
                        else -> Icons.Default.FlashOff
                    }
                    IconButton(
                        onClick = {
                            flashMode = when (flashMode) {
                                ImageCapture.FLASH_MODE_OFF -> ImageCapture.FLASH_MODE_AUTO
                                ImageCapture.FLASH_MODE_AUTO -> ImageCapture.FLASH_MODE_ON
                                else -> ImageCapture.FLASH_MODE_OFF
                            }
                        },
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.55f))
                    ) {
                        Icon(flashIcon, contentDescription = "Toggle Flash", tint = Color.White)
                    }
                }

                IconButton(
                    onClick = {
                        if (!isRecording) useFrontCamera = !useFrontCamera
                    },
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.55f))
                ) {
                    Icon(Icons.Default.Cameraswitch, contentDescription = "Switch Camera", tint = Color.White)
                }
            }
        }

        // Active recording countdown pill
        if (isRecording) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 64.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color(0xFFDC2626).copy(alpha = 0.9f))
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(Color.White)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = String.format(Locale.US, "REC 00:%02d / 00:%02d", recordingSeconds, MAX_VIDEO_SECONDS),
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                )
            }
        }

        if (statusError != null) {
            Text(
                text = statusError!!,
                color = Color(0xFFFCA5A5),
                fontSize = 12.sp,
                modifier = Modifier
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.Black.copy(alpha = 0.75f))
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            )
        }

        // Bottom controls (Zoom, Mode toggle, Shutter)
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.6f))
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("1x", color = Color.White, fontSize = 11.sp)
                Slider(
                    value = linearZoom,
                    onValueChange = { linearZoom = it },
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp),
                    colors = SliderDefaults.colors(
                        thumbColor = Color(0xFF38BDF8),
                        activeTrackColor = Color(0xFF38BDF8)
                    )
                )
                Text("Zoom", color = Color(0xFF94A3B8), fontSize = 11.sp)
            }

            Spacer(Modifier.height(6.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CameraModePill(
                    label = "Photo",
                    icon = Icons.Default.PhotoCamera,
                    selected = cameraMode == CameraMode.PHOTO,
                    enabled = !isRecording,
                    onClick = { cameraMode = CameraMode.PHOTO }
                )
                CameraModePill(
                    label = "Video (15s)",
                    icon = Icons.Default.Videocam,
                    selected = cameraMode == CameraMode.VIDEO,
                    enabled = !isRecording,
                    onClick = { cameraMode = CameraMode.VIDEO }
                )
            }

            Spacer(Modifier.height(14.dp))

            // Shutter / Record button
            Box(
                modifier = Modifier
                    .size(76.dp)
                    .clip(CircleShape)
                    .border(4.dp, Color.White, CircleShape)
                    .clickable(enabled = !isProcessingCapture) {
                        statusError = null
                        if (cameraMode == CameraMode.PHOTO) {
                            val imgCap = imageCapture ?: return@clickable
                            isProcessingCapture = true
                            val rawFile = File(
                                MediaOptimizer.captureCacheDir(context),
                                "raw_${UUID.randomUUID()}.jpg"
                            )
                            val outputOptions = ImageCapture.OutputFileOptions.Builder(rawFile).build()
                            imgCap.takePicture(
                                outputOptions,
                                ContextCompat.getMainExecutor(context),
                                object : ImageCapture.OnImageSavedCallback {
                                    override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                                        rawCapturedPhoto = rawFile
                                    }

                                    override fun onError(exception: ImageCaptureException) {
                                        isProcessingCapture = false
                                        statusError = "Photo capture failed: ${exception.message}"
                                    }
                                }
                            )
                        } else {
                            if (isRecording) {
                                activeRecording?.stop()
                            } else {
                                val vidCap = videoCapture ?: return@clickable
                                val videoFile = File(
                                    MediaOptimizer.captureCacheDir(context),
                                    "vid_${UUID.randomUUID()}.mp4"
                                )
                                val outputOptions = FileOutputOptions.Builder(videoFile).build()
                                var pendingRecording = vidCap.output.prepareRecording(context, outputOptions)
                                if (ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.RECORD_AUDIO
                                    ) == PackageManager.PERMISSION_GRANTED
                                ) {
                                    pendingRecording = pendingRecording.withAudioEnabled()
                                }
                                isRecording = true
                                activeRecording = pendingRecording.start(
                                    ContextCompat.getMainExecutor(context)
                                ) { event ->
                                    if (event is VideoRecordEvent.Finalize) {
                                        isRecording = false
                                        activeRecording = null
                                        if (event.hasError() && event.error != VideoRecordEvent.Finalize.ERROR_DURATION_LIMIT_REACHED) {
                                            runCatching { videoFile.delete() }
                                            statusError = "Video capture failed (code ${event.error})"
                                        } else {
                                            coroutineScope.launch {
                                                isProcessingCapture = true
                                                try {
                                                    reviewedMedia = MediaOptimizer.inspectCapturedVideo(videoFile)
                                                } catch (e: Exception) {
                                                    statusError = e.message ?: "Failed inspecting video"
                                                } finally {
                                                    isProcessingCapture = false
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                if (isProcessingCapture) {
                    CircularProgressIndicator(
                        color = Color(0xFF38BDF8),
                        modifier = Modifier.size(34.dp),
                        strokeWidth = 3.dp
                    )
                } else if (cameraMode == CameraMode.VIDEO) {
                    if (isRecording) {
                        Icon(
                            imageVector = Icons.Default.Stop,
                            contentDescription = "Stop Recording",
                            tint = Color(0xFFEF4444),
                            modifier = Modifier.size(38.dp)
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFEF4444))
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .size(58.dp)
                            .clip(CircleShape)
                            .background(Color.White)
                    )
                }
            }
        }
    }
}

@Composable
private fun CameraModePill(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(if (selected) Color(0xFF0EA5E9) else Color.White.copy(alpha = 0.14f))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(
            text = label,
            color = Color.White,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
        )
    }
}

@Composable
fun OptimizedMediaPreviewSheet(
    media: OptimizedMediaResult,
    peerName: String,
    selectedPreset: OptimizationPreset,
    isProcessing: Boolean,
    onPresetSelected: (OptimizationPreset) -> Unit,
    onRetake: () -> Unit,
    onSend: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var caption by remember { mutableStateOf("") }

    val previewBitmap by produceState<Bitmap?>(initialValue = null, key1 = media.file.absolutePath) {
        value = if (media.mediaType == ChatMediaType.IMAGE) {
            withContext(Dispatchers.IO) {
                BitmapFactory.decodeFile(media.file.absolutePath)
            }
        } else {
            null
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF020617))
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Optimize & Send to $peerName",
                color = Color(0xFFF8FAFC),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            IconButton(onClick = onRetake) {
                Icon(Icons.Default.Close, contentDescription = "Cancel", tint = Color(0xFF94A3B8))
            }
        }

        Spacer(Modifier.height(8.dp))

        // Preview frame
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF0F172A)),
            contentAlignment = Alignment.Center
        ) {
            if (media.mediaType == ChatMediaType.IMAGE) {
                val bmp = previewBitmap
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Captured Photo Preview",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            } else {
                AndroidView(
                    factory = { ctx ->
                        VideoView(ctx).apply {
                            val controller = MediaController(ctx)
                            controller.setAnchorView(this)
                            setMediaController(controller)
                            setVideoPath(media.file.absolutePath)
                            setOnPreparedListener { mp ->
                                mp.isLooping = true
                                start()
                            }
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }

            if (isProcessing) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.45f)),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = Color(0xFF38BDF8))
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        // Optimization telemetry summary card
        Card(
            colors = CardDefaults.cardColors(containerColor = Color(0xFF0F172A)),
            shape = RoundedCornerShape(14.dp)
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Compress,
                            contentDescription = null,
                            tint = Color(0xFF10B981),
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (media.savedPercent > 0) {
                                "${MediaOptimizer.formatBytes(media.originalBytes)} → ${MediaOptimizer.formatBytes(media.optimizedBytes)} (${media.savedPercent}% saved)"
                            } else {
                                "Optimized: ${MediaOptimizer.formatBytes(media.optimizedBytes)}"
                            },
                            color = Color(0xFF10B981),
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    }
                    Text(
                        text = "~${media.estimatedBluetoothSeconds}s over BT",
                        color = Color(0xFF38BDF8),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Spacer(Modifier.height(4.dp))
                val durationLabel = if (media.mediaType == ChatMediaType.VIDEO) {
                    " • ${((media.durationMs + 500) / 1000).coerceAtLeast(1)}s clip"
                } else ""
                Text(
                    text = "${media.width}×${media.height} px • ${media.mimeType}$durationLabel",
                    color = Color(0xFF94A3B8),
                    fontSize = 11.sp
                )

                if (media.mediaType == ChatMediaType.IMAGE) {
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OptimizationPreset.entries.forEach { preset ->
                            FilterChip(
                                selected = selectedPreset == preset,
                                onClick = { onPresetSelected(preset) },
                                label = { Text(preset.label, fontSize = 12.sp) }
                            )
                        }
                    }
                    Text(
                        text = selectedPreset.summary,
                        color = Color(0xFFCBD5E1),
                        fontSize = 11.sp
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        OutlinedTextField(
            value = caption,
            onValueChange = { caption = it },
            placeholder = { Text("Add a caption (optional)...", color = Color(0xFF64748B)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = Color.White,
                unfocusedTextColor = Color.White,
                focusedBorderColor = Color(0xFF38BDF8),
                unfocusedBorderColor = Color(0xFF334155)
            )
        )

        Spacer(Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = onRetake,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Retake")
            }

            Button(
                onClick = { onSend(caption) },
                enabled = !isProcessing && media.optimizedBytes <= ChatCodec.MAX_MEDIA_BYTES,
                modifier = Modifier.weight(1.4f),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0EA5E9))
            ) {
                Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Send Encrypted", fontWeight = FontWeight.Bold)
            }
        }
    }
}
