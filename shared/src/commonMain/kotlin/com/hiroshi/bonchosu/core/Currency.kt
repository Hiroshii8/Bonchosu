package com.hiroshi.bonchosu.core

/**
 * Currencies a wallet can use. Amounts are stored as whole minor units (rupiah, cents, yen…), so
 * [exponent] says how many of those make one major unit: IDR 0 (1 unit = 1 rupiah), USD 2 (100 cents).
 * Because IDR has exponent 0, every amount stored before multi-currency support is already correct.
 */
enum class Currency(val code: String, val symbol: String, val exponent: Int, val displayName: String) {
    IDR("IDR", "Rp", 0, "Indonesian rupiah"),
    USD("USD", "$", 2, "US dollar"),
    EUR("EUR", "€", 2, "Euro"),
    GBP("GBP", "£", 2, "Pound sterling"),
    SGD("SGD", "S$", 2, "Singapore dollar"),
    MYR("MYR", "RM", 2, "Malaysian ringgit"),
    AUD("AUD", "A$", 2, "Australian dollar"),
    JPY("JPY", "¥", 0, "Japanese yen"),
    CNY("CNY", "CN¥", 2, "Chinese yuan"),
    THB("THB", "฿", 2, "Thai baht"),
    KRW("KRW", "₩", 0, "South Korean won"),
    INR("INR", "₹", 2, "Indian rupee"),
    PHP("PHP", "₱", 2, "Philippine peso"),
    VND("VND", "₫", 0, "Vietnamese dong"),
    ;

    /** Number of decimal digits shown. */
    val decimals get() = exponent

    /** What goes in front of an amount: "Rp ", "RM " or "$". */
    val prefix get() = if (symbol.last().isLetter()) "$symbol " else symbol

    /** Multiplier from a major unit to minor units, e.g. 100 for USD. */
    val scale: Long get() = pow10(exponent)

    companion object {
        val DEFAULT = IDR

        /** Currency for a stored code, or [DEFAULT] when the code is unknown or missing (old backups, old rows). */
        fun fromCode(code: String?): Currency =
            entries.firstOrNull { it.code.equals(code?.trim(), ignoreCase = true) } ?: DEFAULT

        /** Currency for a symbol or code found in pasted text: "$" is ambiguous, so it maps to USD. Null when unknown. */
        fun fromText(token: String): Currency? {
            val t = token.trim().trimEnd('.', ':').uppercase()
            return when (t) {
                "$" -> USD
                "€" -> EUR
                "£" -> GBP
                "¥" -> JPY
                "₩" -> KRW
                "₹" -> INR
                "₱" -> PHP
                "₫" -> VND
                "฿" -> THB
                "RM" -> MYR
                "S$", "SGD" -> SGD
                "A$", "AUD" -> AUD
                "CN¥", "CNY", "RMB" -> CNY
                else -> entries.firstOrNull { it.code == t }
            }
        }

        private fun pow10(n: Int): Long {
            var r = 1L
            repeat(n) { r *= 10 }
            return r
        }
    }
}
