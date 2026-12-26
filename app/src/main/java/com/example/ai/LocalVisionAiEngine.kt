package com.example.ai

import android.graphics.Bitmap
import com.example.data.local.RemoteAiConfig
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
        "text" to "Text",
        "screenshot" to "Screenshot",
        "document" to "Document",
        "paper" to "Document / Paper",
        "receipt" to "Receipt / Invoice",
        "handwriting" to "Handwriting",
        "computer" to "Computer",
        "laptop" to "Laptop",
        "keyboard" to "Keyboard",
        "monitor" to "Monitor",
        "mobile phone" to "Phone",
        "electronics" to "Electronics",
        "technology" to "Technology",
        "software" to "Software",
        "website" to "Web Page",
        "chart" to "Chart",
        "diagram" to "Diagram",
        "book" to "Book",
        "desk" to "Desk",
        "table" to "Table",
        "chair" to "Chair",
        "food" to "Food",
        "coffee" to "Coffee",
        "drink" to "Drink",
        "person" to "Person",
        "face" to "Face",
        "selfie" to "Portrait",
        "car" to "Car",
        "vehicle" to "Vehicle",
        "building" to "Building",
        "architecture" to "Architecture",
        "plant" to "Plant",
        "flower" to "Flower",
        "tree" to "Tree",
        "sky" to "Sky",
        "nature" to "Nature",
        "watch" to "Watch",
        "clock" to "Clock",
        "shoe" to "Shoe",
        "clothing" to "Clothing",
        "bag" to "Bag",
        "product" to "Product",
        "map" to "Map",
        "calendar" to "Calendar",
        "ticket" to "Ticket",
        "barcode" to "Barcode / QR",
        "poster" to "Poster",
        "art" to "Design",
        "room" to "Room",
        "indoor" to "Indoor",
        "outdoor" to "Outdoor"
    )

    suspend fun extractTextOnly(bitmap: Bitmap): String {
        return runOcr(InputImage.fromBitmap(bitmap, 0))
    }

    suspend fun analyzeBitmap(
        bitmap: Bitmap,
        sourceAppName: String? = null,
        sourceAppPackage: String? = null,
        userNote: String = "",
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

        val vlmExtraction = if (remoteConfig?.isConfigured == true) {
            RemoteVisionAiClient.analyzeImage(
                config = remoteConfig,
                bitmap = bitmap,
                ocrText = ocrText,
                userNote = userNote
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
            else -> "Note"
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
                    tag.equals("etkinlik", ignoreCase = true) ||
                    tag.equals("event", ignoreCase = true)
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
