package com.example.ai

import android.content.Context
import android.graphics.Bitmap
import com.example.data.local.RemoteAiConfig
import com.example.data.local.RemoteAiProvider
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

data class DetectedVisualObject(
    val rawLabel: String,
    val labelTr: String,
    val confidence: Float
)

data class VisualAiAnalysis(
    val extractedText: String,
    val detectedObjects: List<DetectedVisualObject>,
    val suggestedTitle: String,
    val suggestedTags: List<String>,
    val detectedActions: List<ExtractedActionItem>,
    val structured: StructuredExtractionResult? = null,
    val vlmExtraction: VlmVisualExtraction? = null
)

/**
 * 100% Offline On-Device Vision AI powered by bundled Google ML Kit + StructuredAiPipeline:
 * - Text Recognition (Latin / Turkish OCR)
 * - Image Labeling (400+ real-world objects, UI elements, documents, scenes)
 * - Structured extraction of bank statements, amounts, due dates, appointments, and tasks.
 */
object LocalVisionAiEngine {

    private val trDictionary = mapOf(
        "text" to "Metin",
        "screenshot" to "Ekran Görüntüsü",
        "document" to "Belge",
        "paper" to "Belge / Kağıt",
        "receipt" to "Fiş / Fatura",
        "handwriting" to "El Yazısı",
        "computer" to "Bilgisayar",
        "laptop" to "Laptop",
        "keyboard" to "Klavye",
        "monitor" to "Ekran",
        "mobile phone" to "Telefon",
        "electronics" to "Elektronik",
        "technology" to "Teknoloji",
        "software" to "Yazılım",
        "website" to "Web Sayfası",
        "chart" to "Grafik",
        "diagram" to "Diyagram",
        "book" to "Kitap",
        "desk" to "Masa",
        "table" to "Masa",
        "chair" to "Sandalye",
        "food" to "Yiyecek",
        "coffee" to "Kahve",
        "drink" to "İçecek",
        "person" to "Kişi",
        "face" to "Yüz",
        "selfie" to "Portre",
        "car" to "Araç",
        "vehicle" to "Taşıt",
        "building" to "Bina",
        "architecture" to "Mimari",
        "plant" to "Bitki",
        "flower" to "Çiçek",
        "tree" to "Ağaç",
        "sky" to "Gökyüzü",
        "nature" to "Doğa",
        "watch" to "Saat",
        "clock" to "Saat",
        "shoe" to "Ayakkabı",
        "clothing" to "Giyim",
        "bag" to "Çanta",
        "product" to "Ürün",
        "map" to "Harita",
        "calendar" to "Takvim",
        "ticket" to "Bilet",
        "barcode" to "Barkod / QR",
        "poster" to "Afiş",
        "art" to "Tasarım",
        "room" to "Oda",
        "indoor" to "İç Mekan",
        "outdoor" to "Dış Mekan"
    )

    suspend fun extractTextOnly(bitmap: Bitmap): String {
        return runOcr(InputImage.fromBitmap(bitmap, 0))
    }

    /**
     * Runs real on-device Multimodal VLM inference (MediaPipe tasks-genai `.task`) when a VLM model
     * is downloaded and active (or explicitly requested), returning null safely on low memory or
     * when no VLM is installed so callers seamlessly fall back to ML Kit OCR + StructuredAiPipeline.
     */
    suspend fun analyzeImageWithLocalVlm(
        context: Context,
        bitmap: Bitmap,
        ocrText: String,
        userNote: String,
        preferredModelId: String? = null,
        fallbackToAnyInstalledVlm: Boolean = false
    ): VlmVisualExtraction? {
        val (spec, file) = LocalAiModelManager.resolveActiveVisionModel(
            context = context,
            preferredModelId = preferredModelId,
            fallbackToAnyInstalled = fallbackToAnyInstalledVlm
        ) ?: return null

        return LocalVlmRuntime.analyzeImage(
            context = context,
            modelSpec = spec,
            modelFile = file,
            bitmap = bitmap,
            ocrText = ocrText,
            userNote = userNote
        )
    }

    suspend fun analyzeBitmap(
        bitmap: Bitmap,
        sourceAppName: String? = null,
        sourceAppPackage: String? = null,
        context: Context? = null,
        userNote: String = "",
        preferredModelId: String? = null,
        runLocalVlm: Boolean = false,
        remoteConfig: RemoteAiConfig? = null
    ): VisualAiAnalysis {
        val inputImage = InputImage.fromBitmap(bitmap, 0)
        val ocrText = runOcr(inputImage)
        val labels = runImageLabeling(inputImage)

        val structured = if (ocrText.isNotBlank()) {
            StructuredAiPipeline.extract(
                title = "",
                content = "",
                ocrText = ocrText,
                sourceAppName = sourceAppName,
                sourceAppPackage = sourceAppPackage
            )
        } else {
            null
        }
        val textAnalysis = if (ocrText.isNotBlank()) {
            LocalAiEngine.analyze(structured?.structuredTitle.orEmpty(), ocrText)
        } else {
            null
        }

        val firstCleanLine = ocrText
            .lines()
            .map { it.trim() }
            .firstOrNull { it.length >= 4 }
            ?.take(52)

        val remoteVlmExtraction = if (
            remoteConfig != null &&
            remoteConfig.provider != RemoteAiProvider.NONE &&
            remoteConfig.modelName.isNotBlank() &&
            remoteConfig.baseUrl.isNotBlank()
        ) {
            RemoteVisionAiClient.analyzeImage(
                config = remoteConfig,
                bitmap = bitmap,
                ocrText = ocrText,
                userNote = userNote
            )
        } else {
            null
        }

        val vlmExtraction = remoteVlmExtraction ?: if (runLocalVlm && context != null) {
            analyzeImageWithLocalVlm(
                context = context,
                bitmap = bitmap,
                ocrText = ocrText,
                userNote = userNote,
                preferredModelId = preferredModelId,
                fallbackToAnyInstalledVlm = false
            )
        } else {
            null
        }

        val suggestedTitle = when {
            vlmExtraction != null && vlmExtraction.headline.isNotBlank() -> vlmExtraction.headline
            structured != null && structured.shouldAutoCreateTaskAndCalendar -> structured.structuredTitle
            structured != null && structured.aiHeadline.isNotBlank() &&
                (structured.copyableValue != null || structured.detailLines.size >= 2) -> structured.aiHeadline
            !firstCleanLine.isNullOrBlank() -> firstCleanLine
            labels.isNotEmpty() -> labels.take(2).joinToString(" · ") { it.labelTr }
            else -> "Not"
        }

        val allowActionTags = vlmExtraction?.isTask ?: (structured?.shouldAutoCreateTaskAndCalendar == true)
        val tags = buildList {
            structured?.tags?.forEach { add(it) }
            labels.take(2).forEach { obj ->
                add(obj.labelTr.lowercase().replace(" / ", "-").replace(" ", "-"))
            }
            textAnalysis?.suggestedTags?.take(2)?.forEach { add(it) }
        }.filterNot { tag ->
            !allowActionTags && (
                tag.equals("task", ignoreCase = true) ||
                    tag.equals("görev", ignoreCase = true) ||
                    tag.equals("gorev", ignoreCase = true) ||
                    tag.equals("etkinlik", ignoreCase = true)
                )
        }.distinct().take(5)

        return VisualAiAnalysis(
            extractedText = ocrText,
            detectedObjects = labels,
            suggestedTitle = suggestedTitle,
            suggestedTags = tags,
            detectedActions = if (allowActionTags) textAnalysis?.extractedActions.orEmpty() else emptyList(),
            structured = structured,
            vlmExtraction = vlmExtraction
        )
    }

    private suspend fun runOcr(inputImage: InputImage): String =
        suspendCancellableCoroutine { cont ->
            val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            recognizer.process(inputImage)
                .addOnSuccessListener { visionText ->
                    val cleaned = visionText.text
                        .lines()
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                        .joinToString("\n")
                    recognizer.close()
                    if (cont.isActive) cont.resume(cleaned)
                }
                .addOnFailureListener {
                    recognizer.close()
                    if (cont.isActive) cont.resume("")
                }
        }

    private suspend fun runImageLabeling(inputImage: InputImage): List<DetectedVisualObject> =
        suspendCancellableCoroutine { cont ->
            val options = ImageLabelerOptions.Builder()
                .setConfidenceThreshold(0.58f)
                .build()
            val labeler = ImageLabeling.getClient(options)
            labeler.process(inputImage)
                .addOnSuccessListener { results ->
                    val mapped = results
                        .sortedByDescending { it.confidence }
                        .take(6)
                        .map { item ->
                            val key = item.text.lowercase()
                            DetectedVisualObject(
                                rawLabel = item.text,
                                labelTr = trDictionary[key] ?: item.text,
                                confidence = item.confidence
                            )
                        }
                    labeler.close()
                    if (cont.isActive) cont.resume(mapped)
                }
                .addOnFailureListener {
                    labeler.close()
                    if (cont.isActive) cont.resume(emptyList())
                }
        }
}
