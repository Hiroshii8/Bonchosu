package com.hiroshi.bonchosu.ai

import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.Test

class GeminiFormatTest {

    @Test
    fun `the request carries system user schema and thinking level`() {
        @Suppress("UNCHECKED_CAST")
        val body = GeminiFormat.request("be brief", "hello", CaptureCheck.schema, AiEffort.LOW, 8_000)
        val json = toJson(body)
        assertEquals("be brief", json["systemInstruction"]["parts"].items()[0]["text"].text())
        assertEquals("hello", json["contents"].items()[0]["parts"].items()[0]["text"].text())
        val config = json["generationConfig"]
        assertEquals("application/json", config["responseMimeType"].text())
        assertEquals("LOW", config["thinkingConfig"]["thinkingLevel"].text())
        // Gemini's schema subset: capital type names, no additionalProperties anywhere.
        val schema = config["responseSchema"]
        assertEquals("OBJECT", schema["type"].text())
        assertEquals("ARRAY", schema["properties"]["results"]["type"].text())
        assertEquals("INTEGER", schema["properties"]["results"]["items"]["properties"]["id"]["type"].text())
        assertFalse(schema.toString().contains("additionalProperties"))
        assertEquals(listOf("high", "medium", "low"), schema["properties"]["results"]["items"]["properties"]["confidence"]["enum"].items().map { it.text() })
    }

    @Test
    fun `answers are read thoughts skipped blocks and cut-offs refused`() {
        val ok = parseJson("""{"candidates":[{"finishReason":"STOP","content":{"parts":[{"text":"thinking…","thought":true},{"text":"{\"results\":"},{"text":"[]}"}]}}]}""")
        assertEquals(AiReply.Ok("""{"results":[]}"""), GeminiFormat.answer(ok))
        assertEquals(AiReply.NoAnswer, GeminiFormat.answer(parseJson("""{"candidates":[{"finishReason":"SAFETY","content":{"parts":[]}}]}""")))
        assertEquals(AiReply.NoAnswer, GeminiFormat.answer(parseJson("""{"candidates":[{"finishReason":"MAX_TOKENS","content":{"parts":[{"text":"{\"res"}]}}]}""")))
        assertEquals(AiReply.NoAnswer, GeminiFormat.answer(parseJson("""{"promptFeedback":{"blockReason":"SAFETY"}}""")))
    }
}
