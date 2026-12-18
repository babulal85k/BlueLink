package com.bluelink.voice.wear.screens

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberOverscrollEffect
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Shield
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalScrollCaptureInProgress
import androidx.compose.ui.text.style.TextOverflow
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CardDefaults
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.ListHeaderDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.OutlinedButton
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.ScrollIndicator
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TitleCard
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import androidx.wear.compose.ui.tooling.preview.WearPreviewDevices
import com.bluelink.voice.wear.theme.BlueLinkWearTheme
import kotlinx.coroutines.launch

private data class WearTutorialStep(
    val title: String,
    val subtitle: String,
    val body: String,
    val icon: ImageVector
)

private val WEAR_TUTORIAL_STEPS = listOf(
    WearTutorialStep(
        title = "100% Offline",
        subtitle = "Zero internet or servers",
        body = "Make direct Bluetooth voice calls, send E2EE messages, and locate nearby peers without Wi-Fi or mobile data.",
        icon = Icons.Default.BluetoothConnected
    ),
    WearTutorialStep(
        title = "Pair & Auto-Connect",
        subtitle = "Phones & watches only",
        body = "Tap Scan Nearby to pair compatible phones or watches. Turn on Auto-Connect in Paired or Settings to link automatically.",
        icon = Icons.Default.BluetoothConnected
    ),
    WearTutorialStep(
        title = "Tap Contacts to Chat",
        subtitle = "Chat & one-tap calling",
        body = "Every paired peer works like a chat contact. Tap a contact to message or tap its name inside chat to place a call.",
        icon = Icons.AutoMirrored.Filled.Chat
    ),
    WearTutorialStep(
        title = "Find & E2EE Security",
        subtitle = "GPS compass + SAS codes",
        body = "Use Find for live offline compass tracking and Security to verify 6-digit encryption codes. Tap Start to begin.",
        icon = Icons.Default.Shield
    )
)

@Composable
fun WearOnboardingScreen(
    onFinish: () -> Unit
) {
    val listState = rememberTransformingLazyColumnState()
    val transformationSpec = rememberTransformationSpec()
    val coroutineScope = rememberCoroutineScope()
    var stepIndex by remember { mutableIntStateOf(0) }

    val step = WEAR_TUTORIAL_STEPS[stepIndex]
    val isLastStep = stepIndex == WEAR_TUTORIAL_STEPS.lastIndex

    ScreenScaffold(
        scrollState = listState,
        scrollIndicator = {
            if (!LocalScrollCaptureInProgress.current) {
                ScrollIndicator(state = listState)
            }
        },
        edgeButton = {
            EdgeButton(
                onClick = {
                    if (isLastStep) {
                        onFinish()
                    } else {
                        stepIndex++
                        coroutineScope.launch { listState.scrollToItem(0) }
                    }
                },
                modifier = Modifier.scrollable(
                    listState,
                    orientation = Orientation.Vertical,
                    reverseDirection = true,
                    overscrollEffect = rememberOverscrollEffect()
                )
            ) {
                Text(
                    text = if (isLastStep) "Get Started" else "Next (${stepIndex + 1}/${WEAR_TUTORIAL_STEPS.size})",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    ) { contentPadding ->
        TransformingLazyColumn(
            state = listState,
            contentPadding = contentPadding,
            modifier = Modifier.fillMaxSize()
        ) {
            item {
                ListHeader(
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec)
                        .minimumVerticalContentPadding(ListHeaderDefaults.minimumTopListContentPadding),
                    transformation = SurfaceTransformation(transformationSpec)
                ) {
                    Text(
                        text = "How BlueLink Works",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            item {
                TitleCard(
                    title = {
                        Text(
                            text = step.title,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    subtitle = {
                        Text(
                            text = step.subtitle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    time = {
                        Icon(
                            imageVector = if (stepIndex == 3) Icons.Default.Explore else step.icon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(ButtonDefaults.IconSize)
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec)
                        .minimumVerticalContentPadding(CardDefaults.minimumVerticalListContentPadding),
                    transformation = SurfaceTransformation(transformationSpec)
                ) {
                    Text(
                        text = step.body,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            if (!isLastStep) {
                item {
                    OutlinedButton(
                        onClick = onFinish,
                        label = {
                            Text(
                                text = "Skip Tutorial",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, transformationSpec)
                            .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                        transformation = SurfaceTransformation(transformationSpec)
                    )
                }
            }
        }
    }
}

@WearPreviewDevices
@Composable
private fun WearOnboardingPreview() {
    BlueLinkWearTheme {
        AppScaffold {
            WearOnboardingScreen(onFinish = {})
        }
    }
}
