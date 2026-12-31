package com.hiroshi.bonchosu.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MoneyCurrencyTest {

    @Test
    fun `rupiah output is unchanged by the currency-aware format`() {
        assertEquals("Rp 12.480.500", Money.format(12_480_500, Currency.IDR))
        assertEquals("Rp 12.480.500", Money.format(12_480_500))
        assertEquals("−Rp 35.000", Money.format(-35_000, Currency.IDR))
    }

    @Test
    fun `minor units are shown with the currency's decimals`() {
        assertEquals("$12.50", Money.format(1_250, Currency.USD))
        assertEquals("$1,250.05", Money.format(125_005, Currency.USD))
        assertEquals("−$0.07", Money.format(-7, Currency.USD))
        assertEquals("€3.00", Money.format(300, Currency.EUR))
        assertEquals("¥1,250", Money.format(1_250, Currency.JPY))
        assertEquals("S$4.20", Money.format(420, Currency.SGD))
    }

    @Test
    fun `symbol can be left out`() {
        assertEquals("1,250.00", Money.format(125_000, Currency.USD, withSymbol = false))
    }

    @Test
    fun `signed and short forms use the currency`() {
        assertEquals("+$50.00", Money.formatSigned(5_000, Currency.USD))
        assertEquals("1.2K", Money.formatShort(120_000, Currency.USD))
        assertEquals("−2.5M", Money.formatShort(-250_000_000, Currency.USD))
        assertEquals("1,2 jt", Money.formatShort(1_215_300))
    }

    @Test
    fun `parses typed amounts into minor units`() {
        assertEquals(1_250L, Money.parseAmount("12.50", Currency.USD))
        assertEquals(125_050L, Money.parseAmount("1,250.5", Currency.USD))
        assertEquals(125_000L, Money.parseAmount("1,250", Currency.USD))
        assertEquals(7L, Money.parseAmount("0.07", Currency.USD))
        assertEquals(1_250_000L, Money.parseAmount("1.250.000,00", Currency.IDR))
        assertEquals(1_250L, Money.parseAmount("1.250", Currency.JPY))
    }

    @Test
    fun `parsing returns null without digits`() {
        assertNull(Money.parseAmount("", Currency.USD))
        assertNull(Money.parseAmount("USD", Currency.USD))
    }

    @Test
    fun `currency codes and symbols map to currencies`() {
        assertEquals(Currency.USD, Currency.fromText("$"))
        assertEquals(Currency.EUR, Currency.fromText("€"))
        assertEquals(Currency.SGD, Currency.fromText("S$"))
        assertEquals(Currency.IDR, Currency.fromText("idr"))
        assertNull(Currency.fromText("zz"))
    }

    @Test
    fun `missing or unknown codes fall back to rupiah`() {
        assertEquals(Currency.IDR, Currency.fromCode(null))
        assertEquals(Currency.IDR, Currency.fromCode("XYZ"))
        assertEquals(Currency.USD, Currency.fromCode("usd"))
    }
}
