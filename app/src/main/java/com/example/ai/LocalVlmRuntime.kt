package com.example.ai

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.genai.llminference.GraphOptions
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import com.google.mediapipe.tasks.genai.llminference.LlmInferenceSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale

data class VlmVisualExtraction(
    val headline: String,
    val sectionTitle: String,
    val details: List<String>,
    val keyLabel: String?,
    val keyValue: String?,
    val isTask: Boolean,
    val dueDateMillis: Long?,
    val modelName: String
)

/**
 * 100% On-Device Multimodal Vision-Language Model (VLM) runtime powered by official
 * Google MediaPipe GenAI (`com.google.mediapipe:tasks-genai`) + `BitmapImageBuilder`.
 *
 * Feeds the captured Bitmap + offline OCR + user note directly into the downloaded `.task`
 * VLM (e.g. Gemma 3n E2B / E4B Vision) and parses a strict structured JSON response:
 * - `headline`: concise uppercase Turkish title
 * - `sectionTitle`: structured card heading
 * - `details`: bullet-by-bullet visual interpretation (icons, tables, cards, fields)
 * - `keyLabel` / `keyValue`: highest-value 1-tap copyable field
 * - `isTask` / `dueDateMillis`: true/timestamp ONLY for genuine actionable tasks/deadlines
 *
 * Protected by RAM guard, GPU->CPU automatic fallback, Mutex serialization, and Throwable
 * isolation so low-memory or unsupported devices NEVER crash and seamlessly fall back to
 * offline ML Kit OCR + StructuredAiPipeline.
 */
object LocalVlmRuntime {

    private const val TAG = "LocalVlmRuntime"
    private const val MAX_IMAGE_SIDE = 768
    private const val MIN_AVAILABLE_RAM_MB = 1200L

    private val trLocale = Locale.forLanguageTag("tr")
    private val engineMutex = Mutex()
    private val releaseLock = Any()

    @Volatile
    private var cachedInference: LlmInference? = null

    @Volatile
    private var cachedModelPath: String? = null

    fun release() {
        synchronized(releaseLock) {
            releaseInternal()
        }
    }

    private fun releaseInternal() {
        runCatching {
            cachedInference?.close()
        }
        cachedInference = null
        cachedModelPath = null
    }

    /**
     * Checks whether the device has enough free memory to safely host a local VLM without OOM.
     */
    fun hasSufficientMemoryForVlm(context: Context): Boolean {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return true
        val info = ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        if (info.lowMemory) return false
        val availMb = info.availMem / (1024L * 1024L)
        return availMb >= MIN_AVAILABLE_RAM_MB
    }

    suspend fun analyzeImage(
        context: Context,
        modelSpec: LocalAiModelSpec,
        modelFile: File,
        bitmap: Bitmap,
        ocrText: String,
        userNote: String
    ): VlmVisualExtraction? = withContext(Dispatchers.Default) {
        if (!modelFile.exists() || modelFile.length() < 1024L * 1024L) return@withContext null
        if (!hasSufficientMemoryForVlm(context)) {
            Log.w(TAG, "Skipping local VLM due to low available RAM; falling back to ML Kit pipeline")
            return@withContext null
        }

        engineMutex.withLock {
            var session: LlmInferenceSession? = null
            var preparedBitmap: Bitmap? = null
            try {
                val inference = getOrCreateInference(context.applicationContext, modelFile.absolutePath)
                    ?: return@withLock null

                preparedBitmap = prepareSoftwareBitmap(bitmap)
                val mpImage = BitmapImageBuilder(preparedBitmap).build()

                val sessionOptions = LlmInferenceSession.LlmInferenceSessionOptions.builder()
                    .setTopK(32)
                    .setTemperature(0.2f)
                    .setGraphOptions(
                        GraphOptions.builder()
                            .setEnableVisionModality(true)
                            .build()
                    )
                    .build()

                session = LlmInferenceSession.createFromOptions(inference, sessionOptions)
                val prompt = buildStructuredVisionPrompt(ocrText = ocrText, userNote = userNote)
                session.addQueryChunk(prompt)
                session.addImage(mpImage)

                val rawResponse = session.generateResponse()?.trim().orEmpty()
                if (rawResponse.isBlank()) return@withLock null

                parseVlmJsonResponse(rawResponse, modelSpec.name)
            } catch (t: Throwable) {
                Log.e(TAG, "Local VLM inference failed safely; falling back to ML Kit pipeline", t)
                if (t is OutOfMemoryError) {
                    release()
                }
                null
            } finally {
                runCatching { session?.close() }
                if (preparedBitmap != null && preparedBitmap !== bitmap) {
                    runCatching { preparedBitmap.recycle() }
                }
            }
        }
    }

    private fun getOrCreateInference(appContext: Context, modelPath: String): LlmInference? {
        if (cachedInference != null && cachedModelPath == modelPath) {
            return cachedInference
        }
        releaseInternal()

        // Try GPU first for fast multimodal vision encoding, then fall back to CPU automatically
        val backends = listOf(LlmInference.Backend.GPU, LlmInference.Backend.CPU)
        for (backend in backends) {
            try {
                val options = LlmInference.LlmInferenceOptions.builder()
                    .setModelPath(modelPath)
                    .setMaxTokens(2048)
                    .setMaxNumImages(1)
                    .setPreferredBackend(backend)
                    .build()
                val created = LlmInference.createFromOptions(appContext, options)
                cachedInference = created
                cachedModelPath = modelPath
                Log.i(TAG, "Loaded local MediaPipe VLM ($backend): $modelPath")
                return created
            } catch (t: Throwable) {
                Log.w(TAG, "MediaPipe VLM init failed on $backend, trying next backend: ${t.message}")
            }
        }
        return null
    }

    private fun prepareSoftwareBitmap(source: Bitmap): Bitmap {
        val w = source.width.coerceAtLeast(1)
        val h = source.height.coerceAtLeast(1)
        val maxDim = maxOf(w, h)
        val scaled = if (maxDim > MAX_IMAGE_SIDE) {
            val ratio = MAX_IMAGE_SIDE.toFloat() / maxDim.toFloat()
            val nw = (w * ratio).toInt().coerceAtLeast(1)
            val nh = (h * ratio).toInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(source, nw, nh, true)
        } else {
            source
        }
        return if (scaled.config != Bitmap.Config.ARGB_8888) {
            val converted = scaled.copy(Bitmap.Config.ARGB_8888, false)
            if (scaled !== source) scaled.recycle()
            converted
        } else {
            scaled
        }
    }

    internal fun buildStructuredVisionPrompt(ocrText: String, userNote: String): String {
        val clippedOcr = ocrText.trim().take(700)
        val clippedNote = userNote.trim().take(300)
        return buildString {
            appendLine("Sen Türkçe bilen, tamamen cihaz içi çalışan bir görsel analiz asistanısın.")
            appendLine("Verilen görseli (ikonları, tabloları, logoları, kart/belge alanlarını, aks/kişi simgelerini) dikkatle incele.")
            if (clippedNote.isNotBlank()) {
                appendLine("Kullanıcı notu: $clippedNote")
            }
            if (clippedOcr.isNotBlank()) {
                appendLine("OCR metni:")
                appendLine(clippedOcr)
            }
            appendLine()
            appendLine("SADECE geçerli bir JSON nesnesi döndür (ekstra açıklama veya markdown yazma):")
            appendLine("{")
            appendLine("  \"headline\": \"Görselin ne olduğunu özetleyen kısa büyük harfli Türkçe başlık (ör. İSTANBULKART TOPLU TAŞIMA KARTI veya LASTİK BASINÇ DEĞERLERİ)\",")
            appendLine("  \"sectionTitle\": \"KART / BELGE BİLGİLERİ veya TABLO DEĞERLERİ veya EKSTRE DETAYLARI veya DETAYLAR\",")
            appendLine("  \"details\": [\"Görseldeki ikonları, tabloları ve önemli verileri özetleyen madde 1\", \"Madde 2\"],")
            appendLine("  \"keyLabel\": \"Tek dokunuşla kopyalanacak en önemli alan adı (ör. Kart Numarası, IBAN, Stepne Basıncı) yoksa null\",")
            appendLine("  \"keyValue\": \"O alanın tam değeri yoksa null\",")
            appendLine("  \"isTask\": false,")
            appendLine("  \"dueDateIso\": null")
            appendLine("}")
            appendLine("Kurallar:")
            appendLine("- Referans görselleri, kartlar, kimlikler, lastik basınç tabloları için isTask KESİNLİKLE false ve dueDateIso null olmalı.")
            appendLine("- Sadece gerçek bir son ödeme tarihi, fatura, randevu veya yapılacak aksiyon varsa isTask true ve dueDateIso 'YYYY-MM-DD' veya 'YYYY-MM-DDTHH:mm' olmalı.")
            appendLine("- Kullanıcının kendi kısa notunu details içinde tekrarlama.")
        }
    }

    internal fun parseVlmJsonResponse(raw: String, modelName: String): VlmVisualExtraction? {
        val cleaned = raw
            .replace(Regex("""```json\s*""", RegexOption.IGNORE_CASE), "")
            .replace("```", "")
            .trim()
        val start = cleaned.indexOf('{')
        val end = cleaned.lastIndexOf('}')
        if (start < 0 || end <= start) return null

        val jsonStr = cleaned.substring(start, end + 1)
        return runCatching {
            val obj = JSONObject(jsonStr)
            val headline = obj.optString("headline").trim().uppercase(trLocale)
            val sectionTitle = obj.optString("sectionTitle").trim()
                .ifBlank { "GÖRSEL ANALİZ" }
                .uppercase(trLocale)

            val details = mutableListOf<String>()
            val arr = obj.optJSONArray("details")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val item = arr.optString(i).trim()
                        .removePrefix("•")
                        .removePrefix("-")
                        .trim()
                    if (item.length >= 3) details.add(item)
                }
            }

            var keyLabel = obj.optString("keyLabel").trim().takeUnless { it.isBlank() || it.equals("null", true) }
            var keyValue = obj.optString("keyValue").trim().takeUnless { it.isBlank() || it.equals("null", true) }

            // Also tolerate "keyField": { "label": "...", "value": "..." } or "keyField": "Kart No: 1234"
            if (keyValue == null && obj.has("keyField") && !obj.isNull("keyField")) {
                val kfObj = obj.optJSONObject("keyField")
                if (kfObj != null) {
                    keyLabel = kfObj.optString("label").trim().takeUnless { it.isBlank() || it.equals("null", true) }
                    keyValue = kfObj.optString("value").trim().takeUnless { it.isBlank() || it.equals("null", true) }
                } else {
                    val kfStr = obj.optString("keyField").trim().takeUnless { it.isBlank() || it.equals("null", true) }
                    if (kfStr != null) {
                        val idx = kfStr.indexOf(':')
                        if (idx in 2..28) {
                            keyLabel = kfStr.substring(0, idx).trim()
                            keyValue = kfStr.substring(idx + 1).trim()
                        } else {
                            keyLabel = "Önemli Bilgi"
                            keyValue = kfStr
                        }
                    }
                }
            }

            val isTask = obj.optBoolean("isTask", false)
            val dueMillis = when {
                !isTask -> null
                obj.has("dueDateMillis") && !obj.isNull("dueDateMillis") -> obj.optLong("dueDateMillis", 0L).takeIf { it > 1_000_000_000_000L }
                else -> parseIsoDateMillis(obj.optString("dueDateIso"))
            }

            if (headline.isBlank() && details.isEmpty()) return@runCatching null

            VlmVisualExtraction(
                headline = headline,
                sectionTitle = sectionTitle,
                details = details.distinct().take(8),
                keyLabel = keyLabel,
                keyValue = keyValue,
                isTask = isTask,
                dueDateMillis = dueMillis,
                modelName = modelName
            )
        }.getOrNull()
    }

    private fun parseIsoDateMillis(raw: String?): Long? {
        val text = raw?.trim()?.takeUnless { it.isBlank() || it.equals("null", true) } ?: return null
        val patterns = listOf("yyyy-MM-dd'T'HH:mm", "yyyy-MM-dd HH:mm", "yyyy-MM-dd")
        for (pattern in patterns) {
            runCatching {
                SimpleDateFormat(pattern, Locale.US).apply { isLenient = false }.parse(text)?.time
            }.getOrNull()?.let { return it }
        }
        return StructuredAiPipeline.extractBestDateTimeMillis(text, allowNaturalFallback = false)
    }
}
