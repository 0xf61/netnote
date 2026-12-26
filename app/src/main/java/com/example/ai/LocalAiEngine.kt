package com.example.ai

import com.example.model.TaskPriority
import com.example.model.VaultItem
import java.util.Calendar
import java.util.Locale
import kotlin.math.sqrt

data class ExtractedActionItem(
    val title: String,
    val dueDateMillis: Long?,
    val priority: TaskPriority
)

data class LocalAiAnalysis(
    val summary: String,
    val suggestedTags: List<String>,
    val extractedActions: List<ExtractedActionItem>,
    val readingTimeSeconds: Int,
    val wordCount: Int
)

/**
 * Offline on-device intelligence engine for NetNot.
 * Performs extractive summarization, task and deadline extraction, auto-tagging,
 * transcript structuring, and local cosine similarity ranking without network access.
 */
object LocalAiEngine {

    private val trLocale: Locale = Locale.forLanguageTag("tr")

    private val commonParticles = setOf(
        "ve", "ile", "bir", "bu", "icin", "için", "daha", "çok", "ama", "veya",
        "gibi", "sonra", "önce", "kadar", "olarak", "her", "var", "yok", "olan",
        "the", "and", "for", "with", "that", "this", "from", "are", "was", "have"
    )

    private val categoryMap = mapOf(
        "meeting" to listOf("toplantı", "meeting", "sunum", "ekip", "gündem", "görüşme"),
        "work" to listOf("proje", "rapor", "sprint", "teslim", "teklif", "müşteri", "ofis"),
        "software" to listOf("api", "bug", "git", "kotlin", "android", "sunucu", "kod", "deploy"),
        "finance" to listOf("fatura", "ödeme", "bütçe", "banka", "harcama", "maaş"),
        "shopping" to listOf("market", "sipariş", "liste", "alınacak", "kahve"),
        "idea" to listOf("fikir", "tasarım", "konsept", "ilham", "deneme"),
        "health" to listOf("doktor", "randevu", "spor", "koşu", "ilaç", "uyku"),
        "personal" to listOf("ev", "aile", "tatil", "seyahat", "kitap", "günlük")
    )

    private val exactActionWords = setOf(
        "yap", "ara", "öde", "ode", "al", "todo", "call", "send", "buy", "pay"
    )

    private val actionStemHints = listOf(
        "gönder", "gonder", "hazırla", "hazirla", "kontrol et", "bitir", "planla",
        "hatırla", "hatirla", "unutma", "randevu", "toplantı", "toplanti", "teslim",
        "finish", "review", "submit", "remind"
    )

    private val highPriorityHints = listOf("acil", "hemen", "kritik", "önemli", "urgent", "asap")

    fun analyze(title: String, content: String): LocalAiAnalysis {
        val merged = listOf(title, content).filter { it.isNotBlank() }.joinToString("\n")
        val words = splitTokens(merged)
        val readSec = if (words.isEmpty()) 0 else (words.size / 3).coerceAtLeast(5)
        val structured = StructuredAiPipeline.extract(title, content)
        val actions = buildList {
            if (structured.shouldAutoCreateTaskAndCalendar) {
                add(
                    ExtractedActionItem(
                        title = structured.structuredTitle,
                        dueDateMillis = structured.dueDateMillis,
                        priority = structured.priority
                    )
                )
            }
            addAll(extractTasksAndDates(merged))
        }.distinctBy { it.title.lowercase(trLocale) }.take(8)
        val mergedSummary = if (structured.shouldAutoCreateTaskAndCalendar || structured.detailLines.isNotEmpty()) {
            structured.structuredDetails
        } else {
            summarize(title, content)
        }
        val filteredTags = (structured.tags + suggestTags(title, content))
            .filterNot { tag ->
                !structured.shouldAutoCreateTaskAndCalendar &&
                    (tag.equals("task", ignoreCase = true) ||
                        tag.equals("görev", ignoreCase = true) ||
                        tag.equals("gorev", ignoreCase = true) ||
                        tag.equals("etkinlik", ignoreCase = true) ||
                        tag.equals("event", ignoreCase = true))
            }
            .distinct()
            .take(5)
        return LocalAiAnalysis(
            summary = mergedSummary,
            suggestedTags = filteredTags,
            extractedActions = actions,
            readingTimeSeconds = readSec,
            wordCount = words.size
        )
    }

    fun summarize(title: String, content: String, sentenceLimit: Int = 2): String {
        val plain = removeMarkdownMarkup(content).trim()
        if (plain.isEmpty()) return title.ifBlank { "No text found to summarize." }

        val parts = plain.split(Regex("[.!?\\n]+"))
            .map { it.trim() }
            .filter { it.length >= 10 }

        if (parts.isEmpty()) return plain.take(150)
        if (parts.size <= sentenceLimit) return parts.joinToString(" · ")

        val freq = splitTokens(plain)
            .filter { it.length > 2 && it !in commonParticles }
            .groupingBy { it }
            .eachCount()
        val titleWords = splitTokens(title).toSet()

        return parts.mapIndexed { index, line ->
            val tokens = splitTokens(line).filter { it.length > 2 && it !in commonParticles }
            val termScore = tokens.sumOf { freq[it] ?: 0 }.toDouble() / tokens.size.coerceAtLeast(1)
            val headingBonus = tokens.count { it in titleWords } * 1.4
            val leadBonus = if (index == 0) 1.2 else 0.0
            Triple(index, line, termScore + headingBonus + leadBonus)
        }.sortedByDescending { it.third }
            .take(sentenceLimit)
            .sortedBy { it.first }
            .joinToString(" · ") { it.second }
    }

    fun suggestTags(title: String, content: String, limit: Int = 4): List<String> {
        val full = "$title $content"
        val tags = linkedSetOf<String>()

        Regex("#([\\p{L}0-9_]+)").findAll(full).forEach { match ->
            tags.add(match.groupValues[1].lowercase(trLocale))
        }

        val tokens = splitTokens(full)
        val tokenSet = tokens.toSet()

        categoryMap.forEach { (label, hints) ->
            if (hints.any { hint -> tokenSet.any { token -> token.startsWith(hint) } }) {
                tags.add(label)
            }
        }

        if (tags.size < limit) {
            tokens.filter { it.length >= 4 && it !in commonParticles && !it.all(Char::isDigit) }
                .groupingBy { it }
                .eachCount()
                .entries
                .sortedByDescending { it.value }
                .forEach { (word, count) ->
                    if (tags.size < limit && (count >= 2 || tags.isEmpty())) {
                        tags.add(word)
                    }
                }
        }
        return tags.take(limit)
    }

    fun extractTasksAndDates(text: String): List<ExtractedActionItem> {
        val results = mutableListOf<ExtractedActionItem>()
        for (raw in text.lines()) {
            val trimmed = raw.trim()
            if (trimmed.length < 3 || trimmed.startsWith("![")) continue
            val lower = trimmed.lowercase(trLocale)
            val isChecklist = trimmed.startsWith("- [ ]") || trimmed.startsWith("* [ ]")
            val isPrefix = lower.startsWith("todo:") || lower.startsWith("görev:")
            val lineWords = lower.split(Regex("[^\\p{L}0-9]+")).filter { it.isNotBlank() }
            val hasHint = lineWords.any { it in exactActionWords } ||
                actionStemHints.any { stem -> lower.contains(stem) }

            if (isChecklist || isPrefix || hasHint) {
                val clean = trimmed
                    .removePrefix("- [ ]")
                    .removePrefix("* [ ]")
                    .replace(Regex("^(todo|görev)\\s*:\\s*", RegexOption.IGNORE_CASE), "")
                    .replace(Regex("^[-*•]\\s*"), "")
                    .trim()
                    .take(96)
                if (clean.length >= 3) {
                    val due = StructuredAiPipeline.extractBestDateTimeMillis(trimmed) ?: parseNaturalDateMillis(lower)
                    val prio = when {
                        highPriorityHints.any { lower.contains(it) } -> TaskPriority.HIGH
                        lower.contains("düşük") || lower.contains("low") -> TaskPriority.LOW
                        else -> TaskPriority.NORMAL
                    }
                    results.add(ExtractedActionItem(clean, due, prio))
                }
            }
        }
        return results.distinctBy { it.title.lowercase(trLocale) }.take(8)
    }

    fun parseNaturalDateMillis(lowerText: String): Long? {
        val cal = Calendar.getInstance()
        var foundDay = false

        when {
            Regex("""\b(bugün|bugun|today)\b""").containsMatchIn(lowerText) -> foundDay = true
            Regex("""\b(yarın|yarin|tomorrow)\b""").containsMatchIn(lowerText) -> {
                cal.add(Calendar.DAY_OF_YEAR, 1)
                foundDay = true
            }
            Regex("""\b(haftaya|next week)\b""").containsMatchIn(lowerText) -> {
                cal.add(Calendar.DAY_OF_YEAR, 7)
                foundDay = true
            }
            else -> {
                val days = listOf(
                    "pazartesi" to Calendar.MONDAY, "monday" to Calendar.MONDAY,
                    "salı" to Calendar.TUESDAY, "sali" to Calendar.TUESDAY, "tuesday" to Calendar.TUESDAY,
                    "çarşamba" to Calendar.WEDNESDAY, "carsamba" to Calendar.WEDNESDAY, "wednesday" to Calendar.WEDNESDAY,
                    "perşembe" to Calendar.THURSDAY, "persembe" to Calendar.THURSDAY, "thursday" to Calendar.THURSDAY,
                    "cuma" to Calendar.FRIDAY, "friday" to Calendar.FRIDAY,
                    "cumartesi" to Calendar.SATURDAY, "saturday" to Calendar.SATURDAY,
                    "pazar" to Calendar.SUNDAY, "sunday" to Calendar.SUNDAY
                )
                for ((name, dow) in days) {
                    if (Regex("""\b$name\b""").containsMatchIn(lowerText)) {
                        var shift = dow - cal.get(Calendar.DAY_OF_WEEK)
                        if (shift <= 0) shift += 7
                        cal.add(Calendar.DAY_OF_YEAR, shift)
                        foundDay = true
                        break
                    }
                }
            }
        }

        // Only treat a clock time without a day word as a scheduled time if preceded by an explicit cue (saat/@/at),
        // so Android status bar clocks (e.g. "14:17") or table numbers NEVER create false deadlines.
        val cuedClockMatch = Regex("""(?:saat\s+|@\s*|\bat\s+)([01]?\d|2[0-3])[:.]([0-5]\d)\b""").find(lowerText)
        val bareClockMatch = if (foundDay) Regex("""\b([01]?\d|2[0-3]):([0-5]\d)\b""").find(lowerText) else null
        val chosenClock = cuedClockMatch ?: bareClockMatch

        if (chosenClock != null) {
            cal.set(Calendar.HOUR_OF_DAY, chosenClock.groupValues[1].toInt())
            cal.set(Calendar.MINUTE, chosenClock.groupValues[2].toInt())
            cal.set(Calendar.SECOND, 0)
            cal.set(Calendar.MILLISECOND, 0)
            return cal.timeInMillis
        }

        if (foundDay) {
            cal.set(Calendar.HOUR_OF_DAY, 10)
            cal.set(Calendar.MINUTE, 0)
            cal.set(Calendar.SECOND, 0)
            cal.set(Calendar.MILLISECOND, 0)
            return cal.timeInMillis
        }
        return null
    }

    fun formatRawTranscriptToMarkdown(rawTranscript: String): Pair<String, String> {
        val text = rawTranscript.trim()
        if (text.isEmpty()) return "Voice Note" to ""
        val lines = text.split(Regex("[.!?\\n]+")).map { it.trim() }.filter { it.isNotEmpty() }
        val heading = lines.firstOrNull()?.take(48) ?: "Voice Note"
        val body = buildString {
            appendLine("## Voice Transcript")
            appendLine()
            lines.forEach { line ->
                val lower = line.lowercase(trLocale)
                val lineWords = lower.split(Regex("[^\\p{L}0-9]+")).filter { it.isNotBlank() }
                val isAction = lineWords.any { it in exactActionWords } ||
                    actionStemHints.any { stem -> lower.contains(stem) }
                appendLine(if (isAction) "- [ ] $line" else "- $line")
            }
            val tags = suggestTags(heading, text, limit = 3)
            if (tags.isNotEmpty()) {
                appendLine()
                append(tags.joinToString(" ") { "#$it" })
            }
        }
        return heading to body.trim()
    }

    fun semanticSearch(query: String, items: List<VaultItem>): List<VaultItem> {
        val q = query.trim().lowercase(trLocale)
        if (q.isEmpty()) return items
        val qVec = buildVector(q)
        return items.mapNotNull { item ->
            val doc = "${item.title} ${item.content} ${item.ocrText.orEmpty()} ${item.tags.joinToString(" ")} ${item.aiSummary.orEmpty()} ${item.sourceAppName.orEmpty()} ${item.sourceAppPackage.orEmpty()}"
            val docLower = doc.lowercase(trLocale)
            val exact = if (docLower.contains(q)) 2.0 else 0.0
            val titleHit = if (item.title.lowercase(trLocale).contains(q)) 1.5 else 0.0
            val ocrHit = if (item.ocrText?.lowercase(trLocale)?.contains(q) == true) 1.6 else 0.0
            val sourceHit = if (item.sourceAppName?.lowercase(trLocale)?.contains(q) == true) 1.4 else 0.0
            val sim = cosine(qVec, buildVector(docLower))
            val score = exact + titleHit + ocrHit + sourceHit + sim
            if (score > 0.08) item to score else null
        }.sortedByDescending { it.second }.map { it.first }
    }

    fun findRelatedItems(current: VaultItem, all: List<VaultItem>, limit: Int = 3): List<VaultItem> {
        val baseVec = buildVector("${current.title} ${current.content} ${current.ocrText.orEmpty()} ${current.tags.joinToString(" ")}")
        if (baseVec.isEmpty()) return emptyList()
        return all.filter { it.id != current.id && !it.isDeleted }
            .map { other -> other to cosine(baseVec, buildVector("${other.title} ${other.content} ${other.ocrText.orEmpty()} ${other.tags.joinToString(" ")}")) }
            .filter { it.second >= 0.12 }
            .sortedByDescending { it.second }
            .take(limit)
            .map { it.first }
    }

    private fun removeMarkdownMarkup(md: String): String {
        return md
            .replace(Regex("`[^`]*`"), " ")
            .replace(Regex("^#{1,6}\\s*", RegexOption.MULTILINE), "")
            .replace(Regex("^[-*]\\s*\\[[ xX]]\\s*", RegexOption.MULTILINE), "")
            .replace(Regex("^[-*>+]\\s*", RegexOption.MULTILINE), "")
            .replace(Regex("[*_~]+"), "")
    }

    private fun splitTokens(input: String): List<String> {
        return input.lowercase(trLocale)
            .split(Regex("[^\\p{L}0-9]+"))
            .filter { it.length >= 2 }
    }

    private fun buildVector(text: String): Map<String, Double> {
        val tokens = splitTokens(text).filter { it !in commonParticles }
        if (tokens.isEmpty()) return emptyMap()
        return tokens.groupingBy { it }.eachCount().mapValues { it.value.toDouble() }
    }

    private fun cosine(a: Map<String, Double>, b: Map<String, Double>): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        var dot = 0.0
        a.forEach { (k, v) -> b[k]?.let { dot += v * it } }
        val magA = sqrt(a.values.sumOf { it * it })
        val magB = sqrt(b.values.sumOf { it * it })
        return if (magA == 0.0 || magB == 0.0) 0.0 else dot / (magA * magB)
    }
}
