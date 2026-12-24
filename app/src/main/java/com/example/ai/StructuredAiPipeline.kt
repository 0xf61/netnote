package com.example.ai

import android.content.Context
import com.example.calendar.LocalCalendarSyncManager
import com.example.capture.SourceAppCategory
import com.example.capture.SourceAppResolver
import com.example.data.VaultRepository
import com.example.model.CalendarVisibility
import com.example.model.PERSONAL_SPACE_ID
import com.example.model.TaskPriority
import com.example.model.VaultItem
import com.example.model.VaultItemType
import com.example.ui.screens.AttachmentImageHelper
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

enum class AiIntent(val labelTr: String) {
    BILL_PAYMENT("Ödeme"),
    APPOINTMENT_EVENT("Etkinlik"),
    FLIGHT_TRAVEL("Seyahat"),
    DELIVERY("Teslimat"),
    TASK_DEADLINE("Görev"),
    GENERAL_NOTE("Not")
}

data class StructuredExtractionResult(
    val intent: AiIntent,
    val entityName: String?,
    val amountText: String?,
    val dueDateMillis: Long?,
    val endTimeMillis: Long?,
    val structuredTitle: String,
    val structuredDetails: String,
    val priority: TaskPriority,
    val tags: List<String>,
    val shouldAutoCreateTaskAndCalendar: Boolean
)

data class BackgroundAiOutcome(
    val extraction: StructuredExtractionResult,
    val createdTask: VaultItem? = null,
    val addedToDeviceCalendar: Boolean = false,
    val userNotice: String? = null
)

/**
 * Lightweight, 100% offline, bilingual (TR + EN) on-device structured intelligence pipeline.
 *
 * Parses free-form notes, voice transcripts, bank statement SMS screenshots, invoices,
 * appointments, flights, and deadlines into clean structured entities (entity, amount,
 * exact due date/time, priority, tags) and automatically generates Tasks + Calendar entries.
 */
object StructuredAiPipeline {

    private val trLocale: Locale = Locale.forLanguageTag("tr")

    private val knownInstitutions = listOf(
        "Kuveyt Türk" to listOf("kuveyt türk", "kuveyttürk", "kuveyt turk", "kuveytturk"),
        "Garanti BBVA" to listOf("garanti bbva", "garanti", "bonus card", "bonus kart"),
        "İş Bankası" to listOf("iş bankası", "is bankasi", "maximum kart", "maximum"),
        "Yapı Kredi" to listOf("yapı kredi", "yapi kredi", "worldcard", "world kart"),
        "Akbank" to listOf("akbank", "axess", "wings"),
        "Ziraat Bankası" to listOf("ziraat", "bankkart"),
        "Enpara" to listOf("enpara"),
        "QNB" to listOf("qnb", "finansbank", "cardfinans"),
        "VakıfBank" to listOf("vakıfbank", "vakifbank"),
        "Halkbank" to listOf("halkbank", "paraf"),
        "DenizBank" to listOf("denizbank"),
        "TEB" to listOf("teb "),
        "ING" to listOf("ing bank", "ing "),
        "Papara" to listOf("papara"),
        "Turkcell" to listOf("turkcell", "superonline"),
        "Vodafone" to listOf("vodafone"),
        "Türk Telekom" to listOf("türk telekom", "turk telekom"),
        "TurkNet" to listOf("turknet"),
        "İGDAŞ" to listOf("igdaş", "igdas"),
        "İSKİ" to listOf("iski", "i̇ski"),
        "BEDAŞ" to listOf("bedaş", "bedas"),
        "Enerjisa" to listOf("enerjisa"),
        "CK Boğaziçi" to listOf("ck boğaziçi", "ck bogazici"),
        "THY" to listOf("türk hava yolları", "turkish airlines", "thy "),
        "Pegasus" to listOf("pegasus"),
        "AJet" to listOf("ajet", "anadolujet"),
        "TCDD" to listOf("tcdd", "yht"),
        "MHRS" to listOf("mhrs", "hastane", "poliklinik"),
        "e-Devlet" to listOf("e-devlet", "edevlet", "gib", "gelir idaresi"),
        "Netflix" to listOf("netflix"),
        "Spotify" to listOf("spotify"),
        "Apple" to listOf("apple", "icloud"),
        "Google" to listOf("google one", "google play"),
        "Amazon" to listOf("amazon")
    )

    private val billKeywords = listOf(
        "toplam borç", "toplam borc", "dönem borcu", "donem borcu",
        "son ödeme", "son odeme", "ödeme tarihi", "odeme tarihi",
        "asgari ödeme", "asgari odeme", "ekstre", "kredi kartı", "kredi karti",
        "fatura", "taksit", "ödenecek tutar", "odenecek tutar", "borç", "borc",
        "kira", "aidat", "vergi", "sigorta", "kasko", "mtv", "vade",
        "total due", "amount due", "payment due", "statement", "invoice", "bill", "balance due"
    )

    private val priorityAmountLineHints = listOf(
        "toplam borç", "toplam borc", "dönem borcu", "donem borcu",
        "ödenecek", "odenecek", "fatura tutar", "tutar", "borç", "borc",
        "total due", "amount due", "total", "balance"
    )

    private val deadlineDateLineHints = listOf(
        "son ödeme", "son odeme", "ödeme tarihi", "odeme tarihi", "vade",
        "son tarih", "teslim tarih", "due date", "payment due", "deadline", "pay by", "due by",
        "randevu", "toplantı", "toplanti", "uçuş", "ucus", "tarih", "date"
    )

    private val appointmentKeywords = listOf(
        "randevu", "toplantı", "toplanti", "görüşme", "gorusme", "doktor", "dişçi", "disci",
        "hastane", "mülakat", "mulakat", "sunum", "seminer", "etkinlik", "konser", "sinema",
        "meeting", "appointment", "interview", "call with", "dentist", "doctor", "event", "sync"
    )

    private val travelKeywords = listOf(
        "uçuş", "ucus", "bilet", "pnr", "kalkış", "kalkis", "check-in", "checkin",
        "havalimanı", "havalimani", "tren", "otobüs", "otobus", "rezervasyon", "otel",
        "flight", "boarding", "ticket", "reservation", "hotel", "departure"
    )

    private val deliveryKeywords = listOf(
        "kargo", "teslimat", "sipariş", "siparis", "kurye", "takip no",
        "delivery", "shipment", "package", "tracking", "courier"
    )

    private val actionKeywords = listOf(
        "öde", "ode", "yap", "gönder", "gonder", "ara", "hazırla", "hazirla",
        "kontrol", "bitir", "hatırla", "hatirla", "unutma", "teslim", "al", "yenile",
        "todo", "pay", "send", "call", "finish", "submit", "renew", "remind", "buy", "check"
    )

    private val monthMap = mapOf(
        "ocak" to Calendar.JANUARY, "oca" to Calendar.JANUARY, "january" to Calendar.JANUARY, "jan" to Calendar.JANUARY,
        "şubat" to Calendar.FEBRUARY, "subat" to Calendar.FEBRUARY, "şub" to Calendar.FEBRUARY, "sub" to Calendar.FEBRUARY, "february" to Calendar.FEBRUARY, "feb" to Calendar.FEBRUARY,
        "mart" to Calendar.MARCH, "mar" to Calendar.MARCH, "march" to Calendar.MARCH,
        "nisan" to Calendar.APRIL, "nis" to Calendar.APRIL, "april" to Calendar.APRIL, "apr" to Calendar.APRIL,
        "mayıs" to Calendar.MAY, "mayis" to Calendar.MAY, "may" to Calendar.MAY,
        "haziran" to Calendar.JUNE, "haz" to Calendar.JUNE, "june" to Calendar.JUNE, "jun" to Calendar.JUNE,
        "temmuz" to Calendar.JULY, "tem" to Calendar.JULY, "july" to Calendar.JULY, "jul" to Calendar.JULY,
        "ağustos" to Calendar.AUGUST, "agustos" to Calendar.AUGUST, "ağu" to Calendar.AUGUST, "agu" to Calendar.AUGUST, "august" to Calendar.AUGUST, "aug" to Calendar.AUGUST,
        "eylül" to Calendar.SEPTEMBER, "eylul" to Calendar.SEPTEMBER, "eyl" to Calendar.SEPTEMBER, "september" to Calendar.SEPTEMBER, "sep" to Calendar.SEPTEMBER, "sept" to Calendar.SEPTEMBER,
        "ekim" to Calendar.OCTOBER, "eki" to Calendar.OCTOBER, "october" to Calendar.OCTOBER, "oct" to Calendar.OCTOBER,
        "kasım" to Calendar.NOVEMBER, "kasim" to Calendar.NOVEMBER, "kas" to Calendar.NOVEMBER, "november" to Calendar.NOVEMBER, "nov" to Calendar.NOVEMBER,
        "aralık" to Calendar.DECEMBER, "aralik" to Calendar.DECEMBER, "ara" to Calendar.DECEMBER, "december" to Calendar.DECEMBER, "dec" to Calendar.DECEMBER
    )

    // Matches: "8.726,88 TL", "1250,50 ₺", "450 TL", "$49.99", "€ 120,00", "250.00 USD"
    private val currencyAfterRegex = Regex(
        """(\d{1,3}(?:[.,]\d{3})*(?:[.,]\d{1,2})?|\d+(?:[.,]\d{1,2})?)\s*(TL|₺|TRY|USD|\$|EUR|€|GBP|£)""",
        RegexOption.IGNORE_CASE
    )
    private val currencyBeforeRegex = Regex(
        """(₺|\$|€|£|TL|TRY|USD|EUR)\s*(\d{1,3}(?:[.,]\d{3})*(?:[.,]\d{1,2})?|\d+(?:[.,]\d{1,2})?)""",
        RegexOption.IGNORE_CASE
    )

    private val numericDmyRegex = Regex("""\b(0?[1-9]|[12]\d|3[01])[./-](0?[1-9]|1[0-2])[./-](\d{2,4})\b""")
    private val numericYmdRegex = Regex("""\b(20\d{2})[./-](0?[1-9]|1[0-2])[./-](0?[1-9]|[12]\d|3[01])\b""")
    private val namedDayMonthRegex = Regex(
        """\b(0?[1-9]|[12]\d|3[01])\s+([a-zA-ZçğıöşüÇĞİÖŞÜ]{3,10})(?:\s+(20\d{2}))?\b"""
    )
    private val namedMonthDayRegex = Regex(
        """\b([a-zA-Z]{3,9})\s+(0?[1-9]|[12]\d|3[01])(?:,?\s+(20\d{2}))?\b"""
    )
    private val clockRegex = Regex("""(?:saat\s*|@\s*|at\s*)?\b([01]?\d|2[0-3])[:.]([0-5]\d)\b""", RegexOption.IGNORE_CASE)

    fun extract(
        title: String,
        content: String,
        ocrText: String = "",
        sourceAppName: String? = null,
        sourceAppPackage: String? = null
    ): StructuredExtractionResult {
        val cleanContent = content.replace(Regex("""!\[[^\]]*]\([^)]+\)"""), "").trim()
        val combined = listOf(title, cleanContent, ocrText)
            .filter { it.isNotBlank() }
            .joinToString("\n")
        val lower = combined.lowercase(trLocale)

        val cleanSourceApp = sourceAppName?.trim()?.takeIf { it.isNotBlank() }
        val appCategory = if (cleanSourceApp != null || !sourceAppPackage.isNullOrBlank()) {
            SourceAppResolver.inferCategory(sourceAppPackage, cleanSourceApp)
        } else {
            SourceAppCategory.OTHER
        }

        val detectedEntity = detectEntity(combined, lower)
        // If captured directly inside a banking/travel/health/shopping app and OCR missed the brand name, use source app name
        val entity = detectedEntity ?: when (appCategory) {
            SourceAppCategory.BANKING,
            SourceAppCategory.TRAVEL,
            SourceAppCategory.HEALTH,
            SourceAppCategory.SHOPPING -> cleanSourceApp
            else -> null
        }

        val amount = extractBestAmount(combined)
        val hasBillSignal = billKeywords.any { lower.contains(it) } ||
            (amount != null && entity != null) ||
            (appCategory == SourceAppCategory.BANKING && (amount != null || lower.contains("ekstre") || lower.contains("borç") || lower.contains("borc") || lower.contains("son")))
        val hasTravelSignal = travelKeywords.any { lower.contains(it) } || appCategory == SourceAppCategory.TRAVEL
        val hasAppointmentSignal = appointmentKeywords.any { lower.contains(it) } || appCategory == SourceAppCategory.HEALTH
        val hasDeliverySignal = deliveryKeywords.any { lower.contains(it) } ||
            (appCategory == SourceAppCategory.SHOPPING && (lower.contains("kargo") || lower.contains("teslim") || lower.contains("sipariş") || lower.contains("siparis")))
        val hasActionSignal = actionKeywords.any { hint ->
            lower.split(Regex("[^\\p{L}0-9]+")).any { w -> w == hint || w.startsWith(hint) }
        }

        val defaultHour = if (hasBillSignal) 9 else 10
        val dueMillis = extractBestDateTimeMillis(combined, defaultHour)
        val endMillis = dueMillis?.let { it + 45L * 60L * 1000L }

        val intent = when {
            hasBillSignal && (amount != null || dueMillis != null) -> AiIntent.BILL_PAYMENT
            hasTravelSignal && dueMillis != null -> AiIntent.FLIGHT_TRAVEL
            hasAppointmentSignal && dueMillis != null -> AiIntent.APPOINTMENT_EVENT
            hasDeliverySignal && dueMillis != null -> AiIntent.DELIVERY
            dueMillis != null && (hasActionSignal || cleanContent.contains("- [ ]")) -> AiIntent.TASK_DEADLINE
            dueMillis != null && (appCategory == SourceAppCategory.MESSAGING || appCategory == SourceAppCategory.EMAIL) -> AiIntent.APPOINTMENT_EVENT
            dueMillis != null && combined.length >= 12 -> AiIntent.APPOINTMENT_EVENT
            else -> AiIntent.GENERAL_NOTE
        }

        val dateFmt = SimpleDateFormat("dd.MM.yyyy", trLocale)
        val timeFmt = SimpleDateFormat("HH:mm", trLocale)
        val hasExplicitClock = clockRegex.containsMatchIn(combined)

        val structuredTitle = buildStructuredTitle(
            intent = intent,
            entity = entity,
            amount = amount,
            rawTitle = title,
            combined = combined,
            sourceAppName = cleanSourceApp,
            appCategory = appCategory
        )

        val structuredDetails = buildString {
            if (entity != null) append(entity)
            if (amount != null) {
                if (isNotEmpty()) append(" · ")
                append("Tutar: $amount")
            }
            if (dueMillis != null) {
                if (isNotEmpty()) append(" · ")
                val dStr = dateFmt.format(Date(dueMillis))
                val label = if (intent == AiIntent.BILL_PAYMENT) "Son Ödeme" else "Tarih"
                append("$label: $dStr")
                if (hasExplicitClock) {
                    append(" ${timeFmt.format(Date(dueMillis))}")
                }
            }
            if (cleanSourceApp != null && !cleanSourceApp.equals(entity, ignoreCase = true)) {
                if (isNotEmpty()) append(" · ")
                append("Kaynak: $cleanSourceApp")
            }
            if (isEmpty()) {
                val baseSummary = LocalAiEngine.summarize(title, cleanContent.ifBlank { ocrText }, sentenceLimit = 1)
                append(baseSummary)
                if (cleanSourceApp != null) {
                    if (isNotEmpty()) append(" · ")
                    append("Kaynak: $cleanSourceApp")
                }
            }
        }

        val priority = when {
            intent == AiIntent.BILL_PAYMENT || intent == AiIntent.FLIGHT_TRAVEL -> TaskPriority.HIGH
            lower.contains("acil") || lower.contains("kritik") || lower.contains("urgent") || lower.contains("asap") -> TaskPriority.HIGH
            else -> TaskPriority.NORMAL
        }

        val tags = buildList {
            when (intent) {
                AiIntent.BILL_PAYMENT -> {
                    add("finans")
                    add("ödeme")
                }
                AiIntent.APPOINTMENT_EVENT -> add("etkinlik")
                AiIntent.FLIGHT_TRAVEL -> add("seyahat")
                AiIntent.DELIVERY -> add("teslimat")
                AiIntent.TASK_DEADLINE -> add("görev")
                AiIntent.GENERAL_NOTE -> Unit
            }
            entity?.lowercase(trLocale)?.replace(" ", "-")?.let { add(it) }
            cleanSourceApp?.lowercase(trLocale)?.replace(" ", "-")?.let { add(it) }
            LocalAiEngine.suggestTags(title, combined, limit = 3).forEach { add(it) }
        }.distinct().take(5)

        val shouldAutoCreate = when (intent) {
            AiIntent.BILL_PAYMENT -> dueMillis != null || amount != null
            AiIntent.FLIGHT_TRAVEL, AiIntent.APPOINTMENT_EVENT, AiIntent.DELIVERY, AiIntent.TASK_DEADLINE -> dueMillis != null
            AiIntent.GENERAL_NOTE -> false
        }

        return StructuredExtractionResult(
            intent = intent,
            entityName = entity,
            amountText = amount,
            dueDateMillis = dueMillis,
            endTimeMillis = endMillis,
            structuredTitle = structuredTitle,
            structuredDetails = structuredDetails,
            priority = priority,
            tags = tags,
            shouldAutoCreateTaskAndCalendar = shouldAutoCreate
        )
    }

    private val inlineImageRegex = Regex("""!\[[^\]]*]\(([^)]+)\)""")

    /**
     * Automatically runs in the background after any Note, Voice, or Screenshot save:
     * 1. Runs offline ML Kit OCR silently on attached or inline images and stores it in hidden `ocrText`
     *    (NEVER polluting the visible note body!).
     * 2. Extracts structured bill/event/task fields (entity, amount, exact due date/time).
     * 3. Directly sets `dueDateMillis` / `endTimeMillis` on the Note itself, tags `#task` when actionable,
     *    and writes to Google/Local Calendar without creating duplicate separate Task records.
     */
    suspend fun processSavedItemInBackground(
        context: Context,
        repository: VaultRepository,
        sourceItem: VaultItem,
        existingItems: List<VaultItem>,
        knownOcrText: String = "",
        forceCalendarSync: Boolean = false
    ): BackgroundAiOutcome? {
        if (sourceItem.isDeleted) return null

        val attachedImageFile = sourceItem.imageFileName?.takeIf { it.isNotBlank() }
            ?: inlineImageRegex.find(sourceItem.content)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }

        val freshOcrText = when {
            knownOcrText.isNotBlank() -> knownOcrText.trim()
            !sourceItem.ocrText.isNullOrBlank() -> sourceItem.ocrText.trim()
            attachedImageFile != null -> {
                val bmp = AttachmentImageHelper.loadAttachmentBitmap(context, attachedImageFile)
                if (bmp != null) LocalVisionAiEngine.extractTextOnly(bmp).trim() else ""
            }
            else -> ""
        }

        val mergedOcrText = listOf(sourceItem.ocrText.orEmpty().trim(), freshOcrText)
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString("\n")
            .takeIf { it.isNotBlank() }

        val inferredFromOcr = if (sourceItem.sourceAppName.isNullOrBlank() && !mergedOcrText.isNullOrBlank()) {
            SourceAppResolver.inferFromOcrText(mergedOcrText)
        } else null
        val effectiveSourceAppName = sourceItem.sourceAppName ?: inferredFromOcr?.displayName
        val effectiveSourceAppPackage = sourceItem.sourceAppPackage ?: inferredFromOcr?.packageName

        val extraction = extract(
            title = sourceItem.title,
            content = sourceItem.content,
            ocrText = mergedOcrText.orEmpty(),
            sourceAppName = effectiveSourceAppName,
            sourceAppPackage = effectiveSourceAppPackage
        )

        val hadDueDateBefore = sourceItem.dueDateMillis != null
        val detectedDue = extraction.dueDateMillis
        val resolvedDue = sourceItem.dueDateMillis
            ?: detectedDue
            ?: if (extraction.shouldAutoCreateTaskAndCalendar) defaultTomorrowMorning() else null
        val resolvedEnd = sourceItem.endTimeMillis
            ?: extraction.endTimeMillis
            ?: resolvedDue?.let { it + 45L * 60L * 1000L }

        val mergedTags = buildList {
            addAll(sourceItem.tags)
            if (extraction.shouldAutoCreateTaskAndCalendar && none { it.equals("task", ignoreCase = true) }) {
                add("task")
            }
            if (extraction.shouldAutoCreateTaskAndCalendar || detectedDue != null) {
                extraction.tags.forEach { tag ->
                    if (none { it.equals(tag, ignoreCase = true) }) add(tag)
                }
            }
        }.take(6)

        val isGenericTitle = sourceItem.title.isBlank() ||
            sourceItem.title.equals("Yakalama", ignoreCase = true) ||
            sourceItem.title.equals("Başlıksız Not", ignoreCase = true) ||
            sourceItem.title.equals("Ekran Görüntüsü Notu", ignoreCase = true)
        val resolvedTitle = if (isGenericTitle && extraction.shouldAutoCreateTaskAndCalendar && extraction.structuredTitle.isNotBlank()) {
            extraction.structuredTitle
        } else {
            sourceItem.title
        }

        val resolvedPriority = if (extraction.shouldAutoCreateTaskAndCalendar && sourceItem.priority == TaskPriority.NORMAL) {
            extraction.priority
        } else {
            sourceItem.priority
        }

        val resolvedSummary = extraction.structuredDetails.takeIf { it.isNotBlank() } ?: sourceItem.aiSummary
        val resolvedImageFile = sourceItem.imageFileName ?: attachedImageFile

        val updatedNote = sourceItem.copy(
            type = VaultItemType.NOTE,
            title = resolvedTitle,
            imageFileName = resolvedImageFile,
            ocrText = mergedOcrText,
            aiSummary = resolvedSummary,
            sourceAppName = effectiveSourceAppName,
            sourceAppPackage = effectiveSourceAppPackage,
            dueDateMillis = resolvedDue,
            endTimeMillis = resolvedEnd,
            priority = resolvedPriority,
            tags = mergedTags,
            calendarVisibility = if (sourceItem.spaceId == PERSONAL_SPACE_ID) {
                sourceItem.calendarVisibility
            } else {
                CalendarVisibility.SPACE_SHARED
            }
        )

        val changed = updatedNote != sourceItem
        val persistedNote = if (changed) repository.saveItem(updatedNote) else sourceItem

        val shouldSyncCalendar = resolvedDue != null &&
            (extraction.shouldAutoCreateTaskAndCalendar || detectedDue != null) &&
            (!hadDueDateBefore || forceCalendarSync)

        if (!shouldSyncCalendar) {
            return BackgroundAiOutcome(extraction = extraction, createdTask = persistedNote)
        }

        val calTarget = LocalCalendarSyncManager.writeItemToLocalCalendarWithTarget(context, persistedNote)
        val displayTitle = persistedNote.title.ifBlank { extraction.structuredTitle }
        val notice = when {
            extraction.shouldAutoCreateTaskAndCalendar && calTarget != null -> "#task & Takvim eklendi: $displayTitle"
            extraction.shouldAutoCreateTaskAndCalendar -> "#task & Tarih ayarlandı: $displayTitle"
            calTarget != null -> "Tarih & Takvim eklendi: $displayTitle"
            else -> "Tarih otomatik ayarlandı: $displayTitle"
        }

        return BackgroundAiOutcome(
            extraction = extraction,
            createdTask = persistedNote,
            addedToDeviceCalendar = calTarget != null,
            userNotice = notice
        )
    }

    fun extractBestDateTimeMillis(text: String, defaultHour: Int = 10): Long? {
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }

        // Pass 1: Prioritize lines carrying explicit deadline/payment/event labels
        val prioritizedLines = lines.sortedByDescending { line ->
            val l = line.lowercase(trLocale)
            when {
                l.contains("son ödeme") || l.contains("son odeme") || l.contains("payment due") || l.contains("due date") -> 10
                deadlineDateLineHints.any { l.contains(it) } -> 5
                else -> 0
            }
        }

        val clockMatchGlobal = clockRegex.find(text)
        val globalHour = clockMatchGlobal?.groupValues?.get(1)?.toIntOrNull()
        val globalMin = clockMatchGlobal?.groupValues?.get(2)?.toIntOrNull()

        for (line in prioritizedLines) {
            val parsed = parseExplicitDateOnLine(line, defaultHour, globalHour, globalMin)
            if (parsed != null) return parsed
        }

        // Pass 2: Natural language relative dates (yarın, cuma, tomorrow, 3 gün sonra, etc.)
        val relativeDaysMatch = Regex("""\b(\d{1,2})\s*(gün|gun|day|days)\s*(sonra|later|içinde|icinde)?\b""", RegexOption.IGNORE_CASE).find(text)
        if (relativeDaysMatch != null) {
            val days = relativeDaysMatch.groupValues[1].toIntOrNull()
            if (days != null && days in 1..90) {
                return Calendar.getInstance().apply {
                    add(Calendar.DAY_OF_YEAR, days)
                    set(Calendar.HOUR_OF_DAY, globalHour ?: defaultHour)
                    set(Calendar.MINUTE, globalMin ?: 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }.timeInMillis
            }
        }

        return LocalAiEngine.parseNaturalDateMillis(text.lowercase(trLocale))
    }

    private fun parseExplicitDateOnLine(
        line: String,
        defaultHour: Int,
        fallbackHour: Int?,
        fallbackMin: Int?
    ): Long? {
        val lineClock = clockRegex.find(line)
        val hour = lineClock?.groupValues?.get(1)?.toIntOrNull() ?: fallbackHour ?: defaultHour
        val minute = lineClock?.groupValues?.get(2)?.toIntOrNull() ?: fallbackMin ?: 0

        numericDmyRegex.find(line)?.let { m ->
            val day = m.groupValues[1].toIntOrNull() ?: return@let
            val month = m.groupValues[2].toIntOrNull() ?: return@let
            var year = m.groupValues[3].toIntOrNull() ?: return@let
            if (year < 100) year += 2000
            if (year in 2024..2040 && month in 1..12 && day in 1..31) {
                return buildCalendarMillis(year, month - 1, day, hour, minute)
            }
        }

        numericYmdRegex.find(line)?.let { m ->
            val year = m.groupValues[1].toIntOrNull() ?: return@let
            val month = m.groupValues[2].toIntOrNull() ?: return@let
            val day = m.groupValues[3].toIntOrNull() ?: return@let
            if (year in 2024..2040 && month in 1..12 && day in 1..31) {
                return buildCalendarMillis(year, month - 1, day, hour, minute)
            }
        }

        namedDayMonthRegex.findAll(line).forEach { m ->
            val day = m.groupValues[1].toIntOrNull() ?: return@forEach
            val monthWord = m.groupValues[2].lowercase(trLocale)
            val monthIdx = monthMap[monthWord] ?: return@forEach
            val year = m.groupValues[3].toIntOrNull() ?: inferUpcomingYear(monthIdx, day)
            return buildCalendarMillis(year, monthIdx, day, hour, minute)
        }

        namedMonthDayRegex.findAll(line).forEach { m ->
            val monthWord = m.groupValues[1].lowercase(Locale.US)
            val monthIdx = monthMap[monthWord] ?: return@forEach
            val day = m.groupValues[2].toIntOrNull() ?: return@forEach
            val year = m.groupValues[3].toIntOrNull() ?: inferUpcomingYear(monthIdx, day)
            return buildCalendarMillis(year, monthIdx, day, hour, minute)
        }

        return null
    }

    private fun extractBestAmount(text: String): String? {
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val rankedLines = lines.sortedByDescending { line ->
            val l = line.lowercase(trLocale)
            when {
                l.contains("toplam borç") || l.contains("toplam borc") || l.contains("total due") || l.contains("ödenecek") -> 10
                priorityAmountLineHints.any { l.contains(it) } -> 5
                l.contains("asgari") || l.contains("minimum") -> 1
                else -> 2
            }
        }

        for (line in rankedLines) {
            currencyAfterRegex.find(line)?.let { m ->
                val num = m.groupValues[1].trim()
                val cur = normalizeCurrency(m.groupValues[2])
                return "$num $cur"
            }
            currencyBeforeRegex.find(line)?.let { m ->
                val cur = normalizeCurrency(m.groupValues[1])
                val num = m.groupValues[2].trim()
                return "$num $cur"
            }
        }
        return null
    }

    private fun normalizeCurrency(raw: String): String = when (raw.trim().uppercase(Locale.US)) {
        "₺", "TL", "TRY" -> "TL"
        "$", "USD" -> "USD"
        "€", "EUR" -> "EUR"
        "£", "GBP" -> "GBP"
        else -> raw.trim().uppercase(Locale.US)
    }

    private fun detectEntity(raw: String, lower: String): String? {
        knownInstitutions.forEach { (display, patterns) ->
            if (patterns.any { lower.contains(it) }) return display
        }
        // Fallback: look for "Gönderen:" or uppercase SMS header line
        val firstLine = raw.lines().map { it.trim() }.firstOrNull { it.length in 3..32 && !it.contains("![") }
        if (firstLine != null && firstLine.none { it.isDigit() } && firstLine.split(" ").size <= 3) {
            return firstLine
        }
        return null
    }

    private fun buildStructuredTitle(
        intent: AiIntent,
        entity: String?,
        amount: String?,
        rawTitle: String,
        combined: String,
        sourceAppName: String? = null,
        appCategory: SourceAppCategory = SourceAppCategory.OTHER
    ): String {
        val cleanRawTitle = rawTitle.trim().takeIf {
            it.isNotBlank() && !it.equals("Yakalama", true) && !it.equals("Ekran Görüntüsü Notu", true)
        }
        return when (intent) {
            AiIntent.BILL_PAYMENT -> {
                val base = entity?.let { "$it Ödemesi" }
                    ?: if (appCategory == SourceAppCategory.BANKING && sourceAppName != null) "$sourceAppName Ödemesi"
                    else (cleanRawTitle ?: "Fatura Ödemesi")
                if (amount != null && !base.contains(amount)) "$base ($amount)" else base
            }
            AiIntent.FLIGHT_TRAVEL -> {
                entity?.let { "$it Seyahat" } ?: (cleanRawTitle ?: "Uçuş / Seyahat")
            }
            AiIntent.DELIVERY -> {
                entity?.let { "$it Teslimatı" } ?: (cleanRawTitle ?: "Kargo Teslimatı")
            }
            AiIntent.APPOINTMENT_EVENT -> {
                cleanRawTitle
                    ?: entity?.let { "$it Randevusu" }
                    ?: firstMeaningfulLine(combined, sourceAppName?.let { "$it Etkinliği" } ?: "Etkinlik")
            }
            AiIntent.TASK_DEADLINE -> {
                cleanRawTitle ?: firstMeaningfulLine(combined, "Görev")
            }
            AiIntent.GENERAL_NOTE -> {
                cleanRawTitle ?: firstMeaningfulLine(combined, sourceAppName ?: "Not")
            }
        }.take(68)
    }

    private fun firstMeaningfulLine(text: String, fallback: String): String {
        return text.lines()
            .map { it.trim().removePrefix("- [ ] ").removePrefix("- ").removePrefix("# ") }
            .firstOrNull { it.length >= 4 && !it.startsWith("![") }
            ?.take(60)
            ?: fallback
    }

    private fun buildCalendarMillis(year: Int, monthZeroBased: Int, day: Int, hour: Int, minute: Int): Long {
        return Calendar.getInstance().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, monthZeroBased)
            set(Calendar.DAY_OF_MONTH, day)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    private fun inferUpcomingYear(monthZeroBased: Int, day: Int): Int {
        val now = Calendar.getInstance()
        val year = now.get(Calendar.YEAR)
        val candidate = Calendar.getInstance().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, monthZeroBased)
            set(Calendar.DAY_OF_MONTH, day)
        }
        return if (candidate.timeInMillis < now.timeInMillis - 7L * 24L * 60L * 60L * 1000L) year + 1 else year
    }

    private fun defaultTomorrowMorning(): Long {
        return Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, 1)
            set(Calendar.HOUR_OF_DAY, 9)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    private fun sameCalendarDay(a: Long?, b: Long?): Boolean {
        if (a == null || b == null) return false
        val ca = Calendar.getInstance().apply { timeInMillis = a }
        val cb = Calendar.getInstance().apply { timeInMillis = b }
        return ca.get(Calendar.YEAR) == cb.get(Calendar.YEAR) &&
            ca.get(Calendar.DAY_OF_YEAR) == cb.get(Calendar.DAY_OF_YEAR)
    }
}
