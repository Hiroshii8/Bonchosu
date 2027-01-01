package com.hiroshi.bonchosu.core

import kotlin.math.roundToLong

/**
 * Amounts are stored as whole minor units in a Long (no floating point, ever): rupiah for IDR, cents for USD.
 * [Currency.exponent] says how many decimal digits a currency has.
 *
 * IDR keeps Indonesian grouping ("Rp 1.250.000") whatever the UI language, because that's how rupiah amounts are
 * written. Other currencies use "US$1,250.00"-style grouping with a dot decimal.
 */
object Money {

    /** "Rp 1.250.000", "−Rp 35.000", "$1,250.50", "¥1,250". */
    fun format(amount: Long, currency: Currency = Currency.DEFAULT, withSymbol: Boolean = true): String {
        val negative = amount < 0
        val absolute = kotlin.math.abs(amount)
        val body = if (currency.exponent == 0) {
            // Rupiah groups with dots ("1.250.000"); other whole-unit currencies such as yen group with commas.
            group(absolute.toString(), if (currency == Currency.IDR) '.' else ',')
        } else {
            val whole = absolute / currency.scale
            val frac = (absolute % currency.scale).toString().padStart(currency.exponent, '0')
            group(whole.toString(), ',') + "." + frac
        }
        val text = when {
            !withSymbol -> body
            currency == Currency.IDR -> "Rp $body"
            currency.symbol.last().isLetter() -> "${currency.symbol} $body"
            else -> currency.symbol + body
        }
        return if (negative) "−$text" else text
    }

    /** "+Rp 50.000" / "−Rp 50.000" / "Rp 0". */
    fun formatSigned(amount: Long, currency: Currency = Currency.DEFAULT): String = when {
        amount > 0 -> "+" + format(amount, currency)
        else -> format(amount, currency)
    }

    /** Short form for charts: "1,2 jt", "850 rb" for rupiah; "1.2K", "850" for other currencies. */
    fun formatShort(amount: Long, currency: Currency = Currency.DEFAULT): String {
        val a = kotlin.math.abs(amount)
        val sign = if (amount < 0) "−" else ""
        if (currency != Currency.IDR) {
            val major = a.toDouble() / currency.scale
            return sign + when {
                major >= 1_000_000_000 -> oneDecimal(major / 1_000_000_000.0, ".") + "B"
                major >= 1_000_000 -> oneDecimal(major / 1_000_000.0, ".") + "M"
                major >= 1_000 -> oneDecimal(major / 1_000.0, ".") + "K"
                else -> oneDecimal(major, ".").removeSuffix(".0")
            }
        }
        return when {
            a >= 1_000_000_000 -> sign + oneDecimal(a / 1_000_000_000.0, ",") + " M"
            a >= 1_000_000 -> sign + oneDecimal(a / 1_000_000.0, ",") + " jt"
            a >= 1_000 -> sign + (a / 1_000).toString() + " rb"
            else -> sign + a.toString()
        }
    }

    private fun oneDecimal(v: Double, decimalSeparator: String): String {
        val tenths = (v * 10).roundToLong()
        val whole = tenths / 10
        val frac = tenths % 10
        return if (frac == 0L) whole.toString() else "$whole$decimalSeparator$frac"
    }

    private fun group(digits: String, separator: Char): String =
        digits.reversed().chunked(3).joinToString(separator.toString()).reversed()

    /**
     * Parses rupiah text as written in bank notifications and statements:
     * "1.250.000,00", "50.000", "1,250,000.00", "Rp35.000." → whole rupiah.
     * Returns null if there are no digits.
     */
    fun parseRupiah(raw: String): Long? {
        var s = raw.trim().trimEnd('.', ',', ' ')
        // Drop a 1–2 digit decimal part (",00" / ".00" / ",5").
        s = s.replace(Regex("""[.,]\d{1,2}$"""), "")
        val digits = s.filter { it.isDigit() }
        if (digits.isEmpty() || digits.length > 15) return null
        return digits.toLongOrNull()
    }

    /**
     * Parses an amount typed or pasted in [currency] into minor units: "12.50" in USD → 1250, "1,250.5" → 125050.
     * A separator followed by 1–[Currency.exponent] digits is the decimal point; anything else is grouping.
     * Returns null if there are no digits or the value is too large.
     */
    fun parseAmount(raw: String, currency: Currency = Currency.DEFAULT): Long? {
        if (currency.exponent == 0) return parseRupiah(raw)
        val s = raw.trim().trimEnd('.', ',', ' ')
        val lastSep = s.indexOfLast { it == '.' || it == ',' }
        val tail = if (lastSep >= 0) s.substring(lastSep + 1) else ""
        val hasDecimals = lastSep >= 0 && tail.isNotEmpty() && tail.all(Char::isDigit) &&
            tail.length in 1..currency.exponent
        val wholePart = (if (hasDecimals) s.substring(0, lastSep) else s).filter(Char::isDigit)
        val fracPart = if (hasDecimals) tail.padEnd(currency.exponent, '0') else "0".repeat(currency.exponent)
        if (wholePart.isEmpty() && !hasDecimals) return null
        if (wholePart.length > 15) return null
        val whole = if (wholePart.isEmpty()) 0L else wholePart.toLongOrNull() ?: return null
        val frac = if (currency.exponent == 0) 0L else fracPart.toLongOrNull() ?: return null
        return whole * currency.scale + frac
    }
}
