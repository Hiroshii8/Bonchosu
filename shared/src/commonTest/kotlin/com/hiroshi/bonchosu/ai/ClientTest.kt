package com.hiroshi.bonchosu.ai

import com.hiroshi.bonchosu.data.settings.AiModel
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The two clients against a fake server: what they send, and what each kind of failure turns into. */
class ClientTest {

    private val sent = mutableListOf<HttpRequestData>()

    private fun http(handler: MockRequestHandleScope.(Int) -> HttpResponseData) = HttpClient(
        MockEngine { request -> sent.add(request); handler(sent.size) }
    ) { aiSetup() }

    private fun MockRequestHandleScope.reply(status: Int, body: String = "{}", vararg header: Pair<String, String>) =
        respond(body, HttpStatusCode.fromValue(status), headersOf(*header.map { it.first to listOf(it.second) }.toTypedArray()))

    private suspend fun AiClient.ask(model: AiModel, apiKey: String? = "test-key", images: List<AiImage> = emptyList()) =
        json(model, "sys", "hello", mapOf("type" to "object"), AiEffort.LOW, 100, apiKey, images)

    private suspend fun body(i: Int = 0) = parseJson(sent[i].body.toByteArray().decodeToString())

    private fun claude(http: HttpClient) = ClaudeClient({ null }, http)
    private fun gemini(http: HttpClient) = GeminiClient({ null }, http)

    private val ok = """{"stop_reason":"end_turn","content":[{"type":"thinking","thinking":""},{"type":"text","text":"{\"a\":"},{"type":"text","text":"1}"}]}"""

    @Test
    fun `no key sends nothing`() = runTest {
        assertEquals(AiReply.NoKey, claude(http { reply(200, ok) }).ask(AiModel.OPUS, apiKey = null))
        assertEquals(AiReply.NoKey, gemini(http { reply(200, ok) }).ask(AiModel.GEMINI_PRO, apiKey = null))
        assertEquals(0, sent.size)
    }

    @Test
    fun `Claude sends the schema effort and fallback and joins the text blocks`() = runTest {
        assertEquals(AiReply.Ok("""{"a":1}"""), claude(http { reply(200, ok) }).ask(AiModel.OPUS, images = listOf(AiImage("QUJD"))))
        val headers = sent[0].headers
        assertEquals("test-key", headers["x-api-key"])
        assertEquals("2023-06-01", headers["anthropic-version"])
        assertEquals("server-side-fallback-2026-07-01", headers["anthropic-beta"])
        val b = body()
        assertEquals("claude-opus-5-5", b["model"].text())
        assertEquals(100, b["max_tokens"].long(0))
        assertEquals("default", b["fallbacks"].text())
        assertEquals("low", b["output_config"]["effort"].text())
        assertEquals("object", b["output_config"]["format"]["schema"]["type"].text())
        val content = b["messages"].items()[0]["content"].items()
        assertEquals("QUJD", content[0]["source"]["data"].text())
        assertEquals("hello", content[1]["text"].text())
    }

    @Test
    fun `Claude Haiku has no fallback and sends plain text`() = runTest {
        claude(http { reply(200, ok) }).ask(AiModel.HAIKU)
        assertNull(sent[0].headers["anthropic-beta"])
        assertNull(body()["fallbacks"])
        assertEquals("hello", body()["messages"].items()[0]["content"].text())
    }

    @Test
    fun `refusals and cut-off answers are no answer`() = runTest {
        for (stop in listOf("refusal", "max_tokens", "schema_enforcement_failed")) {
            val answer = """{"stop_reason":"$stop","content":[{"type":"text","text":"{"}]}"""
            assertEquals(AiReply.NoAnswer, claude(http { reply(200, answer) }).ask(AiModel.OPUS), stop)
        }
        assertEquals(AiReply.NoAnswer, claude(http { reply(200, """{"stop_reason":"end_turn","content":[]}""") }).ask(AiModel.OPUS))
        assertEquals(AiReply.Failed(null), claude(http { reply(200, "<html>") }).ask(AiModel.OPUS))
    }

    @Test
    fun `Claude errors`() = runTest {
        suspend fun status(code: Int, body: String = "{}") =
            claude(http { reply(code, body, "x-should-retry" to "false") }).ask(AiModel.OPUS)
        assertEquals(AiReply.BadKey, status(401))
        assertEquals(AiReply.BadKey, status(403))
        assertEquals(AiReply.Busy, status(429))
        assertEquals(AiReply.Busy, status(529))
        assertEquals(AiReply.NoCredit, status(402))
        assertEquals(AiReply.NoCredit, status(400, """{"error":{"message":"Your credit balance is too low"}}"""))
        assertEquals(AiReply.Failed(400), status(400))
    }

    @Test
    fun `Claude retries twice then gives up`() = runTest {
        assertEquals(AiReply.Busy, claude(http { reply(529) }).ask(AiModel.OPUS))
        assertEquals(3, sent.size)
        sent.clear()
        assertEquals(AiReply.Ok("""{"a":1}"""), claude(http { n -> if (n == 1) reply(500) else reply(200, ok) }).ask(AiModel.OPUS))
        assertEquals(2, sent.size)
        sent.clear()
        assertEquals(AiReply.BadKey, claude(http { reply(401) }).ask(AiModel.OPUS))
        assertEquals(1, sent.size)
    }

    @Test
    fun `no connection is offline`() = runTest {
        assertEquals(AiReply.Offline, claude(http { throw IOException("unreachable") }).ask(AiModel.OPUS))
        assertEquals(3, sent.size)
        sent.clear()
        assertEquals(AiReply.Offline, gemini(http { throw IOException("unreachable") }).ask(AiModel.GEMINI_PRO))
        assertEquals(1, sent.size)
    }

    @Test
    fun `Gemini answers errors and retries`() = runTest {
        val answer = """{"candidates":[{"finishReason":"STOP","content":{"parts":[{"text":"{}"}]}}]}"""
        assertEquals(AiReply.Ok("{}"), gemini(http { reply(200, answer) }).ask(AiModel.GEMINI_PRO))
        assertEquals("test-key", sent[0].headers["x-goog-api-key"])
        assertEquals("hello", body()["contents"].items()[0]["parts"].items()[0]["text"].text())
        suspend fun status(code: Int, body: String = "{}") = gemini(http { reply(code, body) }).ask(AiModel.GEMINI_PRO)
        assertEquals(AiReply.BadKey, status(400, "API_KEY_INVALID"))
        assertEquals(AiReply.BadKey, status(403))
        assertEquals(AiReply.NoCredit, status(402))
        assertEquals(AiReply.NoQuota, status(429, "You exceeded your current quota"))
        assertEquals(AiReply.Failed(404), status(404))
        sent.clear()
        assertEquals(AiReply.Busy, status(503))
        assertEquals(3, sent.size)
    }
}
