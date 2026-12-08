package com.bluelink.voice.find.map

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Update
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bluelink.voice.map.MapImportProgress
import com.bluelink.voice.map.OfflineMapCoverageStatus
import com.bluelink.voice.map.OfflineMapMetadataParser
import com.bluelink.voice.map.OfflineMapPackage
import com.bluelink.voice.map.OfflineMapStorageSummary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val MgrBgTop = Color(0xFF060B16)
private val MgrBgBottom = Color(0xFF020617)
private val MgrCardBg = Color(0xFF0F172A)
private val MgrCardBorder = Color(0xFF1E293B)
private val MgrCyan = Color(0xFF38BDF8)
private val MgrEmerald = Color(0xFF10B981)
private val MgrAmber = Color(0xFFF59E0B)
private val MgrRed = Color(0xFFEF4444)
private val MgrTextPrimary = Color(0xFFF8FAFC)
private val MgrTextSecondary = Color(0xFF94A3B8)

@Composable
fun OfflineMapManagerScreen(
    repository: OfflineMapRepository,
    coverageStatus: OfflineMapCoverageStatus,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val packages by repository.packages.collectAsStateWithLifecycle()
    val activePackageId by repository.activePackageId.collectAsStateWithLifecycle()
    val storageSummary by repository.storageSummary.collectAsStateWithLifecycle()
    val importProgress by repository.importProgress.collectAsStateWithLifecycle()

    var pendingReplaceId by remember { mutableStateOf<String?>(null) }
    var packageToDelete by remember { mutableStateOf<OfflineMapPackage?>(null) }

    val importPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        val replaceId = pendingReplaceId
        pendingReplaceId = null
        if (uri != null) {
            repository.importFromUri(uri = uri, replacePackageId = replaceId)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(MgrBgTop, MgrBgBottom)))
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = MgrTextPrimary
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "OFFLINE MAP PACKAGES",
                            color = MgrTextPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp
                        )
                        Text(
                            text = "OpenStreetMap (.mbtiles / .pmtiles) • Local Storage",
                            color = MgrTextSecondary,
                            fontSize = 11.sp
                        )
                    }
                }
            }

            item {
                StorageUsageCard(
                    summary = storageSummary,
                    onImportClick = {
                        pendingReplaceId = null
                        importPickerLauncher.launch(arrayOf("*/*"))
                    }
                )
            }

            item {
                CoverageStatusCard(coverageStatus = coverageStatus)
            }

            if (importProgress !is MapImportProgress.Idle) {
                item {
                    ImportProgressCard(
                        progress = importProgress,
                        onDismiss = { repository.clearImportStatus() }
                    )
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "INSTALLED PACKAGES (${packages.size})",
                        color = MgrCyan,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp
                    )
                    if (packages.isNotEmpty()) {
                        Text(
                            text = "Tap to set active",
                            color = MgrTextSecondary,
                            fontSize = 11.sp
                        )
                    }
                }
            }

            if (packages.isEmpty()) {
                item {
                    EmptyPackagesCard(
                        onImportClick = {
                            pendingReplaceId = null
                            importPickerLauncher.launch(arrayOf("*/*"))
                        }
                    )
                }
            } else {
                items(packages, key = { it.id }) { pkg ->
                    OfflineMapPackageCard(
                        pkg = pkg,
                        isActive = pkg.id == activePackageId,
                        onSelect = {
                            if (pkg.isValid) {
                                repository.selectPackage(pkg.id)
                                onShowMessage("Active map: ${pkg.name}")
                            } else {
                                onShowMessage("Verify or replace invalid map package first.")
                            }
                        },
                        onVerify = {
                            repository.verifyPackage(pkg.id) { _, msg ->
                                onShowMessage(msg)
                            }
                        },
                        onUpdate = {
                            pendingReplaceId = pkg.id
                            importPickerLauncher.launch(arrayOf("*/*"))
                        },
                        onDelete = {
                            packageToDelete = pkg
                        }
                    )
                }
            }

            item {
                OsmLicensingInfoCard()
            }
        }
    }

    packageToDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { packageToDelete = null },
            containerColor = MgrCardBg,
            titleContentColor = MgrTextPrimary,
            textContentColor = MgrTextSecondary,
            title = { Text("Delete Offline Map?", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Remove \"${target.name}\" (${OfflineMapMetadataParser.formatBytes(target.sizeBytes)}) from device storage? Radar mode remains available anytime."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        repository.deletePackage(target.id)
                        onShowMessage("Deleted ${target.name}")
                        packageToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MgrRed, contentColor = Color.White)
                ) {
                    Text("Delete", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { packageToDelete = null }) {
                    Text("Cancel", color = MgrTextSecondary)
                }
            }
        )
    }
}

@Composable
private fun StorageUsageCard(
    summary: OfflineMapStorageSummary,
    onImportClick: () -> Unit
) {
    val totalCapacity = (summary.usedBytes + summary.availableBytes).coerceAtLeast(1L)
    val usedRatio = (summary.usedBytes.toFloat() / totalCapacity.toFloat()).coerceIn(0f, 1f)

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MgrCardBg),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MgrCardBorder, RoundedCornerShape(18.dp))
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Storage, contentDescription = null, tint = MgrCyan, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "STORAGE USAGE",
                    color = MgrCyan,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text("Offline Maps Used", color = MgrTextSecondary, fontSize = 11.sp)
                    Text(
                        text = OfflineMapMetadataParser.formatBytes(summary.usedBytes),
                        color = MgrTextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("Device Free Space", color = MgrTextSecondary, fontSize = 11.sp)
                    Text(
                        text = OfflineMapMetadataParser.formatBytes(summary.availableBytes),
                        color = MgrEmerald,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }

            LinearProgressIndicator(
                progress = { usedRatio.coerceAtLeast(if (summary.usedBytes > 0) 0.02f else 0f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp)),
                color = MgrCyan,
                trackColor = MgrCardBorder
            )

            Button(
                onClick = onImportClick,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = MgrCyan, contentColor = Color(0xFF020617))
            ) {
                Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Import Map Package (.mbtiles / .pmtiles)", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun CoverageStatusCard(coverageStatus: OfflineMapCoverageStatus) {
    val (title, subtitle, accent, icon) = when (coverageStatus) {
        is OfflineMapCoverageStatus.NoMapsInstalled -> Quad(
            "No Offline Street Maps Installed",
            "Find defaults to offline Vector Radar mode until a valid OSM map package covering your area is imported.",
            MgrAmber,
            Icons.Default.Warning
        )
        is OfflineMapCoverageStatus.Covered -> Quad(
            "Area Covered by \"${coverageStatus.activePackage.name}\"",
            buildString {
                append("Active offline street map covers ")
                when {
                    coverageStatus.localCovered && coverageStatus.remoteCovered -> append("both your position and your friend.")
                    coverageStatus.localCovered -> append("your current GPS position.")
                    coverageStatus.remoteCovered -> append("your friend's reported position.")
                    else -> append("configured package bounds.")
                }
            },
            MgrEmerald,
            Icons.Default.CheckCircle
        )
        is OfflineMapCoverageStatus.PartialCoverage -> Quad(
            "Partial Map Coverage",
            "${coverageStatus.uncoveredTarget} lies outside \"${coverageStatus.activePackage.name}\" bounds.",
            MgrAmber,
            Icons.Default.Warning
        )
        is OfflineMapCoverageStatus.AreaNotCovered -> Quad(
            "Area Not Covered by Active Map",
            coverageStatus.message,
            MgrAmber,
            Icons.Default.Warning
        )
    }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = accent.copy(alpha = 0.10f)),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, accent.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Column {
                Text(title, color = MgrTextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Spacer(Modifier.height(3.dp))
                Text(subtitle, color = MgrTextSecondary, fontSize = 12.sp, lineHeight = 16.sp)
            }
        }
    }
}

@Composable
private fun ImportProgressCard(
    progress: MapImportProgress,
    onDismiss: () -> Unit
) {
    val accent = when (progress) {
        is MapImportProgress.Error -> MgrRed
        is MapImportProgress.Success -> MgrEmerald
        else -> MgrCyan
    }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MgrCardBg),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(16.dp))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when (progress) {
                is MapImportProgress.Copying -> {
                    Text(
                        text = "Importing ${progress.fileName}...",
                        color = MgrTextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (progress.totalBytes > 0L) {
                        LinearProgressIndicator(
                            progress = { progress.progress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp)),
                            color = MgrCyan,
                            trackColor = MgrCardBorder
                        )
                        Text(
                            text = "${OfflineMapMetadataParser.formatBytes(progress.bytesCopied)} / ${OfflineMapMetadataParser.formatBytes(progress.totalBytes)}",
                            color = MgrTextSecondary,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    } else {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp)),
                            color = MgrCyan,
                            trackColor = MgrCardBorder
                        )
                    }
                }
                is MapImportProgress.Validating -> {
                    Text(
                        text = "Validating ${progress.fileName}...",
                        color = MgrTextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp)),
                        color = MgrCyan,
                        trackColor = MgrCardBorder
                    )
                }
                is MapImportProgress.Success -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = MgrEmerald, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = "Imported \"${progress.mapPackage.name}\"",
                                    color = MgrTextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                                Text(
                                    text = "${progress.mapPackage.format.label} • ${OfflineMapMetadataParser.formatBytes(progress.mapPackage.sizeBytes)}",
                                    color = MgrEmerald,
                                    fontSize = 11.sp
                                )
                            }
                        }
                        TextButton(onClick = onDismiss) {
                            Text("OK", color = MgrEmerald, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                is MapImportProgress.Error -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Row(verticalAlignment = Alignment.Top, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = MgrRed, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = "Import Failed: ${progress.fileName}",
                                    color = MgrTextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                                Text(
                                    text = progress.reason,
                                    color = MgrRed,
                                    fontSize = 12.sp
                                )
                            }
                        }
                        TextButton(onClick = onDismiss) {
                            Text("Dismiss", color = MgrTextSecondary)
                        }
                    }
                }
                MapImportProgress.Idle -> Unit
            }
        }
    }
}

@Composable
private fun EmptyPackagesCard(onImportClick: () -> Unit) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MgrCardBg),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MgrCardBorder, RoundedCornerShape(16.dp))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(Icons.Default.Layers, contentDescription = null, tint = MgrTextSecondary, modifier = Modifier.size(32.dp))
            Text("No Offline Maps Imported", color = MgrTextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Text(
                text = "Import an OpenStreetMap .mbtiles or .pmtiles archive stored on your phone to unlock offline Street and Hybrid maps.",
                color = MgrTextSecondary,
                fontSize = 12.sp
            )
            Spacer(Modifier.height(4.dp))
            OutlinedButton(onClick = onImportClick) {
                Text("Select Map Package", color = MgrCyan, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OfflineMapPackageCard(
    pkg: OfflineMapPackage,
    isActive: Boolean,
    onSelect: () -> Unit,
    onVerify: () -> Unit,
    onUpdate: () -> Unit,
    onDelete: () -> Unit
) {
    val borderColor = when {
        !pkg.isValid -> MgrRed.copy(alpha = 0.6f)
        isActive -> MgrCyan
        else -> MgrCardBorder
    }
    val dateFormat = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US) }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MgrCardBg),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, borderColor, RoundedCornerShape(16.dp))
            .clickable(onClick = onSelect)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = pkg.name,
                        color = MgrTextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = pkg.fileName,
                        color = MgrTextSecondary,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (isActive && pkg.isValid) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(MgrCyan.copy(alpha = 0.18f))
                            .border(1.dp, MgrCyan, RoundedCornerShape(12.dp))
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(MgrCyan))
                        Spacer(Modifier.width(5.dp))
                        Text("ACTIVE", color = MgrCyan, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                } else if (!pkg.isValid) {
                    Text("INVALID", color = MgrRed, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                PackageBadge(pkg.format.label, MgrCyan)
                PackageBadge(OfflineMapMetadataParser.formatBytes(pkg.sizeBytes), MgrEmerald)
                PackageBadge("Z${pkg.minZoom}–Z${pkg.maxZoom}", MgrTextSecondary)
                if (pkg.tileCount > 0L) {
                    PackageBadge("${pkg.tileCount} tiles", MgrTextSecondary)
                }
            }

            pkg.bounds?.let { bounds ->
                Text(
                    text = "Bounds: ${bounds.formatSummary()}",
                    color = MgrTextSecondary,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace
                )
            }

            Text(
                text = "Attribution: ${pkg.attribution}",
                color = MgrTextSecondary,
                fontSize = 11.sp
            )

            if (pkg.importedAtMs > 0L) {
                Text(
                    text = "Imported: ${dateFormat.format(Date(pkg.importedAtMs))}",
                    color = MgrTextSecondary,
                    fontSize = 10.sp
                )
            }

            if (!pkg.isValid && !pkg.validationMessage.isNullOrBlank()) {
                Text(
                    text = pkg.validationMessage!!,
                    color = MgrRed,
                    fontSize = 11.sp
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onVerify,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Default.Verified, contentDescription = null, tint = MgrCyan, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Verify", color = MgrTextPrimary, fontSize = 11.sp)
                }
                OutlinedButton(
                    onClick = onUpdate,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Default.Update, contentDescription = null, tint = MgrEmerald, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Update", color = MgrTextPrimary, fontSize = 11.sp)
                }
                OutlinedButton(
                    onClick = onDelete,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Default.Delete, contentDescription = null, tint = MgrRed, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Delete", color = MgrRed, fontSize = 11.sp)
                }
            }
        }
    }
}

@Composable
private fun PackageBadge(label: String, color: Color) {
    Text(
        text = label,
        color = color,
        fontSize = 10.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(color.copy(alpha = 0.12f))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    )
}

@Composable
private fun OsmLicensingInfoCard() {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MgrCardBg),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MgrCardBorder, RoundedCornerShape(16.dp))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Info, contentDescription = null, tint = MgrCyan, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "OPENSTREETMAP LICENSING & PRIVACY",
                    color = MgrCyan,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp
                )
            }
            Text(
                text = "• Compatible packages: OpenStreetMap vector or raster archives in .mbtiles (OpenMapTiles, Geofabrik, Planetiler) or .pmtiles (Protomaps v3).",
                color = MgrTextSecondary,
                fontSize = 11.sp
            )
            Text(
                text = "• Zero automatic bulk tile scraping: BlueLink never downloads tiles in the background or uploads GPS coordinates to any map server.",
                color = MgrTextSecondary,
                fontSize = 11.sp
            )
            Text(
                text = "• Map data © OpenStreetMap contributors (ODbL). Package metadata and attribution are preserved and displayed on the map.",
                color = MgrTextSecondary,
                fontSize = 11.sp
            )
        }
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
