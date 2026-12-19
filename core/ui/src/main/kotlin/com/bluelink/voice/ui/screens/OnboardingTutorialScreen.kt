package com.bluelink.voice.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bluelink.voice.core.ui.R
import com.bluelink.voice.ui.theme.BlueLinkTheme
import kotlinx.coroutines.launch

private val TutorialBgTop = Color(0xFF060B16)
private val TutorialBgBottom = Color(0xFF0B141A)
private val TutorialCardBg = Color(0xFF111B21)
private val TutorialCyan = Color(0xFF38BDF8)
private val TutorialEmerald = Color(0xFF10B981)
private val TutorialWhatsAppGreen = Color(0xFF00A884)
private val TutorialAmber = Color(0xFFF59E0B)
private val TutorialViolet = Color(0xFF8B5CF6)

private data class TutorialTip(
    val title: String,
    val detail: String
)

private data class TutorialStep(
    val badge: String,
    val title: String,
    val subtitle: String,
    val accent: Color,
    val tips: List<TutorialTip>
)

private val TUTORIAL_STEPS = listOf(
    TutorialStep(
        badge = "100% OFFLINE • ZERO SERVERS",
        title = "Welcome to BlueLink",
        subtitle = "Call, video chat, message, and locate friends nearby using direct Bluetooth—no SIM, Wi-Fi, or internet needed.",
        accent = TutorialCyan,
        tips = listOf(
            TutorialTip(
                title = "Works anywhere, even off-grid",
                detail = "Ideal for hiking, travel, festivals, basements, or emergencies with zero cellular coverage."
            ),
            TutorialTip(
                title = "Phone, Tablet & Wear OS",
                detail = "Connect directly between Android phones, tablets, and Wear OS smartwatches running BlueLink."
            ),
            TutorialTip(
                title = "Private by design",
                detail = "No accounts, no cloud servers, and no tracking. Everything stays strictly between your devices."
            )
        )
    ),
    TutorialStep(
        badge = "STEP 1 • PAIR & AUTO-CONNECT",
        title = "Pair Once, Connect Automatically",
        subtitle = "Only call- and chat-capable peers appear—earbuds, headphones, and speakers are automatically hidden.",
        accent = TutorialEmerald,
        tips = listOf(
            TutorialTip(
                title = "Discover nearby peers",
                detail = "Open the Nearby tab and tap Scan Nearby (or Make Visible on the other device) to pair."
            ),
            TutorialTip(
                title = "Smart device filtering",
                detail = "BlueLink filters out audio accessories so your list stays clean with real phones, tablets, and watches."
            ),
            TutorialTip(
                title = "Turn on Auto-Connect",
                detail = "Enable Auto-Connect in Paired or Settings so two paired devices link automatically whenever in range."
            )
        )
    ),
    TutorialStep(
        badge = "STEP 2 • CHAT & CALLS",
        title = "Contacts, Chat & Live Calls",
        subtitle = "Every paired device works like a WhatsApp contact—tap any contact to open its encrypted chat or call.",
        accent = TutorialWhatsAppGreen,
        tips = listOf(
            TutorialTip(
                title = "Tap any paired device to chat",
                detail = "Send encrypted text messages, WebP-compressed camera photos, and short offline video clips."
            ),
            TutorialTip(
                title = "One-tap Voice & Video Calls",
                detail = "Use the Phone or Video icons on any contact or inside chat for crisp 16 kHz Opus voice and live video."
            ),
            TutorialTip(
                title = "Full-Duplex or Walkie-Talkie (PTT)",
                detail = "Switch between simultaneous two-way calling and Push-To-Talk mode anytime in Settings."
            )
        )
    ),
    TutorialStep(
        badge = "STEP 3 • FIND FRIENDS OFFLINE",
        title = "Compass Radar & Street Maps",
        subtitle = "Locate connected friends nearby using satellite GPS, live compass heading, and BLE proximity signal.",
        accent = TutorialAmber,
        tips = listOf(
            TutorialTip(
                title = "Live distance & direction arrow",
                detail = "Open the Find tab to share live GPS over encrypted Bluetooth and follow the compass arrow."
            ),
            TutorialTip(
                title = "Offline Street & Hybrid Maps",
                detail = "Import .mbtiles or .pmtiles street map packages for full offline map rendering with zero data usage."
            ),
            TutorialTip(
                title = "Ping & instant Stop Sharing",
                detail = "Ring a trusted friend's device to locate them nearby, and stop sharing anytime—zero location history is saved."
            )
        )
    ),
    TutorialStep(
        badge = "STEP 4 • SECURITY & PERMISSIONS",
        title = "End-to-End Encrypted & Ready",
        subtitle = "Every session is protected with ECDH P-256 key exchange and AES-256-GCM encryption.",
        accent = TutorialViolet,
        tips = listOf(
            TutorialTip(
                title = "Verify 6-digit SAS codes",
                detail = "Open the Security tab (or tap a contact's name in chat) to match codes and mark trusted peers."
            ),
            TutorialTip(
                title = "Bluetooth & Microphone access",
                detail = "Next, allow Bluetooth and Microphone permissions so BlueLink can discover peers and transmit voice."
            ),
            TutorialTip(
                title = "Replay anytime",
                detail = "You can reopen this walkthrough anytime from Settings → How BlueLink Works."
            )
        )
    )
)

@Composable
fun OnboardingTutorialScreen(
    onFinish: () -> Unit,
    modifier: Modifier = Modifier
) {
    val pagerState = rememberPagerState(pageCount = { TUTORIAL_STEPS.size })
    val coroutineScope = rememberCoroutineScope()
    val currentStep = TUTORIAL_STEPS[pagerState.currentPage]
    val isLastPage = pagerState.currentPage == TUTORIAL_STEPS.lastIndex

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(TutorialBgTop, TutorialBgBottom)))
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 12.dp)
    ) {
        // Top bar with step counter and Skip
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Step ${pagerState.currentPage + 1} of ${TUTORIAL_STEPS.size}",
                style = MaterialTheme.typography.labelMedium,
                color = Color(0xFF94A3B8),
                fontWeight = FontWeight.SemiBold
            )

            if (!isLastPage) {
                TextButton(onClick = onFinish) {
                    Text(
                        text = "Skip",
                        color = Color(0xFFCBD5E1),
                        fontWeight = FontWeight.SemiBold
                    )
                }
            } else {
                Spacer(Modifier.height(40.dp))
            }
        }

        // Swipeable pages
        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) { pageIndex ->
            TutorialStepPage(
                stepIndex = pageIndex,
                step = TUTORIAL_STEPS[pageIndex]
            )
        }

        Spacer(Modifier.height(12.dp))

        // Page indicator dots
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            repeat(TUTORIAL_STEPS.size) { index ->
                val selected = pagerState.currentPage == index
                val width by animateDpAsState(
                    targetValue = if (selected) 26.dp else 8.dp,
                    label = "indicatorWidth"
                )
                val color by animateColorAsState(
                    targetValue = if (selected) currentStep.accent else Color(0xFF334155),
                    label = "indicatorColor"
                )
                Box(
                    modifier = Modifier
                        .padding(horizontal = 4.dp)
                        .height(8.dp)
                        .width(width)
                        .clip(CircleShape)
                        .background(color)
                )
            }
        }

        Spacer(Modifier.height(16.dp))

        // Bottom Back / Next / Get Started buttons
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (pagerState.currentPage > 0) {
                OutlinedButton(
                    onClick = {
                        coroutineScope.launch {
                            pagerState.animateScrollToPage(pagerState.currentPage - 1)
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.height(50.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Previous",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("Back", color = Color.White)
                }
            }

            Button(
                onClick = {
                    if (isLastPage) {
                        onFinish()
                    } else {
                        coroutineScope.launch {
                            pagerState.animateScrollToPage(pagerState.currentPage + 1)
                        }
                    }
                },
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = currentStep.accent,
                    contentColor = Color(0xFF020617)
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp)
            ) {
                Text(
                    text = if (isLastPage) "Get Started" else "Next",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.width(6.dp))
                Icon(
                    imageVector = if (isLastPage) Icons.Default.Check else Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun TutorialStepPage(
    stepIndex: Int,
    step: TutorialStep
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Visual Hero Card per step
        TutorialVisualHero(stepIndex = stepIndex, accent = step.accent)

        Spacer(Modifier.height(20.dp))

        // Badge
        Surface(
            color = step.accent.copy(alpha = 0.14f),
            shape = RoundedCornerShape(20.dp)
        ) {
            Text(
                text = step.badge,
                color = step.accent,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
            )
        }

        Spacer(Modifier.height(12.dp))

        Text(
            text = step.title,
            color = Color.White,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )

        Spacer(Modifier.height(8.dp))

        Text(
            text = step.subtitle,
            color = Color(0xFF94A3B8),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center
        )

        Spacer(Modifier.height(18.dp))

        // Step-by-step numbered tips card
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = TutorialCardBg),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, step.accent.copy(alpha = 0.22f), RoundedCornerShape(20.dp))
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                step.tips.forEachIndexed { idx, tip ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top
                    ) {
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(step.accent.copy(alpha = 0.18f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "${idx + 1}",
                                color = step.accent,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tip.title,
                                color = Color.White,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = tip.detail,
                                color = Color(0xFF94A3B8),
                                style = MaterialTheme.typography.bodySmall,
                                lineHeight = 17.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TutorialVisualHero(
    stepIndex: Int,
    accent: Color
) {
    when (stepIndex) {
        0 -> {
            // Welcome hero with app logo
            Box(
                modifier = Modifier
                    .size(116.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.12f))
                    .border(2.dp, accent.copy(alpha = 0.5f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_bluelink_logo),
                    contentDescription = "BlueLink Logo",
                    modifier = Modifier.size(72.dp)
                )
            }
        }

        1 -> {
            // Pair & Auto-connect preview pill
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = TutorialCardBg),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, accent.copy(alpha = 0.3f), RoundedCornerShape(20.dp))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    HeroBadgeCircle(Icons.Default.BluetoothConnected, accent)
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 12.dp)
                    ) {
                        Text(
                            text = "Auto-Connect Enabled",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                        Text(
                            text = "Paired phones & watches link automatically",
                            color = Color(0xFF94A3B8),
                            fontSize = 11.sp
                        )
                    }
                    Surface(
                        color = accent.copy(alpha = 0.2f),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(
                            text = "ON",
                            color = accent,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }

        2 -> {
            // WhatsApp-style contact preview card
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = TutorialCardBg),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, accent.copy(alpha = 0.3f), RoundedCornerShape(20.dp))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(accent),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("AX", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Alex Pixel", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text("online • Tap to chat", color = Color(0xFF25D366), fontSize = 11.sp)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        HeroMiniIcon(Icons.AutoMirrored.Filled.Chat, accent)
                        HeroMiniIcon(Icons.Default.Videocam, TutorialCyan)
                        HeroMiniIcon(Icons.Default.Call, TutorialEmerald)
                    }
                }
            }
        }

        3 -> {
            // Find Friends offline radar hero
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = TutorialCardBg),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, accent.copy(alpha = 0.3f), RoundedCornerShape(20.dp))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    HeroBadgeCircle(Icons.Default.Explore, accent)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("42 m • NE", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Text(
                            text = "Offline GPS • Compass • Street / Hybrid Map",
                            color = Color(0xFF94A3B8),
                            fontSize = 11.sp
                        )
                    }
                }
            }
        }

        else -> {
            // Security SAS code preview
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = TutorialCardBg),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, accent.copy(alpha = 0.3f), RoundedCornerShape(20.dp))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        HeroBadgeCircle(Icons.Default.VerifiedUser, TutorialEmerald)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text("SAS Code", color = Color(0xFF94A3B8), fontSize = 11.sp)
                            Text(
                                text = "482 193",
                                color = Color.White,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp,
                                letterSpacing = 2.sp
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = null,
                            tint = TutorialEmerald,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "AES-256",
                            color = TutorialEmerald,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroBadgeCircle(icon: ImageVector, accent: Color) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(accent.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(26.dp)
        )
    }
}

@Composable
private fun HeroMiniIcon(icon: ImageVector, tint: Color) {
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(CircleShape)
            .background(tint.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(16.dp)
        )
    }
}

@Preview(showSystemUi = true)
@Composable
private fun OnboardingTutorialPreview() {
    BlueLinkTheme {
        OnboardingTutorialScreen(onFinish = {})
    }
}
