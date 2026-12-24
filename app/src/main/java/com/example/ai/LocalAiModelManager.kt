package com.example.ai

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

data class LocalAiModelSpec(
    val id: String,
    val name: String,
    val subtitle: String,
    val quantization: String,
    val expectedSizeMb: Int,
    val fileName: String,
    val downloadUrl: String,
    val isBuiltIn: Boolean = false
)

enum class ModelDownloadStatus {
    NOT_DOWNLOADED,
    DOWNLOADING,
    DOWNLOADED,
    ERROR
}

data class LocalAiModelRuntime(
    val spec: LocalAiModelSpec,
    val status: ModelDownloadStatus = ModelDownloadStatus.NOT_DOWNLOADED,
    val progress: Float = 0f,
    val downloadedMb: Float = 0f,
    val totalMb: Float = spec.expectedSizeMb.toFloat(),
    val errorMessage: String? = null
)

/**
 * Manages real on-device quantized GGUF Local AI model downloads (`filesDir/ai_models/`)
 * with streaming progress, redirect handling, GGUF header verification, cancellation, and storage cleanup.
 */
class LocalAiModelManager(
    private val context: Context,
    private val scope: CoroutineScope
) {
    companion object {
        const val BUILTIN_MODEL_ID = "builtin-heuristic"

        val catalog: List<LocalAiModelSpec> = listOf(
            LocalAiModelSpec(
                id = BUILTIN_MODEL_ID,
                name = "NetNot Yerel AI v2",
                subtitle = "Yapılandırılmış TR/EN görev, fatura & takvim çıkarımı + ML Kit OCR",
                quantization = "ON-DEVICE",
                expectedSizeMb = 0,
                fileName = "",
                downloadUrl = "",
                isBuiltIn = true
            ),
            LocalAiModelSpec(
                id = "smollm2-135m-q4",
                name = "SmolLM2 135M Instruct",
                subtitle = "Ultra hafif çevrimdışı GGUF modeli · düşük RAM tüketimi",
                quantization = "Q4_K_M · GGUF",
                expectedSizeMb = 105,
                fileName = "SmolLM2-135M-Instruct-Q4_K_M.gguf",
                downloadUrl = "https://huggingface.co/bartowski/SmolLM2-135M-Instruct-GGUF/resolve/main/SmolLM2-135M-Instruct-Q4_K_M.gguf"
            ),
            LocalAiModelSpec(
                id = "smollm2-360m-q4",
                name = "SmolLM2 360M Instruct",
                subtitle = "Hız ve kalite dengeli yerel özetleme & not yapılandırma",
                quantization = "Q4_K_M · GGUF",
                expectedSizeMb = 271,
                fileName = "SmolLM2-360M-Instruct-Q4_K_M.gguf",
                downloadUrl = "https://huggingface.co/bartowski/SmolLM2-360M-Instruct-GGUF/resolve/main/SmolLM2-360M-Instruct-Q4_K_M.gguf"
            ),
            LocalAiModelSpec(
                id = "qwen25-05b-q4",
                name = "Qwen 2.5 0.5B Instruct",
                subtitle = "Güçlü Türkçe & İngilizce anlama, görev ve takvim çıkarımı",
                quantization = "Q4_K_M · GGUF",
                expectedSizeMb = 398,
                fileName = "qwen2.5-0.5b-instruct-q4_k_m.gguf",
                downloadUrl = "https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF/resolve/main/qwen2.5-0.5b-instruct-q4_k_m.gguf"
            )
        )
    }

    private val modelsDir: File = File(context.filesDir, "ai_models").apply { mkdirs() }
    private val activeJobs = mutableMapOf<String, Job>()

    private val _models = MutableStateFlow<List<LocalAiModelRuntime>>(scanInstalledModels())
    val models: StateFlow<List<LocalAiModelRuntime>> = _models.asStateFlow()

    fun refresh() {
        _models.value = scanInstalledModels()
    }

    fun isModelDownloaded(modelId: String): Boolean {
        val spec = catalog.firstOrNull { it.id == modelId } ?: return false
        if (spec.isBuiltIn) return true
        val file = File(modelsDir, spec.fileName)
        return file.exists() && file.length() > 1024 * 64
    }

    fun getTotalStorageUsedMb(): Float {
        val bytes = modelsDir.listFiles()?.sumOf { if (it.isFile) it.length() else 0L } ?: 0L
        return bytes / (1024f * 1024f)
    }

    private fun scanInstalledModels(): List<LocalAiModelRuntime> {
        return catalog.map { spec ->
            if (spec.isBuiltIn) {
                LocalAiModelRuntime(spec = spec, status = ModelDownloadStatus.DOWNLOADED, progress = 1f)
            } else {
                val file = File(modelsDir, spec.fileName)
                if (file.exists() && file.length() > 1024 * 64) {
                    val mb = file.length() / (1024f * 1024f)
                    LocalAiModelRuntime(
                        spec = spec,
                        status = ModelDownloadStatus.DOWNLOADED,
                        progress = 1f,
                        downloadedMb = mb,
                        totalMb = mb
                    )
                } else {
                    LocalAiModelRuntime(spec = spec, status = ModelDownloadStatus.NOT_DOWNLOADED)
                }
            }
        }
    }

    fun startDownload(modelId: String, onFinished: (Boolean, String) -> Unit = { _, _ -> }) {
        val spec = catalog.firstOrNull { it.id == modelId } ?: return
        if (spec.isBuiltIn || activeJobs[modelId]?.isActive == true) return

        updateModel(modelId) {
            it.copy(
                status = ModelDownloadStatus.DOWNLOADING,
                progress = 0f,
                downloadedMb = 0f,
                errorMessage = null
            )
        }

        val job = scope.launch(Dispatchers.IO) {
            val tempFile = File(modelsDir, "${spec.fileName}.part")
            val finalFile = File(modelsDir, spec.fileName)
            var conn: HttpURLConnection? = null
            try {
                conn = openFollowingRedirects(spec.downloadUrl)
                val code = conn.responseCode
                if (code !in 200..299) {
                    throw IllegalStateException("Sunucu yanıtı: HTTP $code")
                }
                val contentLength = conn.contentLengthLong.takeIf { it > 0L }
                    ?: (spec.expectedSizeMb * 1024L * 1024L)
                val totalMb = contentLength / (1024f * 1024f)

                conn.inputStream.use { input ->
                    FileOutputStream(tempFile).use { output ->
                        val buffer = ByteArray(32 * 1024)
                        var downloaded = 0L
                        var lastUiUpdate = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            val now = System.currentTimeMillis()
                            if (now - lastUiUpdate > 180L) {
                                lastUiUpdate = now
                                val pct = (downloaded.toFloat() / contentLength.toFloat()).coerceIn(0f, 0.99f)
                                updateModel(modelId) {
                                    it.copy(
                                        status = ModelDownloadStatus.DOWNLOADING,
                                        progress = pct,
                                        downloadedMb = downloaded / (1024f * 1024f),
                                        totalMb = totalMb
                                    )
                                }
                            }
                        }
                        output.flush()
                    }
                }

                // Validate GGUF magic bytes ("GGUF") to ensure genuine model file
                val header = ByteArray(4)
                tempFile.inputStream().use { it.read(header) }
                val magic = String(header, Charsets.US_ASCII)
                if (magic != "GGUF") {
                    tempFile.delete()
                    throw IllegalStateException("Geçersiz model dosyası (GGUF başlığı doğrulanamadı)")
                }

                if (finalFile.exists()) finalFile.delete()
                tempFile.renameTo(finalFile)
                val finalMb = finalFile.length() / (1024f * 1024f)
                updateModel(modelId) {
                    it.copy(
                        status = ModelDownloadStatus.DOWNLOADED,
                        progress = 1f,
                        downloadedMb = finalMb,
                        totalMb = finalMb,
                        errorMessage = null
                    )
                }
                withContext(Dispatchers.Main) {
                    onFinished(true, "${spec.name} cihazınıza indirildi (${"%.1f".format(finalMb)} MB)")
                }
            } catch (ce: CancellationException) {
                tempFile.delete()
                updateModel(modelId) {
                    it.copy(status = ModelDownloadStatus.NOT_DOWNLOADED, progress = 0f, downloadedMb = 0f)
                }
                throw ce
            } catch (e: Exception) {
                tempFile.delete()
                val msg = e.localizedMessage ?: "İndirme başarısız (internet bağlantınızı kontrol edin)"
                updateModel(modelId) {
                    it.copy(status = ModelDownloadStatus.ERROR, errorMessage = msg)
                }
                withContext(Dispatchers.Main) {
                    onFinished(false, msg)
                }
            } finally {
                conn?.disconnect()
                activeJobs.remove(modelId)
            }
        }
        activeJobs[modelId] = job
    }

    fun cancelDownload(modelId: String) {
        activeJobs[modelId]?.cancel()
        activeJobs.remove(modelId)
    }

    fun deleteModel(modelId: String) {
        cancelDownload(modelId)
        val spec = catalog.firstOrNull { it.id == modelId } ?: return
        if (spec.isBuiltIn) return
        File(modelsDir, spec.fileName).delete()
        File(modelsDir, "${spec.fileName}.part").delete()
        updateModel(modelId) {
            it.copy(
                status = ModelDownloadStatus.NOT_DOWNLOADED,
                progress = 0f,
                downloadedMb = 0f,
                totalMb = spec.expectedSizeMb.toFloat(),
                errorMessage = null
            )
        }
    }

    private fun openFollowingRedirects(urlStr: String, maxHops: Int = 5): HttpURLConnection {
        var currentUrl = urlStr
        repeat(maxHops) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 30_000
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", "NetNot-Android/3.0")
            }
            val code = conn.responseCode
            if (code in listOf(301, 302, 303, 307, 308)) {
                val loc = conn.getHeaderField("Location") ?: return conn
                conn.disconnect()
                currentUrl = URL(URL(currentUrl), loc).toString()
            } else {
                return conn
            }
        }
        error("Çok fazla yönlendirme")
    }

    private fun updateModel(modelId: String, transform: (LocalAiModelRuntime) -> LocalAiModelRuntime) {
        _models.value = _models.value.map { if (it.spec.id == modelId) transform(it) else it }
    }
}
