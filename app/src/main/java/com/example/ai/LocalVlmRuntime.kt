package com.example.ai

import android.content.Context
import org.json.JSONObject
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
 * Pure Kotlin/JSON Vision Extraction schema, prompt builder, and response parser shared by
 * [RemoteVisionAiClient] (Ollama / OpenRouter / OpenAI-compatible).
 *
 * The heavy downloadable on-device MediaPipe / GGUF runtime has been removed to keep NetNot
 * fast, lightweight, and reliable across all devices. Offline analysis runs via bundled
 * Google ML Kit OCR + Image Labeling + [StructuredAiPipeline].
 */
object LocalVlmRuntime {

    private val trLocale = Locale.forLanguageTag("tr")

    fun release() = Unit

    @Suppress("UNUSED_PARAMETER")
    fun hasSufficientMemoryForVlm(context: Context): Boolean = false

    internal fun buildStructuredVisionPrompt(ocrText: String, userNote: String): String {
        val clippedOcr = ocrText.trim().take(700)
        val clippedNote = userNote.trim().take(300)
        return buildString {
            appendLine("You are a visual analysis assistant.")
            appendLine("Carefully examine the provided image (icons, tables, logos, card/document fields, and symbols).")
            if (clippedNote.isNotBlank()) {
                appendLine("User note: $clippedNote")
            }
            if (clippedOcr.isNotBlank()) {
                appendLine("OCR text:")
                appendLine(clippedOcr)
            }
            appendLine()
            appendLine("Return ONLY a valid JSON object (no extra explanation or markdown):")
            appendLine("{")
            appendLine("  \"headline\": \"Short uppercase English headline summarizing what the image is (e.g. ISTANBULKART TRANSIT CARD or TIRE PRESSURE VALUES)\",")
            appendLine("  \"sectionTitle\": \"CARD INFORMATION or TABLE VALUES or STATEMENT DETAILS or DETAILS\",")
            appendLine("  \"details\": [\"Bullet 1 summarizing icons, tables, and key data in the image\", \"Bullet 2\"],")
            appendLine("  \"keyLabel\": \"Name of the most important field to copy with one tap (e.g. Card Number, IBAN, Spare Tire Pressure) or null\",")
            appendLine("  \"keyValue\": \"Exact value of that field or null\",")
            appendLine("  \"isTask\": false,")
            appendLine("  \"dueDateIso\": null")
            appendLine("}")
            appendLine("Rules:")
            appendLine("- For reference images, cards, IDs, and tire pressure tables, isTask MUST be false and dueDateIso MUST be null.")
            appendLine("- Only set isTask to true and dueDateIso to 'YYYY-MM-DD' or 'YYYY-MM-DDTHH:mm' if there is a real due date, bill, appointment, or action item.")
            appendLine("- Do not repeat the user's own short note inside details.")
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
            val headline = obj.optString("headline").trim().uppercase(Locale.US)
            val sectionTitle = obj.optString("sectionTitle").trim()
                .ifBlank { "VISUAL ANALYSIS" }
                .uppercase(Locale.US)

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
                            keyLabel = "Key Information"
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
