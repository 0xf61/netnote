package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.audio.VoiceRecordingState
import com.example.ui.components.DotMatrixWaveform
import com.example.ui.components.StatusLedPill
import com.example.ui.theme.NothingRed
import com.example.ui.theme.PhosphorGreen

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoiceCaptureSheet(
    recordingState: VoiceRecordingState,
    onStartRecording: () -> Unit,
    onStopRecording: () -> Unit,
    onStartDictation: ((String) -> Unit) -> Unit,
    onStopDictation: () -> Unit,
    onSaveVoiceNote: (transcript: String, audioFileName: String?, durationSec: Int, formatWithAi: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var hasAudioPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        )
    }
    var pendingAction by remember { mutableStateOf<String?>(null) }
    var transcriptDraft by remember { mutableStateOf("") }
    var formatWithAi by remember { mutableStateOf(true) }

    LaunchedEffect(recordingState.liveTranscript) {
        if (recordingState.liveTranscript.isNotBlank()) {
            transcriptDraft = recordingState.liveTranscript
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasAudioPermission = granted
        if (granted) {
            when (pendingAction) {
                "RECORD" -> onStartRecording()
                "DICTATE" -> onStartDictation { text ->
                    transcriptDraft = if (transcriptDraft.isBlank()) text else "$transcriptDraft $text"
                }
            }
        }
        pendingAction = null
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                StatusLedPill(
                    label = if (recordingState.isRecording) "REC // %02d:%02d".format(
                        recordingState.elapsedSeconds / 60,
                        recordingState.elapsedSeconds % 60
                    ) else "SESLİ NOT",
                    dotColor = if (recordingState.isRecording) NothingRed else PhosphorGreen
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = "Kapat")
                }
            }

            // Live Nothing OS Dot-Matrix Waveform Visualizer
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.background,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    DotMatrixWaveform(
                        amplitudes = recordingState.amplitudeHistory,
                        isRecording = recordingState.isRecording
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = recordingState.error ?: recordingState.speechHint ?: "Mikrofon veya çevrimdışı dikte ile hızlıca kaydedin",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (recordingState.error != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Record Audio & Live Offline Dictation Controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = {
                        if (recordingState.isRecording) {
                            onStopRecording()
                        } else if (hasAudioPermission) {
                            onStartRecording()
                        } else {
                            pendingAction = "RECORD"
                            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp)
                        .testTag("voice_record_toggle"),
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (recordingState.isRecording) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.primary,
                        contentColor = if (recordingState.isRecording) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Icon(
                        imageVector = if (recordingState.isRecording) Icons.Filled.Stop else Icons.Filled.Mic,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (recordingState.isRecording) "DURDUR" else "SES KAYDET",
                        style = MaterialTheme.typography.labelLarge
                    )
                }

                OutlinedButton(
                    onClick = {
                        if (hasAudioPermission) {
                            onStartDictation { text ->
                                transcriptDraft = if (transcriptDraft.isBlank()) text else "$transcriptDraft\n$text"
                            }
                        } else {
                            pendingAction = "DICTATE"
                            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp)
                        .testTag("voice_dictate_button"),
                    shape = CircleShape,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Icon(Icons.Filled.RecordVoiceOver, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("DİKTE ET", style = MaterialTheme.typography.labelLarge)
                }
            }

            OutlinedTextField(
                value = transcriptDraft,
                onValueChange = { transcriptDraft = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("voice_transcript_input"),
                minLines = 3,
                maxLines = 5,
                shape = RoundedCornerShape(14.dp),
                placeholder = {
                    Text(
                        "Dikte metni veya sesli not açıklaması...",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            )

            // Offline Local AI Structuring Toggle
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.background,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        Column {
                            Text("Yerel AI ile Markdown & Görev Çıkar", style = MaterialTheme.typography.bodyMedium)
                            Text("Çevrimdışı başlık, madde ve #etiket üretir", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Switch(checked = formatWithAi, onCheckedChange = { formatWithAi = it })
                }
            }

            Button(
                onClick = {
                    if (recordingState.isRecording) {
                        onStopRecording()
                    }
                    onStopDictation()
                    onSaveVoiceNote(
                        transcriptDraft,
                        recordingState.recordedFileName,
                        recordingState.elapsedSeconds,
                        formatWithAi
                    )
                },
                enabled = transcriptDraft.isNotBlank() || recordingState.recordedFileName != null || recordingState.isRecording,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("voice_save_button"),
                shape = CircleShape
            ) {
                Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("ŞİFRELE VE KASAYA KAYDET", style = MaterialTheme.typography.labelLarge)
            }

            Spacer(modifier = Modifier.height(6.dp))
        }
    }
}
