package com.jio.franklin.voice

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.jio.franklin.ui.components.FranklinPillButton
import com.jio.franklin.ui.components.FranklinStatusPill
import com.jio.franklin.ui.icons.FranklinIcons
import com.jio.franklin.ui.theme.FranklinTheme
import com.jio.franklin.ui.theme.FranklinTvTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale

data class VoiceUiState(
    val listening: Boolean = true,
    val transcript: String = "",
    val response: String = "",
)

/**
 * Exact Jetpack Compose for TV implementation of Paper `05 · Gemini Voice Overlay`
 * (`Listening` floating pill + `Response` floating card).
 */
class VoiceOverlayActivity : ComponentActivity() {

    private var recognizer: SpeechRecognizer? = null
    private val uiState = MutableStateFlow(VoiceUiState())

    private val audioPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startListening() else showFallbackReady()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            FranklinTvTheme {
                val state by uiState.collectAsStateWithLifecycle()
                VoiceOverlayScreen(
                    state = state,
                    onOpenSettings = {
                        runCatching { startActivity(Intent("com.jio.franklin.action.SETTINGS")) }
                        finish()
                    },
                    onOpenPairRemote = {
                        runCatching { startActivity(Intent("com.jio.franklin.action.PAIR_REMOTE")) }
                        finish()
                    },
                    onDismiss = { finish() },
                )
            }
        }

        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            startListening()
        } else {
            audioPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    private fun startListening() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            showFallbackReady()
            return
        }
        recognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) = Unit
                override fun onBeginningOfSpeech() = Unit
                override fun onRmsChanged(rmsdB: Float) = Unit
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEndOfSpeech() = Unit
                override fun onEvent(eventType: Int, params: Bundle?) = Unit

                override fun onPartialResults(partialResults: Bundle?) {
                    val text = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                    if (!text.isNullOrBlank()) {
                        uiState.update { it.copy(transcript = text) }
                    }
                }

                override fun onResults(results: Bundle?) {
                    val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                    handleSpokenCommand(spoken)
                }

                override fun onError(error: Int) {
                    showFallbackReady()
                }
            })
        }

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        }
        runCatching { recognizer?.startListening(intent) }.onFailure { showFallbackReady() }
    }

    private fun handleSpokenCommand(spoken: String) {
        val lower = spoken.lowercase(Locale.US)
        val reply = when {
            "setting" in lower -> "Opening TV Settings on your Jio JHSD200."
            "pair" in lower || "remote" in lower || "bluetooth" in lower ->
                "Ready to pair a Bluetooth remote or accessory."
            spoken.isBlank() -> "Try saying \"Open Settings\" or \"Pair Bluetooth remote\"."
            else -> "Heard \"$spoken\". Choose an action below or press Back to dismiss."
        }
        uiState.update {
            it.copy(
                listening = false,
                transcript = spoken.ifBlank { "Voice Assistant" },
                response = reply,
            )
        }
    }

    private fun showFallbackReady() {
        uiState.update {
            it.copy(
                listening = false,
                transcript = "Voice Ready",
                response = "Speak with your Jio BLE Remote mic or choose a quick TV action below.",
            )
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        runCatching { recognizer?.destroy() }
        recognizer = null
    }
}

@Composable
private fun VoiceOverlayScreen(
    state: VoiceUiState,
    onOpenSettings: () -> Unit,
    onOpenPairRemote: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = FranklinTheme.colors
    val glowBrush = Brush.horizontalGradient(
        listOf(
            Color(0xFF7AA8FF),
            Color(0xFFA78BFA),
            Color(0xFF7AA8FF),
        )
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x66000000))
            .padding(bottom = 36.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        if (state.listening) {
            // Listening floating pill (Paper `1FN-0`)
            Row(
                modifier = Modifier
                    .width(500.dp)
                    .height(56.dp)
                    .clip(CircleShape)
                    .background(colors.surfaceContainerLow.copy(alpha = 0.96f))
                    .border(1.2.dp, glowBrush, CircleShape)
                    .padding(horizontal = 22.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = FranklinIcons.Sparkles,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = colors.secondary,
                    )
                    Icon(
                        imageVector = FranklinIcons.Mic,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = colors.onSurfaceVariant,
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = state.transcript.ifBlank { "Listening..." },
                        style = FranklinTheme.typography.rowTitleFocused,
                        color = colors.onSurface,
                    )
                    VoiceWaveformBars()
                }

                Text(
                    text = "BACK TO CANCEL",
                    style = FranklinTheme.typography.monoTag,
                    color = colors.onSurfaceMuted,
                )
            }
        } else {
            // Response floating card (Paper `1FO-0`)
            Column(
                modifier = Modifier
                    .width(620.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(colors.surfaceContainerLow.copy(alpha = 0.96f))
                    .border(1.2.dp, glowBrush, RoundedCornerShape(24.dp))
                    .padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = FranklinIcons.Sparkles,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = colors.secondary,
                        )
                        Text(
                            text = "\"${state.transcript}\"",
                            style = FranklinTheme.typography.body,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    FranklinStatusPill(
                        text = "GEMINI LIVE",
                        dotColor = colors.secondary,
                        containerColor = colors.infoSurface,
                        contentColor = colors.secondary,
                    )
                }

                Text(
                    text = state.response,
                    style = FranklinTheme.typography.rowTitleFocused,
                    color = colors.onSurface,
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FranklinPillButton(
                            text = "Settings",
                            leadingIcon = FranklinIcons.Settings,
                            emphasized = true,
                            height = 38.dp,
                            onClick = onOpenSettings,
                        )
                        FranklinPillButton(
                            text = "Pair Remote",
                            leadingIcon = FranklinIcons.Bluetooth,
                            height = 38.dp,
                            onClick = onOpenPairRemote,
                        )
                        FranklinPillButton(
                            text = "Dismiss",
                            leadingIcon = FranklinIcons.Close,
                            height = 38.dp,
                            onClick = onDismiss,
                        )
                    }
                    Text(
                        text = "OK SELECT · BACK",
                        style = FranklinTheme.typography.monoTag,
                        color = colors.onSurfaceMuted,
                    )
                }
            }
        }
    }
}

@Composable
private fun VoiceWaveformBars() {
    val infinite = rememberInfiniteTransition(label = "voiceWave")
    val barHeights = listOf(0, 180, 360, 540).map { delayMs ->
        infinite.animateFloat(
            initialValue = 6f,
            targetValue = 18f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 520, delayMillis = delayMs, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "bar$delayMs",
        )
    }
    Row(
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        barHeights.forEachIndexed { idx, h ->
            val tint = if (idx % 2 == 0) Color(0xFF7AA8FF) else Color(0xFFA78BFA)
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(h.value.dp)
                    .clip(CircleShape)
                    .background(tint),
            )
        }
    }
}
