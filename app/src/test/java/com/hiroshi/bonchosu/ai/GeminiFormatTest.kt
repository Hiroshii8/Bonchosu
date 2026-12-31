package com.hiroshi.bonchosu.ai

import com.fasterxml.jackson.databind.ObjectMapper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class GeminiFormatTest {
    private val mapper = ObjectMapper()

    @Test
    fun `the request carries system, user, schema and thinking level`() {
        @Suppress("UNCHECKED_CAST")
        val body = GeminiFormat.request("be brief", "hello", CaptureCheck.schema, AiEffort.LOW, 8_000)
        val json = mapper.readTree(mapper.writeValueAsString(body))
        assertEquals("be brief", json["systemInstruction"]["parts"][0]["text"].asText())
        assertEquals("hello", json["contents"][0]["parts"][0]["text"].asText())
        val config = json["generationConfig"]
        assertEquals("application/json", config["responseMimeType"].asText())
        assertEquals("LOW", config["thinkingConfig"]["thinkingLevel"].asText())
        // Gemini's schema subset: capital type names, no additionalProperties anywhere.
        val schema = config["responseSchema"]
        assertEquals("OBJECT", schema["type"].asText())
        assertEquals("ARRAY", schema["properties"]["results"]["type"].asText())
        assertEquals("INTEGER", schema["properties"]["results"]["items"]["properties"]["id"]["type"].asText())
        assertFalse(mapper.writeValueAsString(schema).contains("additionalProperties"))
        assertEquals(listOf("high", "medium", "low"), schema["properties"]["results"]["items"]["properties"]["confidence"]["enum"].map { it.asText() })
    }

    @Test
    fun `answers are read, thoughts skipped, blocks and cut-offs refused`() {
        val ok = mapper.readTree("""{"candidates":[{"finishReason":"STOP","content":{"parts":[{"text":"thinking…","thought":true},{"text":"{\"results\":"},{"text":"[]}"}]}}]}""")
        assertEquals(AiReply.Ok("""{"results":[]}"""), GeminiFormat.answer(ok))
        assertEquals(AiReply.NoAnswer, GeminiFormat.answer(mapper.readTree("""{"candidates":[{"finishReason":"SAFETY","content":{"parts":[]}}]}""")))
        assertEquals(AiReply.NoAnswer, GeminiFormat.answer(mapper.readTree("""{"candidates":[{"finishReason":"MAX_TOKENS","content":{"parts":[{"text":"{\"res"}]}}]}""")))
        assertEquals(AiReply.NoAnswer, GeminiFormat.answer(mapper.readTree("""{"promptFeedback":{"blockReason":"SAFETY"}}""")))
    }
}
