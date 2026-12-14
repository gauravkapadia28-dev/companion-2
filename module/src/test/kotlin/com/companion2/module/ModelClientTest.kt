package com.companion2.module

import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ModelClientTest {

    @Test
    fun parsesAReplyAndChargesItsOwnSpend() = runTest {
        val server = MockWebServer()
        server.enqueue(MockResponse().setBody("""
            {"choices":[{"message":{"role":"assistant","content":"hello again"}}],
             "usage":{"prompt_tokens":20,"completion_tokens":8}}
        """.trimIndent()))
        server.start()
        val client = DeepSeekClient({ "k" }, baseUrl = server.url("/v1").toString(), usdPerMillionPrompt = 1.0, usdPerMillionCompletion = 2.0)
        val reply = client.complete("deepseek-flash", "sys", listOf("hi"), 100, 0.5)
        assertEquals("hello again", reply.text)
        assertEquals(20, reply.promptTokens)
        assertEquals(8, reply.completionTokens)
        assertEquals(20 / 1e6 + 8 / 1e6 * 2, reply.costUsd, 1e-12)
        val req = server.takeRequest()
        assertEquals("/v1/chat/completions", req.path)
        assertTrue(req.getHeader("Authorization")!!.startsWith("Bearer "))
        assertTrue(req.body.readUtf8().contains("\"model\":\"deepseek-flash\""))
        server.shutdown()
    }

    @Test
    fun anErrorCarriesTheStatus() = runTest {
        val server = MockWebServer()
        server.enqueue(MockResponse().setResponseCode(401).setBody("{\"error\":\"bad key\"}"))
        server.start()
        val client = DeepSeekClient({ "k" }, baseUrl = server.url("/v1").toString())
        val e = runCatching { client.complete("deepseek-flash", "sys", listOf("hi"), 100, 0.5) }.exceptionOrNull()
        assertTrue(e is ModelException && e.status == 401)
        server.shutdown()
    }

    @Test
    fun noKeyFailsBeforeAnyCall() = runTest {
        val client = DeepSeekClient({ null })
        val e = runCatching { client.complete("deepseek-flash", "sys", listOf("hi"), 100, 0.5) }.exceptionOrNull()
        assertTrue(e is ModelException && e.message!!.contains("No module key"))
    }
}
