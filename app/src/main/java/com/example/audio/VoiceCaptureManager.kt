package com.example.audio

import android.content.Context
import android.content.Intent
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale
import java.util.UUID

data class VoiceRecordingState(
    val isRecording: Boolean = false,
    val elapsedSeconds: Int = 0,
    val amplitudeHistory: List<Float> = List(28) { 0.08f },
    val liveTranscript: String = "",
    val speechHint: String? = null,
    val recordedFileName: String? = null,
    val error: String? = null
)

data class AudioPlaybackState(
    val playingFileName: String? = null,
    val isPlaying: Boolean = false,
    val progressFraction: Float = 0f,
    val currentSeconds: Int = 0,
    val totalSeconds: Int = 0
)

/**
 * Manages local private-storage audio recording (MediaRecorder), live dot-matrix amplitude sampling,
 * audio playback (MediaPlayer), and offline-preferring speech-to-text dictation (SpeechRecognizer).
 */
class VoiceCaptureManager(
    private val context: Context,
    private val scope: CoroutineScope
) {
    private val voiceDir: File by lazy {
        File(context.filesDir, "voice_notes").apply { mkdirs() }
    }

    private var mediaRecorder: MediaRecorder? = null
    private var mediaPlayer: MediaPlayer? = null
    private var speechRecognizer: SpeechRecognizer? = null
    private var meterJob: Job? = null
    private var playbackJob: Job? = null
    private var activeFileName: String? = null
    private var recordStartMs: Long = 0L

    private val _recordingState = MutableStateFlow(VoiceRecordingState())
    val recordingState: StateFlow<VoiceRecordingState> = _recordingState.asStateFlow()

    private val _playbackState = MutableStateFlow(AudioPlaybackState())
    val playbackState: StateFlow<AudioPlaybackState> = _playbackState.asStateFlow()

    fun getAudioFile(fileName: String): File = File(voiceDir, fileName)

    fun startRecording() {
        stopPlayback()
        releaseRecorder()

        val fileName = "vn_${UUID.randomUUID().toString().take(8)}.m4a"
        val outFile = File(voiceDir, fileName)

        try {
            val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            recorder.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioEncodingBitRate(96_000)
                setAudioSamplingRate(44_100)
                setOutputFile(outFile.absolutePath)
                prepare()
                start()
            }
            mediaRecorder = recorder
            activeFileName = fileName
            recordStartMs = System.currentTimeMillis()

            _recordingState.value = VoiceRecordingState(
                isRecording = true,
                elapsedSeconds = 0,
                amplitudeHistory = List(28) { 0.1f },
                liveTranscript = "",
                speechHint = "Ses kaydediliyor...",
                recordedFileName = null,
                error = null
            )

            meterJob = scope.launch(Dispatchers.Main) {
                while (isActive && mediaRecorder != null) {
                    val amp = try {
                        val raw = mediaRecorder?.maxAmplitude ?: 0
                        (raw / 28000f).coerceIn(0.08f, 1.0f)
                    } catch (_: Exception) {
                        0.1f
                    }
                    val elapsed = ((System.currentTimeMillis() - recordStartMs) / 1000L).toInt()
                    val current = _recordingState.value
                    _recordingState.value = current.copy(
                        elapsedSeconds = elapsed,
                        amplitudeHistory = (current.amplitudeHistory.drop(1) + amp)
                    )
                    delay(120L)
                }
            }
        } catch (e: Exception) {
            releaseRecorder()
            _recordingState.value = _recordingState.value.copy(
                isRecording = false,
                error = "Mikrofon başlatılamadı: ${e.localizedMessage ?: "Bilinmeyen hata"}"
            )
        }
    }

    fun stopRecording(): Pair<String?, Int> {
        meterJob?.cancel()
        meterJob = null
        val fileName = activeFileName
        val duration = ((System.currentTimeMillis() - recordStartMs) / 1000L).toInt().coerceAtLeast(1)
        try {
            mediaRecorder?.stop()
        } catch (_: Exception) {
            // Short recording stop can throw RuntimeException
        } finally {
            releaseRecorder()
        }
        val exists = fileName != null && File(voiceDir, fileName).let { it.exists() && it.length() > 0 }
        val finalName = if (exists) fileName else null
        _recordingState.value = _recordingState.value.copy(
            isRecording = false,
            recordedFileName = finalName,
            elapsedSeconds = if (finalName != null) duration else 0,
            speechHint = if (finalName != null) "Kayıt hazır (${duration}s)" else null
        )
        return finalName to if (finalName != null) duration else 0
    }

    /**
     * Starts offline-preferred on-device SpeechRecognizer dictation into text.
     */
    fun startLiveDictation(onPartialOrFinalText: (String) -> Unit) {
        stopDictation()
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            _recordingState.value = _recordingState.value.copy(
                speechHint = "Bu cihazda çevrimdışı konuşma tanıma servisi yüklü değil. Ses kaydı çalışır."
            )
            return
        }
        try {
            val recognizer = SpeechRecognizer.createSpeechRecognizer(context)
            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    _recordingState.value = _recordingState.value.copy(speechHint = "Dinleniyor (çevrimdışı öncelikli)...")
                }

                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {
                    val norm = ((rmsdB + 2f) / 12f).coerceIn(0.08f, 1f)
                    val cur = _recordingState.value
                    _recordingState.value = cur.copy(amplitudeHistory = cur.amplitudeHistory.drop(1) + norm)
                }

                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {
                    _recordingState.value = _recordingState.value.copy(speechHint = "Metne dönüştürülüyor...")
                }

                override fun onError(error: Int) {
                    val msg = when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH -> "Konuşma algılanamadı."
                        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                            "Çevrimdışı dil paketi yok. Ses kaydını kullanabilirsiniz."
                        else -> "Dikte duraklatıldı (kod $error)."
                    }
                    _recordingState.value = _recordingState.value.copy(speechHint = msg)
                }

                override fun onResults(results: Bundle?) {
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val best = matches?.firstOrNull().orEmpty().trim()
                    if (best.isNotEmpty()) {
                        _recordingState.value = _recordingState.value.copy(
                            liveTranscript = best,
                            speechHint = "Dikte tamamlandı"
                        )
                        onPartialOrFinalText(best)
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val partial = partialResults
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull().orEmpty().trim()
                    if (partial.isNotEmpty()) {
                        _recordingState.value = _recordingState.value.copy(liveTranscript = partial)
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) {}
            })

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.forLanguageTag("tr-TR").toLanguageTag())
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            }
            speechRecognizer = recognizer
            recognizer.startListening(intent)
        } catch (_: Exception) {
            _recordingState.value = _recordingState.value.copy(
                speechHint = "Konuşma tanıma başlatılamadı."
            )
        }
    }

    fun stopDictation() {
        try {
            speechRecognizer?.stopListening()
            speechRecognizer?.destroy()
        } catch (_: Exception) {
        } finally {
            speechRecognizer = null
        }
    }

    fun togglePlayback(fileName: String) {
        val current = _playbackState.value
        if (current.playingFileName == fileName && current.isPlaying) {
            stopPlayback()
            return
        }
        stopPlayback()
        val file = File(voiceDir, fileName)
        if (!file.exists()) return
        try {
            val player = MediaPlayer().apply {
                setDataSource(file.absolutePath)
                prepare()
                start()
            }
            mediaPlayer = player
            val totalSec = (player.duration / 1000).coerceAtLeast(1)
            _playbackState.value = AudioPlaybackState(
                playingFileName = fileName,
                isPlaying = true,
                progressFraction = 0f,
                currentSeconds = 0,
                totalSeconds = totalSec
            )
            player.setOnCompletionListener {
                stopPlayback()
            }
            playbackJob = scope.launch(Dispatchers.Main) {
                while (isActive && mediaPlayer != null) {
                    val p = mediaPlayer ?: break
                    if (!p.isPlaying) break
                    val posMs = p.currentPosition
                    val durMs = p.duration.coerceAtLeast(1)
                    _playbackState.value = _playbackState.value.copy(
                        progressFraction = (posMs.toFloat() / durMs).coerceIn(0f, 1f),
                        currentSeconds = posMs / 1000
                    )
                    delay(150L)
                }
            }
        } catch (_: Exception) {
            stopPlayback()
        }
    }

    fun stopPlayback() {
        playbackJob?.cancel()
        playbackJob = null
        try {
            mediaPlayer?.stop()
            mediaPlayer?.release()
        } catch (_: Exception) {
        } finally {
            mediaPlayer = null
        }
        _playbackState.value = AudioPlaybackState()
    }

    fun resetRecordingState() {
        _recordingState.value = VoiceRecordingState()
    }

    private fun releaseRecorder() {
        try {
            mediaRecorder?.release()
        } catch (_: Exception) {
        } finally {
            mediaRecorder = null
        }
    }

    fun destroy() {
        stopRecording()
        stopDictation()
        stopPlayback()
    }
}
