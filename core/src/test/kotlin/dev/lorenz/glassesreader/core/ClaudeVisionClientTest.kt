package dev.lorenz.glassesreader.core

import com.anthropic.core.jsonMapper
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ClaudeVisionClientTest {
    private fun bodyJson(model: String): com.fasterxml.jackson.databind.JsonNode {
        val c = ClaudeVisionClient(apiKey = "test-key", model = model)
        val params = c.buildParams(byteArrayOf(1, 2, 3), AskRequest(question = "这个词什么意思？"))
        val mapper = jsonMapper()
        return mapper.readTree(mapper.writeValueAsString(params._body()))
    }

    @Test fun requestHasImageThenTextAndFallbacks() {
        val body = bodyJson("claude-opus-5-5")
        assertEquals("claude-opus-5-5", body["model"].asText())
        val content = body["messages"][0]["content"]
        assertEquals("image", content[0]["type"].asText())
        assertEquals("image/jpeg", content[0]["source"]["media_type"].asText())
        assertEquals("AQID", content[0]["source"]["data"].asText())
        assertEquals("text", content[1]["type"].asText())
        assertTrue(content[1]["text"].asText().contains("这个词什么意思"))
        assertEquals("low", body["output_config"]["effort"].asText())
        assertEquals("default", body["fallbacks"].asText())
        assertTrue(body["system"].asText().contains("At most 3 short sentences"))
    }

    @Test fun haikuHasNoServerFallback() {
        assertFalse(bodyJson("claude-haiku-5-5").has("fallbacks"))
        assertFalse(ClaudeVisionClient.supportsServerFallback("claude-haiku-5-5"))
        assertTrue(ClaudeVisionClient.supportsServerFallback("claude-sonnet-5-5"))
    }
}
