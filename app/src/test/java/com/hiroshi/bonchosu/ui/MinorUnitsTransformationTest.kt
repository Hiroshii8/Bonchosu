package com.hiroshi.bonchosu.ui

import androidx.compose.ui.text.AnnotatedString
import com.hiroshi.bonchosu.ui.components.MinorUnitsTransformation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MinorUnitsTransformationTest {

    private fun show(digits: String) = MinorUnitsTransformation(2).filter(AnnotatedString(digits))

    @Test
    fun `digits fill in from the cents`() {
        val shown = listOf("", "7", "12", "1250", "125000", "123456789").map { show(it).text.text }
        assertEquals(listOf("0.00", "0.07", "0.12", "12.50", "1,250.00", "1,234,567.89"), shown)
    }

    @Test
    fun `the cursor stays in bounds and in order`() {
        for (digits in listOf("", "7", "12", "1250", "125000", "123456789")) {
            val t = show(digits)
            val forward = (0..digits.length).map { t.offsetMapping.originalToTransformed(it) }
            assertEquals(forward.sorted(), forward)
            assertEquals(t.text.length, forward.last())
            // Every typed position survives the trip there and back.
            (0..digits.length).forEach { assertEquals(it, t.offsetMapping.transformedToOriginal(forward[it])) }
            (0..t.text.length).forEach { assertTrue(t.offsetMapping.transformedToOriginal(it) in 0..digits.length) }
        }
    }
}
