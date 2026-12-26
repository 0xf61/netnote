package com.example.ai

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicLong

enum class LocalAiModelFormat {
    BUILTIN,
    GGUF,
    MEDIAPIPE_TASK
}

data class LocalAiModelSpec(
    val id: String,
    val name: String,
    val subtitle: String,
    val quantization: String,
    val expectedSizeMb: Int,
    val fileName: String,
    val downloadUrl: String,
    val isBuiltIn: Boolean = false,
    val format: LocalAiModelFormat = LocalAiModelFormat.GGUF,
    val supportsVision: Boolean = false,
    val isCustomImport: Boolean = false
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
 * Manages real on-device Local AI & Multimodal VLM model downloads (`filesDir/ai_models/`):
 * - MediaPipe `.task` Multimodal Vision-Language Models (Gemma 3n E2B / E4B + local `.task` import)
 * - Quantized GGUF text models
 * - Streaming progress, redirect handling, binary header verification (PK/TFL3/GGUF),
 *   cancellation, and clean storage management.
 */
class LocalAiModelManager(
    private val context: Context,
    private val scope: CoroutineScope
) {
    companion object {
        const val BUILTIN_MODEL_ID = "builtin-heuristic"
        const val GEMMA_3N_E2B_VLM_ID = "gemma-3n-e2b-vlm"
        const val GEMMA_3N_E4B_VLM_ID = "gemma-3n-e4b-vlm"
        const val CUSTOM_VLM_ID = "custom-vlm-task"

        val catalog: List<LocalAiModelSpec> = listOf(
            LocalAiModelSpec(
                id = BUILTIN_MODEL_ID,
                name = "NetNot Yerel AI v2",
                subtitle = "Hızlı yerleşik TR/EN görev, kart & belge çıkarımı + ML Kit OCR",
                quantization = "ON-DEVICE",
                expectedSizeMb = 0,
                fileName = "",
                downloadUrl = "",
                isBuiltIn = true,
                format = LocalAiModelFormat.BUILTIN,
                supportsVision = false
            ),
            LocalAiModelSpec(
                id = GEMMA_3N_E2B_VLM_ID,
                name = "Gemma 3n E2B Vision (VLM)",
                subtitle = "Gerçek yerel görsel anlama: kart, tablo, ikon, belge & Türkçe JSON çıkarımı",
                quantization = "INT4 · VLM .task",
                expectedSizeMb = 3136,
                fileName = "gemma-3n-E2B-it-int4.task",
                downloadUrl = "https://huggingface.co/sitatech/waico-models/resolve/main/gemma-3n-E2B-it-int4.task",
                format = LocalAiModelFormat.MEDIAPIPE_TASK,
                supportsVision = true
            ),
            LocalAiModelSpec(
                id = GEMMA_3N_E4B_VLM_ID,
                name = "Gemma 3n E4B Vision (Pro VLM)",
                subtitle = "Yüksek doğruluklu yerel görsel yorumlama (8GB+ RAM cihazlar için)",
                quantization = "INT4 · VLM .task",
                expectedSizeMb = 4405,
                fileName = "gemma-3n-E4B-it-int4.task",
                downloadUrl = "https://huggingface.co/mannyf/gemma-3n-E4B-it-int4.task/resolve/main/gemma-3n-E4B-it-int4.task",
                format = LocalAiModelFormat.MEDIAPIPE_TASK,
                supportsVision = true
            ),
            LocalAiModelSpec(
                id = CUSTOM_VLM_ID,
                name = "Özel Yerel VLM (.task)",
                subtitle = "Cihazda hazır bulunan herhangi bir MediaPipe VLM .task dosyasını içe aktar",
                quantization = "LOCAL · VLM .task",
                expectedSizeMb = 0,
                fileName = "custom-vlm.task",
                downloadUrl = "",
                format = LocalAiModelFormat.MEDIAPIPE_TASK,
                supportsVision = true,
                isCustomImport = true
            ),
            LocalAiModelSpec(
                id = "smollm2-360m-q4",
                name = "SmolLM2 360M Instruct",
                subtitle = "Hız ve kalite dengeli yerel metin özetleme modeli",
                quantization = "Q4_K_M · GGUF",
                expectedSizeMb = 271,
                fileName = "SmolLM2-360M-Instruct-Q4_K_M.gguf",
                downloadUrl = "https://huggingface.co/bartowski/SmolLM2-360M-Instruct-GGUF/resolve/main/SmolLM2-360M-Instruct-Q4_K_M.gguf",
                format = LocalAiModelFormat.GGUF,
                supportsVision = false
            ),
            LocalAiModelSpec(
                id = "qwen25-05b-q4",
                name = "Qwen 2.5 0.5B Instruct",
                subtitle = "Güçlü Türkçe & İngilizce metin anlama modeli",
                quantization = "Q4_K_M · GGUF",
                expectedSizeMb = 398,
                fileName = "qwen2.5-0.5b-instruct-q4_k_m.gguf",
                downloadUrl = "https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF/resolve/main/qwen2.5-0.5b-instruct-q4_k_m.gguf",
                format = LocalAiModelFormat.GGUF,
                supportsVision = false
            )
        )

        fun getModelsDir(context: Context): File =
            File(context.filesDir, "ai_models").apply { mkdirs() }

        /**
         * Resolves the active downloaded MediaPipe Vision-Language Model (.task) file if available.
         * When [fallbackToAnyInstalled] is false, returns a VLM only if [preferredModelId] itself is
         * a downloaded vision model (respecting user's choice when they select fast built-in AI).
         */
        fun resolveActiveVisionModel(
            context: Context,
            preferredModelId: String? = null,
            fallbackToAnyInstalled: Boolean = true
        ): Pair<LocalAiModelSpec, File>? {
            val dir = getModelsDir(context)
            val visionSpecs = catalog.filter { it.supportsVision && it.format == LocalAiModelFormat.MEDIAPIPE_TASK }
            if (!fallbackToAnyInstalled && !preferredModelId.isNullOrBlank()) {
                val chosen = visionSpecs.firstOrNull { it.id == preferredModelId } ?: return null
                val file = File(dir, chosen.fileName)
                return if (file.exists() && file.length() > 1024L * 1024L) chosen to file else null
            }
            val ordered = buildList {
                preferredModelId?.let { prefId ->
                    visionSpecs.firstOrNull { it.id == prefId }?.let { add(it) }
                }
                visionSpecs.forEach { if (it !in this) add(it) }
            }
            for (spec in ordered) {
                val file = File(dir, spec.fileName)
                if (file.exists() && file.length() > 1024L * 1024L) {
                    return spec to file
                }
            }
            return null
        }

        fun hasAnyDownloadedVisionModel(context: Context): Boolean =
            resolveActiveVisionModel(context, fallbackToAnyInstalled = true) != null
    }

    private val modelsDir: File = getModelsDir(context)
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
        val minBytes = if (spec.format == LocalAiModelFormat.MEDIAPIPE_TASK) 1024L * 1024L else 1024L * 64L
        return file.exists() && file.length() > minBytes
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
                val minBytes = if (spec.format == LocalAiModelFormat.MEDIAPIPE_TASK) 1024L * 1024L else 1024L * 64L
                if (file.exists() && file.length() > minBytes) {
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
        if (spec.isBuiltIn || spec.isCustomImport || spec.downloadUrl.isBlank() || activeJobs[modelId]?.isActive == true) return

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
                val resolvedUrl = resolveRedirectUrl(spec.downloadUrl)
                conn = openUrlConnection(resolvedUrl)
                val code = conn.responseCode
                if (code !in 200..299) {
                    throw IllegalStateException("Sunucu yanıtı: HTTP $code")
                }
                val contentLength = conn.contentLengthLong.takeIf { it > 0L }
                    ?: (spec.expectedSizeMb * 1024L * 1024L)
                val totalMb = contentLength / (1024f * 1024f)
                val acceptRanges = conn.getHeaderField("Accept-Ranges")
                    ?.contains("bytes", ignoreCase = true) == true

                if (acceptRanges && conn.contentLengthLong >= 10L * 1024L * 1024L) {
                    conn.disconnect()
                    conn = null
                    downloadParallelChunks(
                        modelId = modelId,
                        urlStr = resolvedUrl,
                        tempFile = tempFile,
                        contentLength = contentLength,
                        totalMb = totalMb
                    )
                } else {
                    conn.inputStream.use { input ->
                        FileOutputStream(tempFile).use { output ->
                            val buffer = ByteArray(512 * 1024)
                            var downloaded = 0L
                            var lastUiUpdate = 0L
                            while (true) {
                                val read = input.read(buffer)
                                if (read <= 0) break
                                output.write(buffer, 0, read)
                                downloaded += read
                                val now = System.currentTimeMillis()
                                if (now - lastUiUpdate > 200L) {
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
                }

                validateModelBinary(tempFile, spec.format)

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
                    onFinished(true, "${spec.name} cihazınıza indirildi (${"%.0f".format(finalMb)} MB)")
                }
            } catch (ce: CancellationException) {
                tempFile.delete()
                updateModel(modelId) {
                    it.copy(status = ModelDownloadStatus.NOT_DOWNLOADED, progress = 0f, downloadedMb = 0f)
                }
                throw ce
            } catch (e: Exception) {
                tempFile.delete()
                val msg = e.localizedMessage ?: "İndirme başarısız (internet veya depolama alanını kontrol edin)"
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

    /**
     * Imports any locally downloaded MediaPipe `.task` VLM bundle via Android Storage Access Framework
     * (zero storage permissions needed) so users can bring Gemma 3n / PaliGemma `.task` files directly.
     */
    fun importCustomVlmFromUri(uri: Uri, onFinished: (Boolean, String) -> Unit = { _, _ -> }) {
        val spec = catalog.firstOrNull { it.id == CUSTOM_VLM_ID } ?: return
        if (activeJobs[CUSTOM_VLM_ID]?.isActive == true) return

        updateModel(CUSTOM_VLM_ID) {
            it.copy(status = ModelDownloadStatus.DOWNLOADING, progress = 0.05f, errorMessage = null)
        }

        val job = scope.launch(Dispatchers.IO) {
            val tempFile = File(modelsDir, "${spec.fileName}.part")
            val finalFile = File(modelsDir, spec.fileName)
            try {
                val inputStream = context.contentResolver.openInputStream(uri)
                    ?: throw IllegalStateException("Seçilen dosya açılamadı")
                val totalBytes = context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
                val totalMb = if (totalBytes > 0L) totalBytes / (1024f * 1024f) else 0f

                inputStream.use { input ->
                    FileOutputStream(tempFile).use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var copied = 0L
                        var lastUi = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            copied += read
                            val now = System.currentTimeMillis()
                            if (now - lastUi > 200L) {
                                lastUi = now
                                val pct = if (totalBytes > 0L) (copied.toFloat() / totalBytes.toFloat()).coerceIn(0.05f, 0.99f) else 0.5f
                                updateModel(CUSTOM_VLM_ID) {
                                    it.copy(
                                        status = ModelDownloadStatus.DOWNLOADING,
                                        progress = pct,
                                        downloadedMb = copied / (1024f * 1024f),
                                        totalMb = totalMb
                                    )
                                }
                            }
                        }
                        output.flush()
                    }
                }

                validateModelBinary(tempFile, LocalAiModelFormat.MEDIAPIPE_TASK)
                LocalVlmRuntime.release()
                if (finalFile.exists()) finalFile.delete()
                tempFile.renameTo(finalFile)
                val finalMb = finalFile.length() / (1024f * 1024f)
                updateModel(CUSTOM_VLM_ID) {
                    it.copy(
                        status = ModelDownloadStatus.DOWNLOADED,
                        progress = 1f,
                        downloadedMb = finalMb,
                        totalMb = finalMb,
                        errorMessage = null
                    )
                }
                withContext(Dispatchers.Main) {
                    onFinished(true, "Özel VLM (.task) içe aktarıldı (${"%.0f".format(finalMb)} MB)")
                }
            } catch (ce: CancellationException) {
                tempFile.delete()
                updateModel(CUSTOM_VLM_ID) { it.copy(status = ModelDownloadStatus.NOT_DOWNLOADED, progress = 0f) }
                throw ce
            } catch (e: Exception) {
                tempFile.delete()
                val msg = e.localizedMessage ?: "VLM dosyası içe aktarılamadı"
                updateModel(CUSTOM_VLM_ID) { it.copy(status = ModelDownloadStatus.ERROR, errorMessage = msg) }
                withContext(Dispatchers.Main) { onFinished(false, msg) }
            } finally {
                activeJobs.remove(CUSTOM_VLM_ID)
            }
        }
        activeJobs[CUSTOM_VLM_ID] = job
    }

    private fun validateModelBinary(file: File, format: LocalAiModelFormat) {
        if (!file.exists() || file.length() < 64L * 1024L) {
            throw IllegalStateException("Dosya eksik veya çok küçük")
        }
        val header = ByteArray(64)
        val readCount = file.inputStream().use { it.read(header) }
        if (readCount < 8) throw IllegalStateException("Geçersiz model dosyası")

        when (format) {
            LocalAiModelFormat.GGUF -> {
                val magic = String(header, 0, 4, Charsets.US_ASCII)
                if (magic != "GGUF") {
                    throw IllegalStateException("Geçersiz model dosyası (GGUF başlığı doğrulanamadı)")
                }
            }
            LocalAiModelFormat.MEDIAPIPE_TASK -> {
                // MediaPipe .task bundles are ZIP/TFLite containers; some .task files (e.g. Gemma 3n) have a 4-byte prefix before "PK\x03\x04" or "TFL3".
                val hasZipMagic = (0..(readCount - 4)).any { i ->
                    header[i] == 0x50.toByte() &&
                        header[i + 1] == 0x4B.toByte() &&
                        header[i + 2] == 0x03.toByte() &&
                        header[i + 3] == 0x04.toByte()
                }
                val hasTfl3Magic = (0..(readCount - 4)).any { i ->
                    header[i] == 0x54.toByte() &&
                        header[i + 1] == 0x46.toByte() &&
                        header[i + 2] == 0x4C.toByte() &&
                        header[i + 3] == 0x33.toByte()
                }
                val headText = String(header, 0, readCount.coerceAtMost(32), Charsets.US_ASCII).trimStart().lowercase()
                val isHtml = headText.startsWith("<html") || headText.startsWith("<!doc")
                if (isHtml || (!hasZipMagic && !hasTfl3Magic) || file.length() < 1024L * 1024L) {
                    throw IllegalStateException("Geçerli bir MediaPipe .task VLM dosyası doğrulanamadı")
                }
            }
            LocalAiModelFormat.BUILTIN -> Unit
        }
    }

    fun cancelDownload(modelId: String) {
        activeJobs[modelId]?.cancel()
        activeJobs.remove(modelId)
    }

    fun deleteModel(modelId: String) {
        cancelDownload(modelId)
        val spec = catalog.firstOrNull { it.id == modelId } ?: return
        if (spec.isBuiltIn) return
        if (spec.supportsVision) {
            LocalVlmRuntime.release()
        }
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

    private suspend fun downloadParallelChunks(
        modelId: String,
        urlStr: String,
        tempFile: File,
        contentLength: Long,
        totalMb: Float,
        chunks: Int = 4
    ) = coroutineScope {
        RandomAccessFile(tempFile, "rw").use { raf ->
            raf.setLength(contentLength)
        }
        val totalDownloaded = AtomicLong(0L)
        val lastUiUpdate = AtomicLong(0L)
        val chunkSize = contentLength / chunks

        val jobs = (0 until chunks).map { index ->
            val start = index * chunkSize
            val end = if (index == chunks - 1) contentLength - 1L else (start + chunkSize - 1L)
            async(Dispatchers.IO) {
                var rangeConn: HttpURLConnection? = null
                try {
                    rangeConn = openUrlConnection(urlStr).apply {
                        setRequestProperty("Range", "bytes=$start-$end")
                    }
                    val code = rangeConn.responseCode
                    if (code != HttpURLConnection.HTTP_PARTIAL && code != HttpURLConnection.HTTP_OK) {
                        throw IllegalStateException("Range yanıtı: HTTP $code")
                    }
                    rangeConn.inputStream.use { input ->
                        RandomAccessFile(tempFile, "rw").use { raf ->
                            raf.seek(start)
                            val buffer = ByteArray(512 * 1024)
                            while (true) {
                                val read = input.read(buffer)
                                if (read <= 0) break
                                raf.write(buffer, 0, read)
                                val total = totalDownloaded.addAndGet(read.toLong())
                                val now = System.currentTimeMillis()
                                val prev = lastUiUpdate.get()
                                if (now - prev > 200L && lastUiUpdate.compareAndSet(prev, now)) {
                                    val pct = (total.toFloat() / contentLength.toFloat()).coerceIn(0f, 0.99f)
                                    updateModel(modelId) {
                                        it.copy(
                                            status = ModelDownloadStatus.DOWNLOADING,
                                            progress = pct,
                                            downloadedMb = total / (1024f * 1024f),
                                            totalMb = totalMb
                                        )
                                    }
                                }
                            }
                        }
                    }
                } finally {
                    rangeConn?.disconnect()
                }
            }
        }
        jobs.awaitAll()
    }

    private fun resolveRedirectUrl(urlStr: String, maxHops: Int = 6): String {
        var currentUrl = urlStr
        repeat(maxHops) {
            val conn = openUrlConnection(currentUrl)
            val code = conn.responseCode
            if (code in listOf(301, 302, 303, 307, 308)) {
                val loc = conn.getHeaderField("Location") ?: run {
                    conn.disconnect()
                    return currentUrl
                }
                conn.disconnect()
                currentUrl = URL(URL(currentUrl), loc).toString()
            } else {
                conn.disconnect()
                return currentUrl
            }
        }
        return currentUrl
    }

    private fun openUrlConnection(urlStr: String): HttpURLConnection {
        return (URL(urlStr).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000
            readTimeout = 45_000
            instanceFollowRedirects = false
            setRequestProperty("User-Agent", "NetNot-Android/3.2")
        }
    }

    private fun updateModel(modelId: String, transform: (LocalAiModelRuntime) -> LocalAiModelRuntime) {
        _models.value = _models.value.map { if (it.spec.id == modelId) transform(it) else it }
    }
}
