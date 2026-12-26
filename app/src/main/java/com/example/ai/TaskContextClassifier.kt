package com.example.ai

import com.example.model.VaultItem
import java.util.Locale
import kotlin.math.sqrt

/**
 * Zero-GPS, privacy-first GTD task contexts.
 * Instead of requiring location permissions or battery-draining GPS geofences,
 * tasks are classified locally via bilingual (TR/EN) token + character-trigram
 * cosine similarity against semantic context prototypes, and ranked behind deadlines.
 */
enum class TaskContext(val label: String, val tagKey: String) {
    HOME("Home", "ctx:home"),
    OUTSIDE("Outside", "ctx:outside"),
    WORK("Work", "ctx:work"),
    ANYWHERE("Anywhere", "ctx:anywhere")
}

object TaskContextClassifier {

    private val trLocale = Locale.forLanguageTag("tr")

    private val prototypes: Map<TaskContext, Map<String, Double>> by lazy {
        mapOf(
            TaskContext.HOME to buildPrototypeVector(
                listOf(
                    "ev evde home house mutfak kitchen banyo temizlik clean cleaning supur mop",
                    "camasir laundry yika wash bulasik dish utu iron yatak oda room salon",
                    "tamir repair fix ampul bulb priz tesisat bozuk mobilya ikea montaj kurulum",
                    "cop trash garbage geri donusum recycle cicek flower bitki plant sula water",
                    "yemek cook dinner aksam kahvalti pisir buzdolabi fridge kiler pantry dolap",
                    "kedi cat kopek dog mama evcil pet aile family cocuk kids balkon"
                ).joinToString(" ")
            ),
            TaskContext.OUTSIDE to buildPrototypeVector(
                listOf(
                    "market grocery supermarket migros bim a101 sok carrefour bakkal manav",
                    "alisveris shopping al buy satin kagit paper pecete deterjan sut milk ekmek bread",
                    "meyve sebze yumurta peynir et tavuk cay kahve su water icecek snack",
                    "eczane pharmacy ilac medicine recete hastane hospital doktor doctor klinik dis dentist",
                    "kargo cargo paket package ptt aras yurtici mng teslim dropoff pickup iade return",
                    "banka bank atm subeye sube noter notary belediye vergi dairesi postane",
                    "benzin gas fuel akaryakit lastik tire oto car servis wash yikama sanayi muayene",
                    "spor gym fitness kosu run disari outside disarida park berber hairdresser terzi",
                    "magaza store mall avm kirtasiye kitapci nalbur bauhaus eczaneden marketten"
                ).joinToString(" ")
            ),
            TaskContext.WORK to buildPrototypeVector(
                listOf(
                    "is office ofis work toplanti meeting standup sync sprint jira ticket task",
                    "proje project rapor report sunum presentation deck slide excel tablo docs",
                    "kod code pr review deploy release merge bug fix server api database db",
                    "musteri client ekip team manager mudur patron ik hr sozlesme contract",
                    "fatura invoice muhasebe accounting teklif proposal butce budget deadline",
                    "slack teams zoom meet takvim calendar plan roadmap analiz design"
                ).joinToString(" ")
            ),
            TaskContext.ANYWHERE to buildPrototypeVector(
                listOf(
                    "kredi karti credit card odeme pay payment fatura bill elektrik su dogalgaz internet",
                    "havale eft transfer banka uygulamasi online web site uygulama app",
                    "ara call telefon phone mesaj message whatsapp sms mail email eposta gonder send",
                    "abonelik subscription iptal cancel yenile renew sigorta insurance randevu booking",
                    "siparis order online trendyol hepsiburada amazon getirden yemeksepeti",
                    "sifre password backup yedek oku read izle watch planla plan dusun remember"
                ).joinToString(" ")
            )
        )
    }

    /**
     * Classifies a task item using manual `ctx:*` override tags first,
     * then bilingual semantic vector similarity (token + char trigram cosine).
     */
    fun classify(item: VaultItem): TaskContext {
        val lowerTags = item.tags.map { it.lowercase(trLocale).trim() }
        TaskContext.entries.firstOrNull { ctx -> ctx.tagKey in lowerTags }?.let { return it }

        val text = buildString {
            append(item.displayTaskTitle)
            append(' ')
            append(item.title)
            append(' ')
            append(item.content)
            append(' ')
            append(item.ocrText.orEmpty())
            append(' ')
            append(item.tags.joinToString(" "))
            if (!item.locationName.isNullOrBlank()) {
                append(' ')
                append(item.locationName)
            }
        }
        return classifyText(text)
    }

    fun classifyText(rawText: String): TaskContext {
        val vec = buildPrototypeVector(rawText)
        if (vec.isEmpty()) return TaskContext.ANYWHERE

        var bestContext = TaskContext.ANYWHERE
        var bestScore = 0.0
        for ((ctx, proto) in prototypes) {
            val score = cosine(vec, proto)
            if (score > bestScore) {
                bestScore = score
                bestContext = ctx
            }
        }
        // Low confidence defaults cleanly to Anywhere so non-location tasks are never hidden.
        return if (bestScore >= 0.08) bestContext else TaskContext.ANYWHERE
    }

    /**
     * Ranks tasks with deadlines strictly first (overdue/today), then context match,
     * then Anywhere tasks, then other contexts, then most recently updated.
     */
    fun sortTasksForContext(
        tasks: List<VaultItem>,
        selectedContext: TaskContext?,
        tomorrowStartMillis: Long
    ): List<VaultItem> {
        return tasks.sortedWith(
            compareBy<VaultItem>(
                { task ->
                    val due = task.dueDateMillis
                    if (due != null && due < tomorrowStartMillis) 0 else 1
                },
                { task ->
                    val due = task.dueDateMillis
                    if (due != null && due < tomorrowStartMillis) due else Long.MAX_VALUE
                },
                { task ->
                    if (selectedContext == null) {
                        0
                    } else {
                        val ctx = classify(task)
                        when {
                            ctx == selectedContext -> 0
                            ctx == TaskContext.ANYWHERE -> 1
                            else -> 2
                        }
                    }
                },
                { task -> task.dueDateMillis ?: Long.MAX_VALUE }
            ).thenByDescending { it.updatedAt }
        )
    }

    private fun buildPrototypeVector(raw: String): Map<String, Double> {
        val normalized = normalizeTurkish(raw)
        val tokens = normalized
            .split(Regex("[^a-z0-9]+"))
            .filter { it.length >= 2 }
        if (tokens.isEmpty()) return emptyMap()

        val counts = mutableMapOf<String, Double>()
        for (token in tokens) {
            // Exact token gets strongest weight
            counts["w:$token"] = (counts["w:$token"] ?: 0.0) + 2.0
            // Turkish/English 4-char prefix stem captures inflections (marketten -> mark, temizle -> temi)
            if (token.length >= 4) {
                val stem = token.take(4)
                counts["s:$stem"] = (counts["s:$stem"] ?: 0.0) + 1.2
            }
            // Character trigrams give robust fuzzy semantic matching without regex lists
            if (token.length >= 3) {
                for (i in 0..(token.length - 3)) {
                    val tri = token.substring(i, i + 3)
                    counts["c:$tri"] = (counts["c:$tri"] ?: 0.0) + 0.45
                }
            }
        }
        return counts
    }

    private fun cosine(a: Map<String, Double>, b: Map<String, Double>): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        var dot = 0.0
        var normA = 0.0
        var normB = 0.0
        for ((k, v) in a) {
            normA += v * v
            val bv = b[k]
            if (bv != null) dot += v * bv
        }
        for (v in b.values) {
            normB += v * v
        }
        val denom = sqrt(normA) * sqrt(normB)
        return if (denom == 0.0) 0.0 else dot / denom
    }

    private fun normalizeTurkish(input: String): String {
        return input.lowercase(trLocale)
            .replace('ç', 'c')
            .replace('ğ', 'g')
            .replace('ı', 'i')
            .replace('ö', 'o')
            .replace('ş', 's')
            .replace('ü', 'u')
    }
}
