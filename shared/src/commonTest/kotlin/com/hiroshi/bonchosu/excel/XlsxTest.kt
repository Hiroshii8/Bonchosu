package com.hiroshi.bonchosu.excel

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/** The zip and XML layers, on every platform (iOS has its own zlib code). */
class XlsxTest {

    @Test
    fun `a written workbook reads back`() {
        val text = "<a & \"b\"> 🍜\nsecond line"
        val rows = listOf(
            listOf(Cell.Text(text, true), Cell.Money(-5, exponent = 2), Cell.Date(LocalDate(2026, 12, 29))),
            listOf(Cell.Money(35_000), Cell.Empty, Cell.Number(0.25, percent = true)),
        )
        val book = XlsxReader.read(XlsxWriter.toBytes(listOf(Sheet("One & two", rows))))
        val read = book.getValue("One & two")
        assertEquals(text, read[0][0].text)
        assertEquals("-0.05", read[0][1].text)
        assertEquals(LocalDate(2026, 12, 29), read[0][2].date?.date)
        assertEquals("35000", read[1][0].text)
        assertEquals(0.25, read[1][2].number)
    }

    @Test
    fun `zip parts survive the round trip large and empty ones too`() {
        val large = ByteArray(200_000) { (it * 31 % 251).toByte() }
        val zip = Zip.write(listOf("a.xml" to large, "empty.xml" to ByteArray(0)))
        val parts = Zip.read(zip, 1_000_000) { true }!!
        assertContentEquals(large, parts.getValue("a.xml"))
        assertEquals(0, parts.getValue("empty.xml").size)
        assertFailsWith<XlsxFormatException> { Zip.read(zip, 1_000) { true } }
        assertNull(Zip.read("not a zip".encodeToByteArray(), 1_000) { true })
        assertEquals(0xCBF43926L, Zip.crc32("123456789".encodeToByteArray()))
    }

    @Test
    fun `junk and DTDs are refused`() {
        assertFailsWith<XlsxFormatException> { XlsxReader.read("date,amount".encodeToByteArray()) }
        val bomb = """<?xml version="1.0"?><!DOCTYPE x [<!ENTITY a "aaaa">]><workbook>&a;</workbook>"""
        val zip = Zip.write(listOf("xl/workbook.xml" to bomb.encodeToByteArray()))
        assertFailsWith<XlsxFormatException> { XlsxReader.read(zip) }
        val cut = Zip.write(listOf("xl/workbook.xml" to "<workbook><sheets>".encodeToByteArray()))
        assertFailsWith<XlsxFormatException> { XlsxReader.read(cut) }
    }
}
