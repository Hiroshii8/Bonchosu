package com.hiroshi.bonchosu.capture

import com.hiroshi.bonchosu.data.db.TxType

// Pure Kotlin: guesses a category for a captured transaction.

sealed interface CategoryGuess {
    val confident: Boolean

    /** From your own past corrections: the strongest signal. */
    data class Learned(val categoryId: Long) : CategoryGuess { override val confident = true }

    /** From a word you set yourself (Settings → Keyword rules). */
    data class Custom(val categoryId: Long) : CategoryGuess { override val confident = true }

    /** From the built-in keyword list; resolve the key to a category id. */
    data class Builtin(val key: String) : CategoryGuess { override val confident = true }

    data object Unknown : CategoryGuess { override val confident = false }
}

/** Your own word → category rule. [type] is the category's side (expense or income); a rule only matches that side. */
data class KeywordRule(val keyword: String, val categoryId: Long, val type: TxType)

object Keywords {
    /** How a typed word is stored and compared: "  Kopi   KENANGAN " → "kopi kenangan". */
    fun normalize(raw: String): String = raw.lowercase().trim().replace(Regex("""\s+"""), " ")

    /** Whole words only, so "bca" doesn't match "abcabc", but "kopi" matches "Kopi Kenangan". */
    fun matches(keyword: String, lowerText: String): Boolean =
        keyword.isNotEmpty() && Regex("""(?<![\p{L}\p{N}])${Regex.escape(keyword)}(?![\p{L}\p{N}])""").containsMatchIn(lowerText)
}

/**
 * A guess for one transaction. [learned] = it came from a merchant you confirmed before. [autoConfirm] = and you
 * also said yes to auto-confirming that merchant: the only kind of guess that may skip review on its own.
 */
data class Hint(val categoryId: Long?, val sure: Boolean, val learned: Boolean = false, val autoConfirm: Boolean = false)

/** What the guesser knows, loaded once per batch of transactions. */
class CategoryHints(
    private val learned: Map<String, Long>,
    private val keywords: List<KeywordRule>,
    /** Built-in key → category id, for categories you haven't hidden. */
    private val builtinIds: Map<String, Long>,
    /** Category id → its side, so a remembered expense category is never put on an income (a refund, say). */
    private val categoryTypes: Map<Long, TxType> = emptyMap(),
    /** Merchant keys you marked "auto-confirm next time". */
    private val autoKeys: Set<String> = emptySet(),
) {
    /** The category to use (null = none fits) and whether it's sure enough to save without review. */
    fun guess(type: TxType, merchant: String?, rawText: String): Pair<Long?, Boolean> =
        hint(type, merchant, rawText).let { it.categoryId to it.sure }

    fun hint(type: TxType, merchant: String?, rawText: String): Hint {
        val text = listOfNotNull(merchant, rawText).joinToString(" ")
        val key = merchant?.let(MerchantKey::of)
        // A remembered category only counts on its own side; otherwise fall through to the word lists.
        val usable = key?.let { learned[it] }?.takeIf { id -> categoryTypes[id].let { it == null || it == type } }
        val learnedHere = if (usable != null) learned else emptyMap()
        return when (val g = Categorizer.guess(type, key, text, learnedHere, keywords)) {
            is CategoryGuess.Learned -> Hint(g.categoryId, sure = true, learned = true, autoConfirm = key in autoKeys)
            is CategoryGuess.Custom -> Hint(g.categoryId, sure = true)
            is CategoryGuess.Builtin -> builtinIds[g.key].let { Hint(it, sure = it != null) }
            CategoryGuess.Unknown -> Hint(null, sure = false)
        }
    }
}

object MerchantKey {
    /**
     * Normalised merchant used as the learning key: "KOPI SENJA  " → "kopi senja".
     * Reference numbers and store codes are dropped, so "GOFOOD*KOPI KENANGAN 8812" and "… 9930" are one merchant:
     * a word goes when it has 3+ digits ("t123", "8812") or is a number of 2+ digits. Single digits stay ("7 eleven").
     */
    fun of(merchant: String): String {
        val words = merchant.lowercase().replace(Regex("""[^a-z0-9 ]"""), " ").split(' ').filter { it.isNotEmpty() }
        val kept = words.filterNot { w -> w.count(Char::isDigit) >= 3 || (w.length >= 2 && w.all(Char::isDigit)) }
        return (kept.ifEmpty { words }).joinToString(" ")
    }

    /** Display form: "KOPI SENJA" → "Kopi Senja"; mixed-case names are left alone. */
    fun pretty(raw: String): String {
        val s = raw.trim().replace(Regex("""\s+"""), " ")
        if (s != s.uppercase()) return s
        return s.lowercase().split(" ").joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }
    }
}

object Categorizer {

    /**
     * Order: your corrections for this exact merchant, then your own words, then the built-in list.
     * @param learned merchantKey → categoryId, from confirmed captures.
     * @param merchantKey normalised merchant (MerchantKey.of), if any.
     * @param custom your own word rules; the longest matching word wins.
     */
    fun guess(
        type: TxType,
        merchantKey: String?,
        rawText: String,
        learned: Map<String, Long>,
        custom: List<KeywordRule> = emptyList(),
    ): CategoryGuess {
        merchantKey?.let { learned[it] }?.let { return CategoryGuess.Learned(it) }

        val text = rawText.lowercase()
        custom.filter { it.type == type && Keywords.matches(it.keyword, text) }
            .maxByOrNull { it.keyword.length }
            ?.let { return CategoryGuess.Custom(it.categoryId) }

        val rules = if (type == TxType.INCOME) INCOME_RULES else EXPENSE_RULES
        for ((key, patterns) in rules) {
            if (patterns.any { it.containsMatchIn(text) }) return CategoryGuess.Builtin(key)
        }
        return CategoryGuess.Unknown
    }

    private fun words(vararg w: String) = w.map { Regex("""\b${Regex.escape(it)}\b""") }

    // Order matters: first match wins ("grabfood" must hit food before "grab" hits transport).
    private val EXPENSE_RULES: List<Pair<String, List<Regex>>> = listOf(
        "fees" to words("biaya adm", "biaya admin", "biaya transfer", "admin fee", "materai", "biaya layanan", "transfer fee", "service fee", "stamp duty"),
        "food" to words(
            "grabfood", "gofood", "shopeefood", "kopi", "coffee", "cafe", "kafe", "resto", "restoran", "restaurant",
            "bakso", "warung", "starbucks", "kfc", "mcd", "mcdonald", "janji jiwa", "chatime", "pizza", "burger",
        ),
        "groceries" to words(
            "indomaret", "alfamart", "alfamidi", "superindo", "hypermart", "transmart", "lotte mart", "ranch market",
            "sayurbox", "astro", "fresh mart", "groceries", "grocery", "supermarket",
        ),
        "transport" to words(
            "gojek", "goride", "gocar", "grab", "grabbike", "grabcar", "maxim", "bluebird", "krl", "kai", "mrt",
            "transjakarta", "tol", "e-toll", "pertamina", "spbu", "shell", "parkir", "parking", "toll", "fuel", "taxi",
        ),
        "bills" to words(
            "pln", "token listrik", "listrik", "pdam", "telkom", "indihome", "bpjs", "pulsa", "paket data",
            "telkomsel", "indosat", "smartfren", "biznet", "first media", "iuran", "cicilan", "electricity", "water bill", "internet bill", "phone credit",
            "data package", "installment",
        ),
        "entertainment" to words(
            "netflix", "spotify", "youtube", "disney", "vidio", "cgv", "xxi", "cinema", "bioskop", "steam", "playstation",
        ),
        "health" to words("apotek", "kimia farma", "guardian", "watsons", "halodoc", "klinik", "rumah sakit", "dokter", "pharmacy", "clinic", "hospital", "doctor"),
        "education" to words("sekolah", "kursus", "udemy", "coursera", "ruangguru", "gramedia", "spp", "school", "tuition", "course"),
        "shopping" to words("tokopedia", "shopee", "lazada", "blibli", "tiktok shop", "zalora", "uniqlo", "ikea", "ace hardware"),
    )

    private val INCOME_RULES: List<Pair<String, List<Regex>>> = listOf(
        "salary" to words("gaji", "payroll", "salary"),
        "bonus" to words("bonus", "thr"),
        "interest" to words("bunga", "interest"),
    )
}
