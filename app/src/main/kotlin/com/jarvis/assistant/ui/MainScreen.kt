package com.jarvis.assistant.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.ui.theme.JarvisAccent
import com.jarvis.assistant.ui.theme.JarvisAccentDim
import com.jarvis.assistant.ui.theme.JarvisBackground
import com.jarvis.assistant.ui.theme.JarvisError
import com.jarvis.assistant.ui.theme.JarvisSurface
import com.jarvis.assistant.ui.theme.JarvisTextPrimary
import com.jarvis.assistant.ui.theme.JarvisTextSecondary

@Composable
fun MainScreen(
    viewModel: JarvisViewModel,
    micPermissionGranted: Boolean,
    onRequestMicPermission: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsState()
    val listState = rememberLazyListState()

    LaunchedEffect(uiState.log.size) {
        if (uiState.log.isNotEmpty()) {
            listState.animateScrollToItem(uiState.log.size - 1)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(JarvisBackground)
            .padding(20.dp)
    ) {
        Header()

        Spacer(modifier = Modifier.height(16.dp))

        StatusRow(
            accessibilityEnabled = uiState.accessibilityServiceEnabled,
            onOpenAccessibilitySettings = onOpenAccessibilitySettings
        )

        Spacer(modifier = Modifier.height(20.dp))

        TranscriptLog(
            entries = uiState.log,
            listState = listState,
            modifier = Modifier.weight(1f)
        )

        Spacer(modifier = Modifier.height(20.dp))

        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            if (uiState.partialTranscript.isNotBlank()) {
                Text(
                    text = "\u201c${uiState.partialTranscript}\u201d",
                    color = JarvisTextSecondary,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
            }

            StateLabel(state = uiState.jarvisState)

            Spacer(modifier = Modifier.height(12.dp))

            MicButton(
                state = uiState.jarvisState,
                enabled = micPermissionGranted && uiState.micAvailable,
                onClick = {
                    if (!micPermissionGranted) {
                        onRequestMicPermission()
                    } else {
                        viewModel.onMicTapped()
                    }
                }
            )

            if (!micPermissionGranted) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Microphone permission required — tap the mic to grant it",
                    color = JarvisError,
                    fontSize = 12.sp
                )
            } else if (!uiState.micAvailable) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Speech recognition isn't available on this device",
                    color = JarvisError,
                    fontSize = 12.sp
                )
            }
        }
    }
}

@Composable
private fun Header() {
    Column {
        Text(
            text = "JARVIS",
            color = JarvisAccent,
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.headlineMedium
        )
        Text(
            text = "Voice-controlled UI assistant",
            color = JarvisTextSecondary,
            fontSize = 13.sp
        )
    }
}

@Composable
private fun StatusRow(
    accessibilityEnabled: Boolean,
    onOpenAccessibilitySettings: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = JarvisSurface),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (accessibilityEnabled) Icons.Filled.CheckCircle else Icons.Filled.Error,
                    contentDescription = null,
                    tint = if (accessibilityEnabled) JarvisAccent else JarvisError,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = "Accessibility Service",
                        color = JarvisTextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = if (accessibilityEnabled) "Enabled — Jarvis can control the screen" else "Disabled — required for click/tap commands",
                        color = JarvisTextSecondary,
                        fontSize = 11.sp
                    )
                }
            }

            if (!accessibilityEnabled) {
                Button(
                    onClick = onOpenAccessibilitySettings,
                    colors = ButtonDefaults.buttonColors(containerColor = JarvisAccentDim),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Settings,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = "Enable", fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
private fun TranscriptLog(
    entries: List<TranscriptEntry>,
    listState: androidx.compose.foundation.lazy.LazyListState,
    modifier: Modifier = Modifier
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = Color(0xFF0D1218)),
        shape = RoundedCornerShape(12.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, JarvisAccentDim.copy(alpha = 0.3f)),
        modifier = modifier.fillMaxWidth()
    ) {
        if (entries.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
                Text(
                    text = "Tap the mic and say something like\n\"open settings\", \"click continue\", or \"tap 500 900\"",
                    color = JarvisTextSecondary,
                    fontSize = 13.sp
                )
            }
        } else {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(entries, key = { it.id }) { entry ->
                    TranscriptRow(entry)
                }
            }
        }
    }
}

@Composable
private fun TranscriptRow(entry: TranscriptEntry) {
    val statusColor = if (entry.success) JarvisAccent else JarvisError
    Column {
        Text(
            text = "[Speech Captured] -> \"${entry.speechCaptured}\"",
            color = JarvisTextPrimary,
            fontSize = 12.sp,
            style = MaterialTheme.typography.bodySmall
        )
        Text(
            text = "[Intent Parsed]    -> ${entry.intentParsed}",
            color = JarvisTextSecondary,
            fontSize = 12.sp,
            style = MaterialTheme.typography.bodySmall
        )
        Text(
            text = "[Action Executed]  -> ${entry.actionExecuted}",
            color = statusColor,
            fontSize = 12.sp,
            style = MaterialTheme.typography.bodySmall
        )
    }
}

@Composable
private fun StateLabel(state: JarvisState) {
    val label = when (state) {
        JarvisState.IDLE -> "Tap to speak"
        JarvisState.LISTENING -> "Listening..."
        JarvisState.PROCESSING -> "Processing..."
        JarvisState.EXECUTING -> "Executing..."
    }
    val color = when (state) {
        JarvisState.IDLE -> JarvisTextSecondary
        JarvisState.LISTENING -> JarvisAccent
        JarvisState.PROCESSING -> Color(0xFFFFC107)
        JarvisState.EXECUTING -> Color(0xFF69F0AE)
    }
    Text(text = label, color = color, fontSize = 14.sp, fontWeight = FontWeight.Medium)
}

@Composable
private fun MicButton(
    state: JarvisState,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val targetColor = when {
        !enabled -> JarvisTextSecondary
        state == JarvisState.LISTENING -> JarvisAccent
        state == JarvisState.PROCESSING -> Color(0xFFFFC107)
        state == JarvisState.EXECUTING -> Color(0xFF69F0AE)
        else -> JarvisAccentDim
    }
    val animatedColor by animateColorAsState(targetValue = targetColor, label = "micColor")

    val infiniteTransition = rememberInfiniteTransition(label = "micPulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = if (state == JarvisState.LISTENING) 1.15f else 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 700),
            repeatMode = RepeatMode.Reverse
        ),
        label = "micPulseScale"
    )

    Surface(
        shape = CircleShape,
        color = JarvisSurface,
        border = androidx.compose.foundation.BorderStroke(3.dp, animatedColor),
        modifier = Modifier
            .size(84.dp)
            .scale(if (state == JarvisState.LISTENING) pulseScale else 1f)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    Modifier.background(Color.Transparent)
                ),
            contentAlignment = Alignment.Center
        ) {
            androidx.compose.material3.IconButton(onClick = onClick, modifier = Modifier.fillMaxSize()) {
                Icon(
                    imageVector = if (enabled) Icons.Filled.Mic else Icons.Filled.MicOff,
                    contentDescription = "Toggle listening",
                    tint = animatedColor,
                    modifier = Modifier.size(34.dp)
                )
            }
        }
    }
}
