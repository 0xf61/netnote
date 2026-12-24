package com.example.capture

import android.app.Activity
import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Process
import android.provider.Settings
import java.util.Locale

enum class SourceAppCategory(val labelTr: String) {
    MESSAGING("Mesaj"),
    BANKING("Banka"),
    BROWSER("Tarayıcı"),
    EMAIL("E-posta"),
    TRAVEL("Seyahat"),
    HEALTH("Sağlık"),
    SHOPPING("Alışveriş"),
    SOCIAL("Sosyal"),
    PRODUCTIVITY("Üretkenlik"),
    OTHER("Uygulama")
}

data class SourceAppInfo(
    val packageName: String,
    val displayName: String,
    val category: SourceAppCategory = SourceAppCategory.OTHER
)

/**
 * Play-Creator-Program-compliant foreground / source app detector.
 *
 * Uses zero prohibited permissions (no AccessibilityService, no QUERY_ALL_PACKAGES):
 * 1. Android Digital Assistant `Intent.EXTRA_ASSIST_PACKAGE` (provided automatically by OS on Power Long-Press).
 * 2. Activity `referrer` (`android-app://<pkg>`) & `Intent.EXTRA_REFERRER` (Share / Assist caller).
 * 3. Optional user-granted `UsageStatsManager` (`PACKAGE_USAGE_STATS`) fallback for Quick Tile / in-app captures.
 * 4. Curated TR + global app display-name & category dictionary + `PackageManager` fallback.
 */
object SourceAppResolver {

    private data class KnownAppSpec(
        val displayName: String,
        val category: SourceAppCategory
    )

    private val ignoredPackages = setOf(
        "android",
        "com.android.systemui",
        "com.google.android.permissioncontroller",
        "com.android.permissioncontroller",
        "com.google.android.packageinstaller",
        "com.android.packageinstaller",
        "com.android.settings",
        "com.nothing.launcher",
        "com.google.android.apps.nexuslauncher",
        "com.sec.android.app.launcher",
        "com.miui.home",
        "com.oneplus.launcher",
        "com.oppo.launcher",
        "com.huawei.android.launcher",
        "com.teslacoilsw.launcher"
    )

    private val knownApps: Map<String, KnownAppSpec> = mapOf(
        // Messaging & SMS
        "com.google.android.apps.messaging" to KnownAppSpec("Mesajlar", SourceAppCategory.MESSAGING),
        "com.samsung.android.messaging" to KnownAppSpec("Mesajlar", SourceAppCategory.MESSAGING),
        "com.android.mms" to KnownAppSpec("Mesajlar", SourceAppCategory.MESSAGING),
        "com.whatsapp" to KnownAppSpec("WhatsApp", SourceAppCategory.MESSAGING),
        "com.whatsapp.w4b" to KnownAppSpec("WhatsApp Business", SourceAppCategory.MESSAGING),
        "org.telegram.messenger" to KnownAppSpec("Telegram", SourceAppCategory.MESSAGING),
        "org.telegram.messenger.web" to KnownAppSpec("Telegram", SourceAppCategory.MESSAGING),
        "org.thoughtcrime.securesms" to KnownAppSpec("Signal", SourceAppCategory.MESSAGING),
        "com.discord" to KnownAppSpec("Discord", SourceAppCategory.MESSAGING),
        "com.Slack" to KnownAppSpec("Slack", SourceAppCategory.MESSAGING),
        "com.microsoft.teams" to KnownAppSpec("Teams", SourceAppCategory.MESSAGING),
        "com.turkcell.bip" to KnownAppSpec("BiP", SourceAppCategory.MESSAGING),

        // Turkish & Global Banking / Finance
        "com.kuveytturk.mobil" to KnownAppSpec("Kuveyt Türk", SourceAppCategory.BANKING),
        "com.kuveytturk.mobilsube" to KnownAppSpec("Kuveyt Türk", SourceAppCategory.BANKING),
        "com.garanti.cepsubesi" to KnownAppSpec("Garanti BBVA", SourceAppCategory.BANKING),
        "com.pozitron.iscep" to KnownAppSpec("İşCep", SourceAppCategory.BANKING),
        "com.softtech.isbankasi" to KnownAppSpec("İş Bankası", SourceAppCategory.BANKING),
        "com.ykb.android" to KnownAppSpec("Yapı Kredi", SourceAppCategory.BANKING),
        "com.akbank.android.apps.akbank_direkt" to KnownAppSpec("Akbank", SourceAppCategory.BANKING),
        "com.ziraat.ziraatmobil" to KnownAppSpec("Ziraat Mobil", SourceAppCategory.BANKING),
        "com.enpara.cep" to KnownAppSpec("Enpara", SourceAppCategory.BANKING),
        "com.finansbank.mobile.cepsube" to KnownAppSpec("QNB", SourceAppCategory.BANKING),
        "com.vakifbank.mobile" to KnownAppSpec("VakıfBank", SourceAppCategory.BANKING),
        "com.tmobtech.halkbank" to KnownAppSpec("Halkbank", SourceAppCategory.BANKING),
        "com.denizbank.mobildeniz" to KnownAppSpec("MobilDeniz", SourceAppCategory.BANKING),
        "com.teb" to KnownAppSpec("CEPTETEB", SourceAppCategory.BANKING),
        "com.ingbanktr.ingmobil" to KnownAppSpec("ING", SourceAppCategory.BANKING),
        "com.mobillium.papara" to KnownAppSpec("Papara", SourceAppCategory.BANKING),
        "com.papara.android" to KnownAppSpec("Papara", SourceAppCategory.BANKING),
        "com.turkiyefinans.mobilsube" to KnownAppSpec("Türkiye Finans", SourceAppCategory.BANKING),
        "com.albaraka.mobil" to KnownAppSpec("Albaraka", SourceAppCategory.BANKING),
        "com.getmidas.app" to KnownAppSpec("Midas", SourceAppCategory.BANKING),

        // Browsers
        "com.android.chrome" to KnownAppSpec("Chrome", SourceAppCategory.BROWSER),
        "com.chrome.beta" to KnownAppSpec("Chrome", SourceAppCategory.BROWSER),
        "org.mozilla.firefox" to KnownAppSpec("Firefox", SourceAppCategory.BROWSER),
        "com.brave.browser" to KnownAppSpec("Brave", SourceAppCategory.BROWSER),
        "com.sec.android.app.sbrowser" to KnownAppSpec("Samsung Internet", SourceAppCategory.BROWSER),
        "com.microsoft.emmx" to KnownAppSpec("Edge", SourceAppCategory.BROWSER),
        "com.opera.browser" to KnownAppSpec("Opera", SourceAppCategory.BROWSER),
        "com.vivaldi.browser" to KnownAppSpec("Vivaldi", SourceAppCategory.BROWSER),
        "com.duckduckgo.mobile.android" to KnownAppSpec("DuckDuckGo", SourceAppCategory.BROWSER),

        // Email
        "com.google.android.gm" to KnownAppSpec("Gmail", SourceAppCategory.EMAIL),
        "com.microsoft.office.outlook" to KnownAppSpec("Outlook", SourceAppCategory.EMAIL),
        "ch.protonmail.android" to KnownAppSpec("Proton Mail", SourceAppCategory.EMAIL),
        "com.yahoo.mobile.client.android.mail" to KnownAppSpec("Yahoo Mail", SourceAppCategory.EMAIL),

        // Social & Video
        "com.instagram.android" to KnownAppSpec("Instagram", SourceAppCategory.SOCIAL),
        "com.twitter.android" to KnownAppSpec("X", SourceAppCategory.SOCIAL),
        "com.reddit.frontpage" to KnownAppSpec("Reddit", SourceAppCategory.SOCIAL),
        "com.linkedin.android" to KnownAppSpec("LinkedIn", SourceAppCategory.SOCIAL),
        "com.google.android.youtube" to KnownAppSpec("YouTube", SourceAppCategory.SOCIAL),
        "com.zhiliaoapp.musically" to KnownAppSpec("TikTok", SourceAppCategory.SOCIAL),

        // Travel, Health, Telecom, E-Commerce & Gov
        "com.turkishairlines.mobile" to KnownAppSpec("THY", SourceAppCategory.TRAVEL),
        "com.pozitron.pegasus" to KnownAppSpec("Pegasus", SourceAppCategory.TRAVEL),
        "com.booking" to KnownAppSpec("Booking", SourceAppCategory.TRAVEL),
        "com.airbnb.android" to KnownAppSpec("Airbnb", SourceAppCategory.TRAVEL),
        "com.obilet.androidside" to KnownAppSpec("obilet", SourceAppCategory.TRAVEL),
        "tr.gov.saglik.mhrs" to KnownAppSpec("MHRS", SourceAppCategory.HEALTH),
        "tr.gov.saglik.enabiz" to KnownAppSpec("e-Nabız", SourceAppCategory.HEALTH),
        "tr.gov.turkiye.edevlet.kapisi" to KnownAppSpec("e-Devlet", SourceAppCategory.PRODUCTIVITY),
        "trendyol.com" to KnownAppSpec("Trendyol", SourceAppCategory.SHOPPING),
        "com.pozitron.hepsiburada" to KnownAppSpec("Hepsiburada", SourceAppCategory.SHOPPING),
        "com.amazon.mShop.android.shopping" to KnownAppSpec("Amazon", SourceAppCategory.SHOPPING),
        "com.getir" to KnownAppSpec("Getir", SourceAppCategory.SHOPPING),
        "com.inovel.app.yemeksepeti" to KnownAppSpec("Yemeksepeti", SourceAppCategory.SHOPPING),
        "com.ttech.android.onlineislem" to KnownAppSpec("Turkcell", SourceAppCategory.PRODUCTIVITY),
        "com.vodafone.selfservis" to KnownAppSpec("Vodafone", SourceAppCategory.PRODUCTIVITY),
        "com.tmob.AveaOIM" to KnownAppSpec("Türk Telekom", SourceAppCategory.PRODUCTIVITY),

        // Productivity & Notes
        "com.google.android.calendar" to KnownAppSpec("Takvim", SourceAppCategory.PRODUCTIVITY),
        "com.google.android.keep" to KnownAppSpec("Google Keep", SourceAppCategory.PRODUCTIVITY),
        "com.google.android.apps.docs" to KnownAppSpec("Google Drive", SourceAppCategory.PRODUCTIVITY),
        "notion.id" to KnownAppSpec("Notion", SourceAppCategory.PRODUCTIVITY),
        "md.obsidian" to KnownAppSpec("Obsidian", SourceAppCategory.PRODUCTIVITY),
        "com.github.android" to KnownAppSpec("GitHub", SourceAppCategory.PRODUCTIVITY),
        "com.google.android.apps.photos" to KnownAppSpec("Fotoğraflar", SourceAppCategory.OTHER),
        "com.google.android.apps.maps" to KnownAppSpec("Haritalar", SourceAppCategory.TRAVEL)
    )

    fun detectForegroundApp(activity: Activity, intent: Intent?): SourceAppInfo? {
        val selfPkg = activity.packageName

        // 1. Official Android Digital Assistant EXTRA_ASSIST_PACKAGE (Power long-press)
        val assistPkg = intent?.getStringExtra(Intent.EXTRA_ASSIST_PACKAGE)
            ?.trim()
            ?.takeIf { isValidSourcePackage(it, selfPkg) }
        if (assistPkg != null) {
            return resolvePackage(activity, assistPkg)
        }

        // 2. Activity referrer (e.g. Share Sheet / Assist caller: "android-app://<pkg>")
        val referrerPkg = extractReferrerPackage(activity, intent)
            ?.takeIf { isValidSourcePackage(it, selfPkg) }
        if (referrerPkg != null) {
            return resolvePackage(activity, referrerPkg)
        }

        // 3. Optional user-granted UsageStatsManager fallback (works for Quick Settings Tile & MediaProjection)
        val usagePkg = queryRecentForegroundPackage(activity, selfPkg)
        if (usagePkg != null) {
            return resolvePackage(activity, usagePkg)
        }

        return null
    }

    fun detectForegroundAppFromContext(context: Context): SourceAppInfo? {
        val selfPkg = context.packageName
        val usagePkg = queryRecentForegroundPackage(context, selfPkg) ?: return null
        return resolvePackage(context, usagePkg)
    }

    fun hasUsageStatsPermission(context: Context): Boolean {
        return runCatching {
            val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager
                ?: return false
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                appOps.unsafeCheckOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(),
                    context.packageName
                )
            } else {
                @Suppress("DEPRECATION")
                appOps.checkOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(),
                    context.packageName
                )
            }
            mode == AppOpsManager.MODE_ALLOWED
        }.getOrDefault(false)
    }

    fun openUsageStatsSettings(context: Context) {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
        }.onFailure {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_SETTINGS).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                )
            }
        }
    }

    fun resolvePackage(context: Context, packageName: String): SourceAppInfo {
        val cleanPkg = packageName.trim()
        val known = knownApps[cleanPkg]
        if (known != null) {
            return SourceAppInfo(
                packageName = cleanPkg,
                displayName = known.displayName,
                category = known.category
            )
        }

        val pmLabel = runCatching {
            val pm = context.packageManager
            val appInfo = pm.getApplicationInfo(cleanPkg, 0)
            pm.getApplicationLabel(appInfo)?.toString()?.trim()?.takeIf { it.isNotBlank() && it != cleanPkg }
        }.getOrNull()

        val displayName = pmLabel ?: prettifyPackageName(cleanPkg)
        val category = inferCategory(cleanPkg, displayName)
        return SourceAppInfo(
            packageName = cleanPkg,
            displayName = displayName,
            category = category
        )
    }

    fun inferCategory(packageName: String?, displayName: String?): SourceAppCategory {
        val pkg = packageName?.trim().orEmpty()
        knownApps[pkg]?.let { return it.category }

        val combined = "${pkg.lowercase(Locale.US)} ${displayName.orEmpty().lowercase(Locale.forLanguageTag("tr"))}"
        return when {
            combined.contains("messaging") || combined.contains("mms") || combined.contains("sms") ||
                combined.contains("mesaj") || combined.contains("whatsapp") || combined.contains("telegram") ||
                combined.contains("signal") || combined.contains("slack") || combined.contains("discord") ->
                SourceAppCategory.MESSAGING

            combined.contains("bank") || combined.contains("kuveyt") || combined.contains("garanti") ||
                combined.contains("akbank") || combined.contains("ziraat") || combined.contains("enpara") ||
                combined.contains("papara") || combined.contains("iscep") || combined.contains("ykb") ||
                combined.contains("finans") || combined.contains("qnb") || combined.contains("teb") ->
                SourceAppCategory.BANKING

            combined.contains("chrome") || combined.contains("firefox") || combined.contains("browser") ||
                combined.contains("brave") || combined.contains("opera") || combined.contains("edge") ->
                SourceAppCategory.BROWSER

            combined.contains("mail") || combined.contains("gmail") || combined.contains("outlook") ->
                SourceAppCategory.EMAIL

            combined.contains("thy") || combined.contains("turkishairlines") || combined.contains("pegasus") ||
                combined.contains("booking") || combined.contains("airbnb") || combined.contains("obilet") ->
                SourceAppCategory.TRAVEL

            combined.contains("mhrs") || combined.contains("saglik") || combined.contains("enabiz") ->
                SourceAppCategory.HEALTH

            combined.contains("trendyol") || combined.contains("hepsiburada") || combined.contains("amazon") ||
                combined.contains("getir") || combined.contains("yemeksepeti") ->
                SourceAppCategory.SHOPPING

            combined.contains("instagram") || combined.contains("twitter") || combined.contains("youtube") ||
                combined.contains("reddit") || combined.contains("linkedin") ->
                SourceAppCategory.SOCIAL

            else -> SourceAppCategory.OTHER
        }
    }

    /**
     * Graceful fallback when OS foreground package was not provided (e.g., gallery import or Usage Access off).
     * Recognizes high-confidence app headers in screenshot OCR without fabricating uncertain sources.
     */
    fun inferFromOcrText(ocrText: String): SourceAppInfo? {
        if (ocrText.isBlank()) return null
        val lower = ocrText.lowercase(Locale.forLanguageTag("tr"))
        return when {
            lower.contains("sms") || lower.contains("kısa mesaj") || lower.contains("rcs") ||
                (lower.contains("mesaj") && (lower.contains("gönder") || lower.contains("bugün") || lower.contains("dün"))) ->
                SourceAppInfo("com.google.android.apps.messaging", "Mesajlar", SourceAppCategory.MESSAGING)
            lower.contains("kuveyt türk") || lower.contains("kuveyttürk") ->
                SourceAppInfo("com.kuveytturk.mobil", "Kuveyt Türk", SourceAppCategory.BANKING)
            lower.contains("garanti bbva") ->
                SourceAppInfo("com.garanti.cepsubesi", "Garanti BBVA", SourceAppCategory.BANKING)
            lower.contains("işcep") || lower.contains("iş bankası") ->
                SourceAppInfo("com.pozitron.iscep", "İşCep", SourceAppCategory.BANKING)
            lower.contains("yapı kredi") ->
                SourceAppInfo("com.ykb.android", "Yapı Kredi", SourceAppCategory.BANKING)
            lower.contains("akbank") ->
                SourceAppInfo("com.akbank.android.apps.akbank_direkt", "Akbank", SourceAppCategory.BANKING)
            lower.contains("ziraat") ->
                SourceAppInfo("com.ziraat.ziraatmobil", "Ziraat Mobil", SourceAppCategory.BANKING)
            lower.contains("enpara") ->
                SourceAppInfo("com.enpara.cep", "Enpara", SourceAppCategory.BANKING)
            lower.contains("whatsapp") ->
                SourceAppInfo("com.whatsapp", "WhatsApp", SourceAppCategory.MESSAGING)
            lower.contains("telegram") ->
                SourceAppInfo("org.telegram.messenger", "Telegram", SourceAppCategory.MESSAGING)
            else -> null
        }
    }

    private fun extractReferrerPackage(activity: Activity, intent: Intent?): String? {
        val uri = activity.referrer ?: run {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent?.getParcelableExtra(Intent.EXTRA_REFERRER, android.net.Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent?.getParcelableExtra(Intent.EXTRA_REFERRER)
            }
        }
        val host = uri?.takeIf { it.scheme == "android-app" }?.host?.trim()
        if (!host.isNullOrBlank()) return host
        return intent?.getStringExtra(Intent.EXTRA_REFERRER_NAME)
            ?.removePrefix("android-app://")
            ?.substringBefore("/")
            ?.trim()
            ?.takeIf { it.contains('.') }
    }

    private fun queryRecentForegroundPackage(context: Context, selfPkg: String): String? {
        if (!hasUsageStatsPermission(context)) return null
        return runCatching {
            val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
                ?: return null
            val now = System.currentTimeMillis()
            val events = usm.queryEvents(now - 30_000L, now) ?: return null
            val ev = UsageEvents.Event()
            var latestPkg: String? = null
            var latestTs = 0L
            while (events.hasNextEvent()) {
                events.getNextEvent(ev)
                val isForeground = ev.eventType == UsageEvents.Event.ACTIVITY_RESUMED ||
                    @Suppress("DEPRECATION")
                    (ev.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND)
                if (isForeground) {
                    val pkg = ev.packageName
                    if (pkg != null && isValidSourcePackage(pkg, selfPkg) && ev.timeStamp >= latestTs) {
                        latestTs = ev.timeStamp
                        latestPkg = pkg
                    }
                }
            }
            latestPkg
        }.getOrNull()
    }

    private fun isValidSourcePackage(pkg: String, selfPkg: String): Boolean {
        if (pkg.isBlank() || pkg == selfPkg) return false
        if (ignoredPackages.contains(pkg)) return false
        val lower = pkg.lowercase(Locale.US)
        if (lower.contains("launcher") || lower.contains("systemui") || lower.contains("permissioncontroller")) {
            return false
        }
        return true
    }

    private fun prettifyPackageName(pkg: String): String {
        val noise = setOf("com", "org", "net", "io", "tr", "gov", "android", "google", "apps", "app", "mobile", "mobil", "client", "main", "release")
        val segments = pkg.split('.').filter { it.isNotBlank() }
        val candidate = segments.lastOrNull { it.lowercase(Locale.US) !in noise }
            ?: segments.lastOrNull()
            ?: pkg
        return candidate
            .replace('_', ' ')
            .replace('-', ' ')
            .split(' ')
            .filter { it.isNotBlank() }
            .joinToString(" ") { part ->
                part.replaceFirstChar { ch -> ch.titlecase(Locale.forLanguageTag("tr")) }
            }
            .take(24)
    }
}
