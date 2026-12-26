package com.example.ai

import android.content.Context
import com.example.calendar.LocalCalendarSyncManager
import com.example.capture.SourceAppCategory
import com.example.capture.SourceAppResolver
import com.example.data.VaultRepository
import com.example.data.local.RemoteAiConfig
import com.example.data.local.VaultPreferences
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
    BILL_PAYMENT("Payment"),
    APPOINTMENT_EVENT("Event"),
    FLIGHT_TRAVEL("Travel"),
    DELIVERY("Delivery"),
    TASK_DEADLINE("Task"),
    GENERAL_NOTE("Note")
}

data class StructuredExtractionResult(
    val intent: AiIntent,
    val entityName: String?,
    val cardLast4: String? = null,
    val amountText: String?,
    val minPaymentText: String? = null,
    val dueDateMillis: Long?,
    val endTimeMillis: Long?,
    val aiHeadline: String,
    val aiTaskTitle: String,
    val structuredTitle: String,
    val structuredDetails: String,
    val detailLines: List<String> = emptyList(),
    val sectionTitle: String = "DETAILS",
    val copyableLabel: String? = null,
    val copyableValue: String? = null,
    val priority: TaskPriority,
    val tags: List<String>,
    val shouldAutoCreateTaskAndCalendar: Boolean
)

data class BackgroundAiOutcome(
    val extraction: StructuredExtractionResult,
    val createdTask: VaultItem? = null,
    val addedToDeviceCalendar: Boolean = false,
    val usedLocalVlm: Boolean = false,
    val userNotice: String? = null
)

/**
 * Lightweight, 100% offline, bilingual (TR + EN) on-device structured intelligence pipeline.
 *
 * Parses free-form notes, voice transcripts, bank statement SMS screenshots, invoices,
 * appointments, flights, and deadlines into Essential Space-grade:
 * 1. Descriptive uppercase AI Headline (e.g. "KUVEYT TÜRK CREDIT CARD STATEMENT NOTICE")
 * 2. Bullet-by-bullet Statement / Event Details (Card, Total Debt, Minimum Payment, Due Date, PNR, etc.)
 * 3. Action-oriented Smart Task Title (e.g. "Pay Kuveyt Türk card statement ending in 9941 · 8.726,88 TL")
 * 4. Automatic due date/time, `#task` tagging, and Calendar sync.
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
        "kira", "aidat", "vergi", "sigorta", "kasko", "mtv", "vade", "kart öde", "kart ode",
        "total due", "amount due", "payment due", "statement", "invoice", "bill", "balance due"
    )

    private val creditCardKeywords = listOf(
        "kredi kartı", "kredi karti", "ekstre", "asgari", "dönem borcu", "donem borcu",
        "kartınız", "kartiniz", "kartı", "karti", "bonus", "maximum", "axess", "worldcard",
        "sağlam kart", "saglam kart", "credit card", "statement"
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

    private val transitCardMap = listOf(
        "İstanbulkart" to listOf("istanbulkart", "istanbul kart", "belbim", "istanbulkart.istanbul"),
        "Kentkart" to listOf("kentkart", "kent kart"),
        "Ankarakart" to listOf("ankarakart", "ankara kart", "ego kart"),
        "İzmirim Kart" to listOf("izmirim kart", "izmirimkart"),
        "Bursakart" to listOf("bursakart", "bursa kart"),
        "Antalyakart" to listOf("antalyakart", "antalya kart"),
        "Kocaelikart" to listOf("kocaelikart", "kocaeli kart")
    )

    private val ibbHints = listOf(
        "ibb", "i̇bb", "istanbul büyükşehir", "istanbul buyuksehir", "belbim", "istanbulkart", "beyaz masa"
    )

    private val idAndDocumentHints = listOf(
        "t.c. kimlik", "tc kimlik", "kimlik kartı", "kimlik karti", "nüfus cüzdanı", "nufus cuzdani",
        "sürücü belgesi", "surucu belgesi", "ehliyet", "pasaport", "passport",
        "öğrenci kartı", "ogrenci karti", "personel kartı", "personel karti",
        "müze kart", "muzekart", "ruhsat", "toplu taşıma", "toplu tasima", "ulaşım kart", "ulasim kart"
    )

    private val referenceTableHints = listOf(
        "lastik basıncı", "lastik basinci", "tire pressure", "bar / psi", "bar/psi", "kpa", "psi"
    )

    private val strictStatementKeywords = listOf(
        "toplam borç", "toplam borc", "dönem borcu", "donem borcu",
        "son ödeme", "son odeme", "ödeme tarihi", "odeme tarihi",
        "asgari ödeme", "asgari odeme", "ekstre", "ödenecek tutar", "odenecek tutar",
        "total due", "amount due", "payment due", "statement"
    )

    private val exactActionWords = setOf(
        "öde", "ode", "yap", "ara", "al", "todo", "pay", "send", "call", "buy"
    )

    private val actionStems = listOf(
        "ödeme", "odeme", "ödeye", "odeye", "gönder", "gonder", "hazırla", "hazirla",
        "kontrol et", "bitir", "hatırla", "hatirla", "unutma", "teslim et", "yenile",
        "randevu al", "finish", "submit", "renew", "remind", "check-in"
    )

    // Full month names can match with or without a 4-digit year.
    private val fullMonthMap = mapOf(
        "ocak" to Calendar.JANUARY, "january" to Calendar.JANUARY,
        "şubat" to Calendar.FEBRUARY, "subat" to Calendar.FEBRUARY, "february" to Calendar.FEBRUARY,
        "mart" to Calendar.MARCH, "march" to Calendar.MARCH,
        "nisan" to Calendar.APRIL, "april" to Calendar.APRIL,
        "mayıs" to Calendar.MAY, "mayis" to Calendar.MAY,
        "haziran" to Calendar.JUNE, "june" to Calendar.JUNE,
        "temmuz" to Calendar.JULY, "july" to Calendar.JULY,
        "ağustos" to Calendar.AUGUST, "agustos" to Calendar.AUGUST, "august" to Calendar.AUGUST,
        "eylül" to Calendar.SEPTEMBER, "eylul" to Calendar.SEPTEMBER, "september" to Calendar.SEPTEMBER,
        "ekim" to Calendar.OCTOBER, "october" to Calendar.OCTOBER,
        "kasım" to Calendar.NOVEMBER, "kasim" to Calendar.NOVEMBER, "november" to Calendar.NOVEMBER,
        "aralık" to Calendar.DECEMBER, "aralik" to Calendar.DECEMBER, "december" to Calendar.DECEMBER
    )

    // 3-letter abbreviations (like "ara" in "7/24 ara"!) REQUIRE an explicit 4-digit year so they NEVER create fake dates!
    private val shortMonthMap = mapOf(
        "oca" to Calendar.JANUARY, "jan" to Calendar.JANUARY,
        "şub" to Calendar.FEBRUARY, "sub" to Calendar.FEBRUARY, "feb" to Calendar.FEBRUARY,
        "mar" to Calendar.MARCH,
        "nis" to Calendar.APRIL, "apr" to Calendar.APRIL,
        "may" to Calendar.MAY,
        "haz" to Calendar.JUNE, "jun" to Calendar.JUNE,
        "tem" to Calendar.JULY, "jul" to Calendar.JULY,
        "ağu" to Calendar.AUGUST, "agu" to Calendar.AUGUST, "aug" to Calendar.AUGUST,
        "eyl" to Calendar.SEPTEMBER, "sep" to Calendar.SEPTEMBER, "sept" to Calendar.SEPTEMBER,
        "eki" to Calendar.OCTOBER, "oct" to Calendar.OCTOBER,
        "kas" to Calendar.NOVEMBER, "nov" to Calendar.NOVEMBER,
        "ara" to Calendar.DECEMBER, "dec" to Calendar.DECEMBER
    )

    private val currencyAfterRegex = Regex(
        """(\d{1,3}(?:[.,]\d{3})*(?:[.,]\d{1,2})?|\d+(?:[.,]\d{1,2})?)\s*(TL|₺|TRY|USD|\$|EUR|€|GBP|£)""",
        RegexOption.IGNORE_CASE
    )
    private val currencyBeforeRegex = Regex(
        """(₺|\$|€|£|TL|TRY|USD|EUR)\s*(\d{1,3}(?:[.,]\d{3})*(?:[.,]\d{1,2})?|\d+(?:[.,]\d{1,2})?)""",
        RegexOption.IGNORE_CASE
    )

    private val cardLast4Patterns = listOf(
        Regex("""\b(\d{4})\s*(?:ile\s*biten|nolu|no'?lu|numaralı|numarali)\b""", RegexOption.IGNORE_CASE),
        Regex("""(?:sonu|ending\s+in)\D{0,10}(\d{4})\b""", RegexOption.IGNORE_CASE),
        Regex("""(?:\*{2,}|x{2,}|•{2,})\s*(\d{4})\b""", RegexOption.IGNORE_CASE),
        Regex("""\b\d{4}\s*\*+\s*\*+\s*(\d{4})\b"""),
        Regex("""(?:kredi\s*kart[ıi]n?[ıi]?z?)\D{0,24}\b(\d{4})\b""", RegexOption.IGNORE_CASE)
    )

    private val pnrRegex = Regex("""\b(?:PNR|Rezervasyon\s*(?:Kodu|No)?)[:\s#-]*([A-Z0-9]{5,7})\b""", RegexOption.IGNORE_CASE)
    private val trackingRegex = Regex("""\b(?:Takip\s*No|Kargo\s*No|Gönderi\s*No|Tracking)[:\s#-]*([A-Z0-9-]{6,22})\b""", RegexOption.IGNORE_CASE)
    private val urlRegex = Regex("""https?://[^\s,)]+""", RegexOption.IGNORE_CASE)
    private val domainRegex = Regex(
        """\b((?:www\.)?[a-z0-9][a-z0-9-]{1,32}\.(?:istanbul|com\.tr|gov\.tr|org\.tr|edu\.tr|net\.tr|bel\.tr|com|net|org|io|app|tr))\b""",
        RegexOption.IGNORE_CASE
    )
    private val ibanRegex = Regex("""\bTR\d{2}(?:\s?\d{4}){5}\s?\d{2}\b""", RegexOption.IGNORE_CASE)
    private val hexSmartCardRegex = Regex("""\b(?=[A-Z0-9]{12,20}\b)(?=(?:.*\d){6,})(?=.*[A-F])[0-9A-F]{12,20}\b""")
    private val groupedCardNumberRegex = Regex("""\b(\d{4}[\s-]\d{4}[\s-]\d{4}[\s-]\d{4})\b""")
    private val longNumericCardRegex = Regex("""\b(?!(?:0?5\d{9}|905\d{9})\b)(\d{10,18})\b""")
    private val labeledCardNoRegex = Regex("""\b(?:Kart\s*No|Card\s*No|Kart\s*Numaras[ıi])[:\s#-]*([A-Z0-9][A-Z0-9\s-]{7,23}[A-Z0-9])\b""", RegexOption.IGNORE_CASE)
    private val labeledSerialRegex = Regex("""\b(?:Seri\s*No|Serial(?:\s*No)?|Belge\s*No|Sicil\s*No)[:\s#-]*([A-Z0-9-]{6,20})\b""", RegexOption.IGNORE_CASE)
    private val prefixedSerialRegex = Regex("""\b([A-Z]{1,3}\d{7,14})\b""")
    private val fullPhoneRegex = Regex("""\b((?:0\s?\(?\d{3}\)?[\s.-]?\d{3}[\s.-]?\d{2}[\s.-]?\d{2})|(?:444\s?\d\s?\d{3})|(?:0850[\s.-]?\d{3}[\s.-]?\d{2}[\s.-]?\d{2}))\b""")
    private val hotlineContextRegex = Regex("""(?:alo\s*|beyaz\s*masa\s*|çağrı\s*merkezi\s*|cagri\s*merkezi\s*|çözüm\s*merkezi\s*|cozum\s*merkezi\s*|destek\s*|iletişim\s*|iletisim\s*|tel[:\s]*)?(153|182|185|186|187|199)\b""", RegexOption.IGNORE_CASE)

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
        val sanitizedOcr = sanitizeOcrForExtraction(ocrText)
        val combined = listOf(title, cleanContent, sanitizedOcr)
            .filter { it.isNotBlank() }
            .joinToString("\n")
        val lower = combined.lowercase(trLocale)
        val userWrittenCombined = listOf(title, cleanContent)
            .filter { it.isNotBlank() }
            .joinToString("\n")
        val userLower = userWrittenCombined.lowercase(trLocale)

        val cleanSourceApp = sourceAppName?.trim()?.takeIf { it.isNotBlank() }
        val appCategory = if (cleanSourceApp != null || !sourceAppPackage.isNullOrBlank()) {
            SourceAppResolver.inferCategory(sourceAppPackage, cleanSourceApp)
        } else {
            SourceAppCategory.OTHER
        }

        val detectedEntity = detectEntity(combined, lower)
        val entity = detectedEntity ?: when (appCategory) {
            SourceAppCategory.BANKING,
            SourceAppCategory.TRAVEL,
            SourceAppCategory.HEALTH,
            SourceAppCategory.SHOPPING -> cleanSourceApp
            else -> null
        }

        val transitBrand = detectTransitCardBrand(lower)
        val isIbbContext = ibbHints.any { lower.contains(it) }
        val isTransitCard = transitBrand != null || (isIbbContext && lower.contains("kart"))
        val isIdOrDocCard = idAndDocumentHints.any { lower.contains(it) }
        val isReferenceTable = referenceTableHints.any { lower.contains(it) }
        val hasStrictStatementSignal = strictStatementKeywords.any { lower.contains(it) }
        val isNonBillingCard = (isTransitCard || isIdOrDocCard || isReferenceTable) && !hasStrictStatementSignal

        val cardLast4 = if (isNonBillingCard) null else extractCardLast4(combined)
        val totalAmount = if (isNonBillingCard) null else extractTotalAmount(combined)
        val minPaymentAmount = if (isNonBillingCard) null else extractMinPaymentAmount(combined)
        val bestAmount = if (isNonBillingCard) null else (totalAmount ?: extractBestAmount(combined) ?: minPaymentAmount)
        val isCreditCard = !isNonBillingCard && (cardLast4 != null || creditCardKeywords.any { lower.contains(it) })

        val hasExplicitBillKeyword = !isNonBillingCard && billKeywords.any { lower.contains(it) }
        val hasBillSignal = !isNonBillingCard && (
            hasExplicitBillKeyword ||
                cardLast4 != null ||
                (appCategory == SourceAppCategory.BANKING && (bestAmount != null || lower.contains("ekstre") || lower.contains("borç") || lower.contains("borc")))
            )
        val hasTravelSignal = !isTransitCard && (travelKeywords.any { lower.contains(it) } || appCategory == SourceAppCategory.TRAVEL)
        val hasAppointmentSignal = !isNonBillingCard && (appointmentKeywords.any { lower.contains(it) } || appCategory == SourceAppCategory.HEALTH)
        val hasDeliverySignal = !isNonBillingCard && (
            deliveryKeywords.any { lower.contains(it) } ||
                (appCategory == SourceAppCategory.SHOPPING && (lower.contains("kargo") || lower.contains("teslim") || lower.contains("sipariş") || lower.contains("siparis")))
            )

        // Check action words primarily on user-written note text (so boilerplate card/document slogans like "7/24 ara" never create fake tasks!)
        val userWords = userLower.split(Regex("[^\\p{L}0-9]+")).filter { it.isNotBlank() }
        val hasActionSignal = userWords.any { it in exactActionWords } ||
            actionStems.any { stem -> userLower.contains(stem) }

        val defaultHour = if (hasBillSignal) 0 else 10
        val hasAnyActionableDomain = hasBillSignal || hasTravelSignal || hasAppointmentSignal ||
            hasDeliverySignal || hasActionSignal || cleanContent.contains("- [ ]") ||
            (!isNonBillingCard && deadlineDateLineHints.any { lower.contains(it) })

        val dueMillis = if (hasAnyActionableDomain) {
            extractBestDateTimeMillis(
                text = combined,
                defaultHour = defaultHour,
                allowNaturalFallback = hasActionSignal || hasAppointmentSignal
            )
        } else {
            null
        }
        val endMillis = dueMillis?.let { it + 45L * 60L * 1000L }

        // Default is ALWAYS GENERAL_NOTE. Only promote to a Task/Calendar intent when genuine actionable signals exist.
        val intent = when {
            hasBillSignal && (bestAmount != null || dueMillis != null || cardLast4 != null || hasExplicitBillKeyword) -> AiIntent.BILL_PAYMENT
            hasTravelSignal && dueMillis != null -> AiIntent.FLIGHT_TRAVEL
            hasAppointmentSignal && dueMillis != null -> AiIntent.APPOINTMENT_EVENT
            hasDeliverySignal && (dueMillis != null || trackingRegex.containsMatchIn(combined)) -> AiIntent.DELIVERY
            dueMillis != null && (hasActionSignal || cleanContent.contains("- [ ]")) -> AiIntent.TASK_DEADLINE
            else -> AiIntent.GENERAL_NOTE
        }

        // General Card / Document / Visual key-value extraction (works on ANY card, ID, transit card, IBAN, receipt, etc.)
        val iban = extractIban(combined)
        val cardNumber = extractCardNumber(combined, iban)
        val serialNumber = extractSerialNumber(combined, cardNumber, iban)
        val website = extractWebsite(combined)
        val supportPhone = extractSupportPhone(combined, isTransitCard || isIbbContext)
        val pnrCode = pnrRegex.find(combined)?.groupValues?.getOrNull(1)?.uppercase(Locale.US)
        val trackingCode = trackingRegex.find(combined)?.groupValues?.getOrNull(1)?.uppercase(Locale.US)

        val dateFmt = SimpleDateFormat("dd.MM.yyyy", trLocale)
        val timeFmt = SimpleDateFormat("HH:mm", trLocale)
        val hasExplicitClock = clockRegex.containsMatchIn(combined)

        val aiHeadline = buildAiHeadline(
            intent = intent,
            entity = entity,
            transitBrand = transitBrand,
            isIbbContext = isIbbContext,
            isIdOrDocCard = isIdOrDocCard,
            isReferenceTable = isReferenceTable,
            isCreditCard = isCreditCard,
            hasIban = iban != null,
            hasCardOrSerial = cardNumber != null || serialNumber != null,
            rawTitle = title,
            cleanContent = cleanContent,
            ocrText = sanitizedOcr,
            sourceAppName = cleanSourceApp,
            appCategory = appCategory
        )

        val aiTaskTitle = buildActionTaskTitle(
            intent = intent,
            entity = entity,
            cardLast4 = cardLast4,
            isCreditCard = isCreditCard,
            amount = bestAmount,
            rawTitle = title,
            cleanContent = cleanContent,
            ocrText = sanitizedOcr,
            sourceAppName = cleanSourceApp
        )

        val sectionTitle = when {
            intent == AiIntent.BILL_PAYMENT && isCreditCard -> "STATEMENT DETAILS"
            intent == AiIntent.BILL_PAYMENT -> "PAYMENT DETAILS"
            isTransitCard || isIdOrDocCard || cardNumber != null || serialNumber != null || iban != null -> "CARD INFORMATION"
            intent == AiIntent.FLIGHT_TRAVEL -> "TRAVEL DETAILS"
            intent == AiIntent.DELIVERY -> "DELIVERY DETAILS"
            isReferenceTable -> "REFERENCE TABLE"
            else -> "DETAILS"
        }

        val detailLines = buildDetailLines(
            intent = intent,
            entity = entity,
            transitBrand = transitBrand,
            isIbbContext = isIbbContext,
            cardLast4 = cardLast4,
            cardNumber = cardNumber,
            serialNumber = serialNumber,
            iban = iban,
            website = website,
            supportPhone = supportPhone,
            pnrCode = pnrCode,
            trackingCode = trackingCode,
            isCreditCard = isCreditCard,
            totalAmount = totalAmount ?: bestAmount,
            minPaymentAmount = minPaymentAmount,
            dueMillis = dueMillis,
            hasExplicitClock = hasExplicitClock,
            dateFmt = dateFmt,
            timeFmt = timeFmt,
            rawTitle = title,
            cleanContent = cleanContent,
            ocrText = sanitizedOcr,
            sourceAppName = cleanSourceApp
        )

        val (copyableLabel, copyableValue) = selectPrimaryCopyable(
            iban = iban,
            cardNumber = cardNumber,
            pnrCode = pnrCode,
            trackingCode = trackingCode,
            serialNumber = serialNumber,
            website = website,
            supportPhone = supportPhone
        )

        val structuredDetails = detailLines.joinToString(" · ").ifBlank {
            LocalAiEngine.summarize(title, cleanContent.ifBlank { sanitizedOcr }, sentenceLimit = 1)
        }

        val priority = when {
            intent == AiIntent.BILL_PAYMENT || intent == AiIntent.FLIGHT_TRAVEL -> TaskPriority.HIGH
            lower.contains("acil") || lower.contains("kritik") || lower.contains("urgent") || lower.contains("asap") -> TaskPriority.HIGH
            else -> TaskPriority.NORMAL
        }

        val shouldAutoCreate = when (intent) {
            AiIntent.BILL_PAYMENT -> dueMillis != null || bestAmount != null || cardLast4 != null
            AiIntent.FLIGHT_TRAVEL, AiIntent.APPOINTMENT_EVENT, AiIntent.DELIVERY, AiIntent.TASK_DEADLINE -> dueMillis != null
            AiIntent.GENERAL_NOTE -> false
        }

        val tags = buildList {
            when (intent) {
                AiIntent.BILL_PAYMENT -> {
                    add("finance")
                    add("payment")
                }
                AiIntent.APPOINTMENT_EVENT -> add("event")
                AiIntent.FLIGHT_TRAVEL -> add("travel")
                AiIntent.DELIVERY -> add("delivery")
                AiIntent.TASK_DEADLINE -> add("task")
                AiIntent.GENERAL_NOTE -> {
                    if (isTransitCard) {
                        add("transit")
                        add("card")
                    } else if (isIdOrDocCard) {
                        add("document")
                    } else if (isReferenceTable) {
                        add("reference")
                    }
                }
            }
            transitBrand?.lowercase(trLocale)?.replace(" ", "-")?.let { add(it) }
            if (isIbbContext) add("ibb")
            entity?.lowercase(trLocale)?.replace(" ", "-")?.let { add(it) }
            cleanSourceApp?.lowercase(trLocale)?.replace(" ", "-")?.let { add(it) }
            LocalAiEngine.suggestTags(title, combined, limit = 3).forEach { add(it) }
        }.filterNot { tag ->
            !shouldAutoCreate && (
                tag.equals("task", ignoreCase = true) ||
                    tag.equals("görev", ignoreCase = true) ||
                    tag.equals("gorev", ignoreCase = true) ||
                    tag.equals("etkinlik", ignoreCase = true) ||
                    tag.equals("event", ignoreCase = true)
                )
        }.distinct().take(5)

        return StructuredExtractionResult(
            intent = intent,
            entityName = entity ?: transitBrand,
            cardLast4 = cardLast4,
            amountText = bestAmount,
            minPaymentText = minPaymentAmount,
            dueDateMillis = dueMillis,
            endTimeMillis = endMillis,
            aiHeadline = aiHeadline,
            aiTaskTitle = aiTaskTitle,
            structuredTitle = aiTaskTitle,
            structuredDetails = structuredDetails,
            detailLines = detailLines,
            sectionTitle = sectionTitle,
            copyableLabel = copyableLabel,
            copyableValue = copyableValue,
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
     * 2. Generates rich Essential Space AI Headline, bullet-by-bullet Statement/Event Details,
     *    and action-oriented Task Title — even if the user only typed "Kart öde" or left title blank.
     * 3. Directly sets `dueDateMillis` / `endTimeMillis` on the Note, tags `#task` when actionable,
     *    and writes to Google/Local Calendar.
     */
    suspend fun processSavedItemInBackground(
        context: Context,
        repository: VaultRepository,
        sourceItem: VaultItem,
        existingItems: List<VaultItem>,
        knownOcrText: String = "",
        forceCalendarSync: Boolean = false,
        allowAutoTaskPromotion: Boolean = true,
        forceRunLocalVlm: Boolean = false,
        remoteConfig: RemoteAiConfig? = null
    ): BackgroundAiOutcome? {
        if (sourceItem.isDeleted) return null

        val attachedImageFile = sourceItem.imageFileName?.takeIf { it.isNotBlank() }
            ?: inlineImageRegex.find(sourceItem.content)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }

        val attachedBitmap = if (attachedImageFile != null) {
            AttachmentImageHelper.loadAttachmentBitmap(context, attachedImageFile)
        } else {
            null
        }

        val freshOcrText = when {
            knownOcrText.isNotBlank() -> knownOcrText.trim()
            !sourceItem.ocrText.isNullOrBlank() -> sourceItem.ocrText.trim()
            attachedBitmap != null -> LocalVisionAiEngine.extractTextOnly(attachedBitmap).trim()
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

        // Optional Remote Vision AI (Ollama / OpenRouter / OpenAI-Compatible); otherwise offline ML Kit OCR + StructuredAiPipeline
        val loadedSettings = runCatching {
            VaultPreferences(context).getCurrentSettings()
        }.getOrNull()
        val effectiveRemoteConfig = remoteConfig ?: loadedSettings?.remoteAiConfig
        val remoteVlmResult = if (attachedBitmap != null && effectiveRemoteConfig?.isConfigured == true) {
            RemoteVisionAiClient.analyzeImage(
                config = effectiveRemoteConfig,
                bitmap = attachedBitmap,
                ocrText = mergedOcrText.orEmpty(),
                userNote = sourceItem.userNoteText.ifBlank { sourceItem.title }
            )
        } else {
            null
        }
        val vlmResult = remoteVlmResult

        val vlmAllowsTask = when {
            vlmResult != null -> vlmResult.isTask || (extraction.intent == AiIntent.BILL_PAYMENT && extraction.amountText != null)
            else -> extraction.shouldAutoCreateTaskAndCalendar
        }
        val shouldPromoteToTask = allowAutoTaskPromotion && vlmAllowsTask
        val hadDueDateBefore = sourceItem.dueDateMillis != null
        val detectedDue = if (shouldPromoteToTask) {
            vlmResult?.dueDateMillis ?: extraction.dueDateMillis
        } else {
            null
        }
        // NEVER invent a fallback date (today or tomorrow) when no explicit date/time was detected!
        val resolvedDue = sourceItem.dueDateMillis ?: detectedDue
        val resolvedEnd = sourceItem.endTimeMillis
            ?: if (shouldPromoteToTask) extraction.endTimeMillis else null
            ?: resolvedDue?.let { it + 45L * 60L * 1000L }

        val mergedTags = buildList {
            addAll(sourceItem.tags)
            if (shouldPromoteToTask && none { it.equals("task", ignoreCase = true) }) {
                add("task")
            }
            extraction.tags.forEach { tag ->
                val isActionTag = tag.equals("task", ignoreCase = true) ||
                    tag.equals("görev", ignoreCase = true) ||
                    tag.equals("gorev", ignoreCase = true) ||
                    tag.equals("etkinlik", ignoreCase = true) ||
                    tag.equals("event", ignoreCase = true)
                if ((!isActionTag || shouldPromoteToTask) && none { it.equals(tag, ignoreCase = true) }) {
                    add(tag)
                }
            }
        }.take(6)

        val isBriefOrGenericTitle = isShortOrGenericUserTitle(sourceItem.title)
        val bestAiHeadline = vlmResult?.headline?.takeIf { it.isNotBlank() } ?: extraction.aiHeadline
        val hasRichAiHeadline = bestAiHeadline.isNotBlank() &&
            (vlmResult != null ||
                extraction.intent != AiIntent.GENERAL_NOTE ||
                !mergedOcrText.isNullOrBlank() ||
                extraction.copyableValue != null ||
                extraction.detailLines.isNotEmpty())

        // Always store rich AI headline & structured card metadata; keep user's own note preserved inside content
        val resolvedAiHeadline = if (hasRichAiHeadline) bestAiHeadline else sourceItem.aiHeadline
        val resolvedAiTaskTitle = if (shouldPromoteToTask || sourceItem.isTaskNote) {
            extraction.aiTaskTitle.takeIf { it.isNotBlank() } ?: sourceItem.aiTaskTitle
        } else {
            null
        }
        val resolvedDetailLines = when {
            vlmResult != null && vlmResult.details.isNotEmpty() -> vlmResult.details
            extraction.detailLines.isNotEmpty() -> extraction.detailLines
            else -> sourceItem.aiDetailLines
        }
        val resolvedSectionTitle = vlmResult?.sectionTitle?.takeIf { it.isNotBlank() }
            ?: extraction.sectionTitle.takeIf { it.isNotBlank() }
            ?: sourceItem.aiSectionTitle
        val resolvedCopyableLabel = vlmResult?.keyLabel ?: extraction.copyableLabel ?: sourceItem.aiCopyableLabel
        val resolvedCopyableValue = vlmResult?.keyValue ?: extraction.copyableValue ?: sourceItem.aiCopyableValue

        val resolvedTitle = when {
            hasRichAiHeadline && isBriefOrGenericTitle -> bestAiHeadline
            sourceItem.title.isBlank() && bestAiHeadline.isNotBlank() -> bestAiHeadline
            else -> sourceItem.title
        }

        val resolvedPriority = if (shouldPromoteToTask && sourceItem.priority == TaskPriority.NORMAL) {
            extraction.priority
        } else {
            sourceItem.priority
        }

        val resolvedSummary = if (vlmResult != null && vlmResult.details.isNotEmpty()) {
            vlmResult.details.joinToString(" · ")
        } else {
            extraction.structuredDetails.takeIf { it.isNotBlank() } ?: sourceItem.aiSummary
        }
        val resolvedImageFile = sourceItem.imageFileName ?: attachedImageFile

        val updatedNote = sourceItem.copy(
            type = VaultItemType.NOTE,
            title = resolvedTitle,
            imageFileName = resolvedImageFile,
            ocrText = mergedOcrText,
            aiSummary = resolvedSummary,
            aiHeadline = resolvedAiHeadline,
            aiTaskTitle = resolvedAiTaskTitle,
            aiDetailLines = resolvedDetailLines,
            aiSectionTitle = resolvedSectionTitle,
            aiCopyableLabel = resolvedCopyableLabel,
            aiCopyableValue = resolvedCopyableValue,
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
            shouldPromoteToTask &&
            (!hadDueDateBefore || forceCalendarSync)

        if (!shouldSyncCalendar) {
            val vlmNotice = if (vlmResult != null && (changed || forceRunLocalVlm)) {
                "Remote Vision AI analysis completed (${vlmResult.modelName})"
            } else {
                null
            }
            return BackgroundAiOutcome(
                extraction = extraction,
                createdTask = persistedNote,
                usedLocalVlm = vlmResult != null,
                userNotice = vlmNotice
            )
        }

        val calTarget = LocalCalendarSyncManager.writeItemToLocalCalendarWithTarget(context, persistedNote)
        val displayTitle = persistedNote.displayTaskTitle.ifBlank { extraction.aiTaskTitle }
        val notice = when {
            extraction.shouldAutoCreateTaskAndCalendar && calTarget != null -> "#task & Calendar added: $displayTitle"
            extraction.shouldAutoCreateTaskAndCalendar -> "#task & Date set: $displayTitle"
            calTarget != null -> "Date & Calendar added: $displayTitle"
            else -> "Date set automatically: $displayTitle"
        }

        return BackgroundAiOutcome(
            extraction = extraction,
            createdTask = persistedNote,
            addedToDeviceCalendar = calTarget != null,
            usedLocalVlm = vlmResult != null,
            userNotice = notice
        )
    }

    fun isShortOrGenericUserTitle(rawTitle: String): Boolean {
        val t = rawTitle.trim()
        if (t.isBlank()) return true
        val lower = t.lowercase(trLocale)
        if (lower in setOf(
                "not", "yakalama", "hızlı yakalama", "başlıksız not", "ekran görüntüsü notu",
                "kart öde", "kart ode", "fatura öde", "fatura ode", "öde", "ode",
                "ödeme", "odeme", "buna bak", "bak", "önemli", "onemli", "hatırla", "hatirla",
                "ekstre", "fatura", "görev", "gorev", "task", "note", "capture"
            )
        ) return true
        if (lower.endsWith(" notu") && lower.length <= 24) return true
        return t.split(Regex("\\s+")).size <= 2 && t.length <= 18
    }

    private val statusBarNoiseRegex = Regex("""^(?:[01]?\d|2[0-3]):[0-5]\d$|^5G$|^4G$|^LTE$|^VoLTE$|^\d{1,3}%$""", RegexOption.IGNORE_CASE)

    private fun sanitizeOcrForExtraction(rawOcr: String): String {
        if (rawOcr.isBlank()) return ""
        return rawOcr.lines()
            .map { it.trim() }
            .filterIndexed { index, line ->
                if (line.isBlank()) return@filterIndexed false
                // Strip bare Android status bar clock/signal/battery tokens near the top of screenshots
                if (index < 6 && statusBarNoiseRegex.matches(line)) return@filterIndexed false
                true
            }
            .joinToString("\n")
    }

    fun extractBestDateTimeMillis(
        text: String,
        defaultHour: Int = 10,
        allowNaturalFallback: Boolean = true
    ): Long? {
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }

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

        return if (allowNaturalFallback) {
            LocalAiEngine.parseNaturalDateMillis(text.lowercase(trLocale))
        } else {
            null
        }
    }

    private fun extractCardLast4(text: String): String? {
        for (pattern in cardLast4Patterns) {
            val m = pattern.find(text) ?: continue
            val digits = m.groupValues.getOrNull(1)?.trim()
            if (!digits.isNullOrBlank() && digits.length == 4 && digits.all(Char::isDigit)) {
                val asInt = digits.toIntOrNull() ?: 0
                if (asInt !in 2020..2039) return digits
            }
        }
        return null
    }

    private fun extractAmountFromLine(line: String): String? {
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
        return null
    }

    private fun extractTotalAmount(text: String): String? {
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        for (line in lines) {
            val l = line.lowercase(trLocale)
            if (l.contains("toplam borç") || l.contains("toplam borc") ||
                l.contains("dönem borcu") || l.contains("donem borcu") ||
                l.contains("ödenecek tutar") || l.contains("odenecek tutar") ||
                l.contains("fatura tutar") || l.contains("total due") || l.contains("amount due")
            ) {
                extractAmountFromLine(line)?.let { return it }
            }
        }
        return null
    }

    private fun extractMinPaymentAmount(text: String): String? {
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        for (line in lines) {
            val l = line.lowercase(trLocale)
            if (l.contains("asgari") || l.contains("minimum")) {
                extractAmountFromLine(line)?.let { return it }
            }
        }
        return null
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
            val explicitYear = m.groupValues[3].toIntOrNull()
            val monthIdx = (fullMonthMap[monthWord]
                ?: if (explicitYear != null && explicitYear in 2024..2040) shortMonthMap[monthWord] else null)
                ?: return@forEach
            val year = explicitYear ?: inferUpcomingYear(monthIdx, day)
            return buildCalendarMillis(year, monthIdx, day, hour, minute)
        }

        namedMonthDayRegex.findAll(line).forEach { m ->
            val monthWord = m.groupValues[1].lowercase(Locale.US)
            val explicitYear = m.groupValues[3].toIntOrNull()
            val monthIdx = (fullMonthMap[monthWord]
                ?: if (explicitYear != null && explicitYear in 2024..2040) shortMonthMap[monthWord] else null)
                ?: return@forEach
            val day = m.groupValues[2].toIntOrNull() ?: return@forEach
            val year = explicitYear ?: inferUpcomingYear(monthIdx, day)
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
            extractAmountFromLine(line)?.let { return it }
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
        return null
    }

    private fun detectTransitCardBrand(lower: String): String? {
        transitCardMap.forEach { (display, patterns) ->
            if (patterns.any { lower.contains(it) }) return display
        }
        return null
    }

    private fun extractIban(text: String): String? {
        val raw = ibanRegex.find(text)?.value ?: return null
        val compact = raw.replace(Regex("\\s+"), "").uppercase(Locale.US)
        if (compact.length != 26) return raw.trim().uppercase(Locale.US)
        return compact.chunked(4).joinToString(" ")
    }

    private fun extractCardNumber(text: String, iban: String?): String? {
        val ibanCompact = iban?.replace(" ", "").orEmpty()
        labeledCardNoRegex.find(text)?.groupValues?.getOrNull(1)?.trim()?.let { labeled ->
            val normalized = labeled.replace(Regex("\\s+"), " ").uppercase(Locale.US)
            if (normalized.count(Char::isDigit) >= 6 && normalized.replace(" ", "") != ibanCompact) {
                return normalized
            }
        }
        hexSmartCardRegex.find(text)?.value?.uppercase(Locale.US)?.let { hexId ->
            if (hexId != ibanCompact) return hexId
        }
        groupedCardNumberRegex.find(text)?.groupValues?.getOrNull(1)?.trim()?.let { grouped ->
            if (grouped.replace(Regex("[\\s-]"), "") != ibanCompact) return grouped
        }
        longNumericCardRegex.find(text)?.groupValues?.getOrNull(1)?.let { digits ->
            if (digits != ibanCompact && !ibanCompact.contains(digits)) return digits
        }
        return null
    }

    private fun extractSerialNumber(text: String, cardNumber: String?, iban: String?): String? {
        val cardNorm = cardNumber?.replace(Regex("[\\s-]"), "").orEmpty()
        val ibanNorm = iban?.replace(" ", "").orEmpty()
        labeledSerialRegex.find(text)?.groupValues?.getOrNull(1)?.trim()?.uppercase(Locale.US)?.let { s ->
            if (s != cardNorm && s != ibanNorm) return s
        }
        prefixedSerialRegex.findAll(text).forEach { match ->
            val candidate = match.groupValues[1].uppercase(Locale.US)
            if (!candidate.startsWith("TR") && candidate != cardNorm && candidate != ibanNorm) {
                return candidate
            }
        }
        return null
    }

    private fun extractWebsite(text: String): String? {
        urlRegex.find(text)?.value?.trimEnd('.', ',', ';', ')')?.let { return it }
        domainRegex.find(text)?.groupValues?.getOrNull(1)?.lowercase(Locale.US)?.let { return it }
        return null
    }

    private fun extractSupportPhone(text: String, isTransitOrMunicipal: Boolean): String? {
        fullPhoneRegex.find(text)?.groupValues?.getOrNull(1)?.trim()?.let { return it }
        val hotlineMatch = hotlineContextRegex.find(text)
        if (hotlineMatch != null) {
            val code = hotlineMatch.groupValues[1]
            val hadExplicitCue = hotlineMatch.value.length > code.length
            if (hadExplicitCue || isTransitOrMunicipal) {
                return if (code == "153" && isTransitOrMunicipal) "ALO 153 (IBB Support Center)" else "ALO $code"
            }
        }
        return null
    }

    private fun selectPrimaryCopyable(
        iban: String?,
        cardNumber: String?,
        pnrCode: String?,
        trackingCode: String?,
        serialNumber: String?,
        website: String?,
        supportPhone: String?
    ): Pair<String?, String?> = when {
        !iban.isNullOrBlank() -> "IBAN" to iban
        !cardNumber.isNullOrBlank() -> "Card Number" to cardNumber
        !pnrCode.isNullOrBlank() -> "PNR Code" to pnrCode
        !trackingCode.isNullOrBlank() -> "Tracking Number" to trackingCode
        !serialNumber.isNullOrBlank() -> "Serial Number" to serialNumber
        !website.isNullOrBlank() -> "Website" to website
        !supportPhone.isNullOrBlank() -> "Support Line" to supportPhone
        else -> null to null
    }

    private fun buildAiHeadline(
        intent: AiIntent,
        entity: String?,
        transitBrand: String?,
        isIbbContext: Boolean,
        isIdOrDocCard: Boolean,
        isReferenceTable: Boolean,
        isCreditCard: Boolean,
        hasIban: Boolean,
        hasCardOrSerial: Boolean,
        rawTitle: String,
        cleanContent: String,
        ocrText: String,
        sourceAppName: String?,
        appCategory: SourceAppCategory
    ): String {
        val brand = entity ?: if (appCategory == SourceAppCategory.BANKING) sourceAppName else null
        val lowerAll = "$rawTitle $cleanContent $ocrText".lowercase(trLocale)
        val raw = when (intent) {
            AiIntent.BILL_PAYMENT -> {
                when {
                    brand != null && isCreditCard -> "$brand Credit Card Statement Notice"
                    brand != null -> "$brand Bill Payment Notice"
                    isCreditCard -> "Credit Card Statement Notice"
                    else -> "Bill and Payment Notice"
                }
            }
            AiIntent.FLIGHT_TRAVEL -> {
                if (brand != null) "$brand Flight and Travel Information" else "Travel and Ticket Notice"
            }
            AiIntent.DELIVERY -> {
                if (brand != null) "$brand Delivery Notice" else "Order and Delivery Tracking"
            }
            AiIntent.APPOINTMENT_EVENT -> {
                val baseTopic = firstMeaningfulLine(
                    listOf(rawTitle.takeUnless { isShortOrGenericUserTitle(it) }.orEmpty(), cleanContent, ocrText)
                        .filter { it.isNotBlank() }
                        .joinToString("\n"),
                    fallback = brand?.let { "$it Appointment" } ?: "Meeting and Event"
                )
                if (brand != null && !baseTopic.contains(brand, ignoreCase = true)) {
                    "$brand · $baseTopic"
                } else {
                    baseTopic
                }
            }
            AiIntent.TASK_DEADLINE -> {
                firstMeaningfulLine(
                    listOf(rawTitle.takeUnless { isShortOrGenericUserTitle(it) }.orEmpty(), cleanContent, ocrText)
                        .filter { it.isNotBlank() }
                        .joinToString("\n"),
                    fallback = "To-Do Task"
                )
            }
            AiIntent.GENERAL_NOTE -> {
                when {
                    transitBrand != null -> {
                        if (transitBrand == "İstanbulkart" || isIbbContext) {
                            "İstanbulkart Public Transit Card (IBB)"
                        } else {
                            "$transitBrand Public Transit Card"
                        }
                    }
                    isIbbContext && lowerAll.contains("kart") -> "İstanbulkart Public Transit Card (IBB)"
                    isIdOrDocCard -> when {
                        lowerAll.contains("ehliyet") || lowerAll.contains("sürücü") || lowerAll.contains("surucu") -> "Driver's License Information"
                        lowerAll.contains("pasaport") || lowerAll.contains("passport") -> "Passport Information"
                        lowerAll.contains("öğrenci") || lowerAll.contains("ogrenci") -> "Student Card Information"
                        lowerAll.contains("kimlik") -> "National ID Card Information"
                        lowerAll.contains("ruhsat") -> "Vehicle Registration Information"
                        else -> "Card and Document Information"
                    }
                    isReferenceTable -> "Tire Pressure and Vehicle Reference Table"
                    hasIban -> if (brand != null) "$brand Account and IBAN Information" else "Bank Account and IBAN Information"
                    hasCardOrSerial -> if (brand != null) "$brand Card Information" else "Card Information"
                    else -> {
                        val preferredText = when {
                            !isShortOrGenericUserTitle(rawTitle) -> rawTitle.trim()
                            ocrText.isNotBlank() -> firstMeaningfulLine(ocrText, fallback = rawTitle.ifBlank { sourceAppName ?: "Note" })
                            cleanContent.isNotBlank() -> firstMeaningfulLine(cleanContent, fallback = rawTitle.ifBlank { "Note" })
                            else -> rawTitle.ifBlank { sourceAppName ?: "Note" }
                        }
                        if (brand != null && !preferredText.contains(brand, ignoreCase = true) && preferredText.length < 36) {
                            "$brand · $preferredText"
                        } else {
                            preferredText
                        }
                    }
                }
            }
        }
        return raw.trim().take(76).uppercase(Locale.US)
    }

    private fun buildActionTaskTitle(
        intent: AiIntent,
        entity: String?,
        cardLast4: String?,
        isCreditCard: Boolean,
        amount: String?,
        rawTitle: String,
        cleanContent: String,
        ocrText: String,
        sourceAppName: String?
    ): String {
        val base = when (intent) {
            AiIntent.BILL_PAYMENT -> {
                val core = when {
                    cardLast4 != null && entity != null -> "Pay $entity card statement ending in $cardLast4"
                    cardLast4 != null -> "Pay card statement ending in $cardLast4"
                    entity != null && isCreditCard -> "Pay $entity credit card statement"
                    entity != null -> "Pay $entity bill"
                    isCreditCard -> "Pay credit card statement"
                    else -> "Complete payment"
                }
                if (amount != null && !core.contains(amount)) "$core · $amount" else core
            }
            AiIntent.FLIGHT_TRAVEL -> {
                if (entity != null) "Complete check-in and prep for $entity flight" else "Flight check-in and travel prep"
            }
            AiIntent.DELIVERY -> {
                if (entity != null) "Track $entity delivery" else "Track delivery"
            }
            AiIntent.APPOINTMENT_EVENT -> {
                val topic = firstMeaningfulLine(
                    listOf(rawTitle.takeUnless { isShortOrGenericUserTitle(it) }.orEmpty(), cleanContent, ocrText)
                        .filter { it.isNotBlank() }
                        .joinToString("\n"),
                    fallback = entity?.let { "$it appointment" } ?: "Attend meeting"
                )
                if (entity != null && !topic.contains(entity, ignoreCase = true)) "$entity: $topic" else topic
            }
            AiIntent.TASK_DEADLINE -> {
                firstMeaningfulLine(
                    listOf(rawTitle.takeUnless { isShortOrGenericUserTitle(it) }.orEmpty(), cleanContent, ocrText)
                        .filter { it.isNotBlank() }
                        .joinToString("\n"),
                    fallback = sourceAppName?.let { "$it task" } ?: "Complete task"
                )
            }
            AiIntent.GENERAL_NOTE -> {
                rawTitle.trim().ifBlank { firstMeaningfulLine(cleanContent.ifBlank { ocrText }, "Note") }
            }
        }
        return base.trim().take(84)
    }

    private fun buildDetailLines(
        intent: AiIntent,
        entity: String?,
        transitBrand: String?,
        isIbbContext: Boolean,
        cardLast4: String?,
        cardNumber: String?,
        serialNumber: String?,
        iban: String?,
        website: String?,
        supportPhone: String?,
        pnrCode: String?,
        trackingCode: String?,
        isCreditCard: Boolean,
        totalAmount: String?,
        minPaymentAmount: String?,
        dueMillis: Long?,
        hasExplicitClock: Boolean,
        dateFmt: SimpleDateFormat,
        timeFmt: SimpleDateFormat,
        rawTitle: String,
        cleanContent: String,
        ocrText: String,
        sourceAppName: String?
    ): List<String> {
        val out = LinkedHashSet<String>()

        if (transitBrand != null || isIbbContext) {
            val issuer = when {
                isIbbContext || transitBrand == "İstanbulkart" -> "Istanbul Metropolitan Municipality (IBB)"
                else -> transitBrand!!
            }
            out.add("Issuer: $issuer")
        } else if (entity != null) {
            out.add(if (intent == AiIntent.BILL_PAYMENT) "Issuer: $entity" else "Subject: $entity")
        }

        if (cardNumber != null) {
            out.add("Card Number: $cardNumber")
        } else if (cardLast4 != null) {
            out.add("Card: •••• $cardLast4")
        }
        if (serialNumber != null) {
            out.add("Serial Number: $serialNumber")
        }
        if (iban != null) {
            out.add("IBAN: $iban")
        }
        if (totalAmount != null) {
            val label = if (isCreditCard) "Total Debt" else "Amount"
            out.add("$label: $totalAmount")
        }
        if (minPaymentAmount != null) {
            out.add("Minimum Payment: $minPaymentAmount")
        }
        if (dueMillis != null) {
            val dStr = dateFmt.format(Date(dueMillis))
            val timePart = if (hasExplicitClock) " ${timeFmt.format(Date(dueMillis))}" else ""
            val label = when (intent) {
                AiIntent.BILL_PAYMENT -> "Due Date"
                AiIntent.FLIGHT_TRAVEL -> "Departure / Date"
                AiIntent.DELIVERY -> "Estimated Delivery"
                else -> "Date"
            }
            out.add("$label: $dStr$timePart")
        }
        if (pnrCode != null) {
            out.add("PNR: $pnrCode")
        }
        if (trackingCode != null) {
            out.add("Tracking Number: $trackingCode")
        }
        if (website != null) {
            out.add("Website: ${website.take(64)}")
        }
        if (supportPhone != null) {
            out.add("Support Line: $supportPhone")
        }
        if (sourceAppName != null && !sourceAppName.equals(entity, ignoreCase = true)) {
            out.add("Source: $sourceAppName")
        }

        // If general note with OCR / content and few structured facts, add top clean OCR summary points
        // while strictly excluding the user's own short title/note to avoid repetition!
        if (out.size < 2) {
            val userLinesLower = setOf(rawTitle.trim().lowercase(trLocale), cleanContent.trim().lowercase(trLocale))
            val candidateText = ocrText.ifBlank { cleanContent }
            candidateText.lines()
                .map { it.trim().removePrefix("- ").removePrefix("• ").removePrefix("* ") }
                .filter { line ->
                    line.length in 8..110 &&
                        !line.startsWith("![") &&
                        line.lowercase(trLocale) !in userLinesLower
                }
                .take(4)
                .forEach { out.add(it) }
        }

        return out.toList().take(7)
    }

    private fun firstMeaningfulLine(text: String, fallback: String): String {
        return text.lines()
            .map { it.trim().removePrefix("- [ ] ").removePrefix("- ").removePrefix("# ") }
            .firstOrNull { it.length >= 4 && !it.startsWith("![") }
            ?.take(64)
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
}
