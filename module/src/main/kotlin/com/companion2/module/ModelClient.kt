package com.companion2.module

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

/** One completion call to the module's model. The module owns its key and its spend, not the app's. */
interface ModelClient {
    suspend fun complete(model: String, system: String, messages: List<String>, maxTokens: Int, temperature: Double): ModelReply
}

data class ModelReply(
    val text: String,
    val promptTokens: Int,
    val completionTokens: Int,
    val costUsd: Double,
    val latencyMs: Long,
)

class ModelException(message: String, val status: Int = 0, val body: String? = null) : IOException(message)

/**
 * DeepSeek's chat-completions endpoint, which the module calls directly with its own key.
 * Knows nothing about sessions, gates or the boundary.
 */
class DeepSeekClient(
    private val apiKey: () -> String?,
    private val baseUrl: String = "https://api.deepseek.com/v1",
    private val usdPerMillionPrompt: Double = 0.27,
    private val usdPerMillionCompletion: Double = 1.10,
    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build(),
) : ModelClient {

    override suspend fun complete(
        model: String,
        system: String,
        messages: List<String>,
        maxTokens: Int,
        temperature: Double,
    ): ModelReply = withContext(Dispatchers.IO) {
        val key = apiKey() ?: throw ModelException("No module key is set")
        val body = buildJsonObject {
            put("model", model)
            put("messages", buildJsonArray {
                add(buildJsonObject { put("role", "system"); put("content", system) })
                for (m in messages) add(buildJsonObject { put("role", "user"); put("content", m) })
            })
            put("max_tokens", maxTokens)
            put("temperature", temperature)
        }.toString()
        val started = System.currentTimeMillis()
        val call = http.newCall(
            Request.Builder()
                .url("$baseUrl/chat/completions")
                .header("Authorization", "Bearer $key")
                .post(body.toRequestBody("application/json".toMediaType()))
                .build()
        )
        call.execute().use { res ->
            val text = res.body?.string().orEmpty()
            if (!res.isSuccessful) throw ModelException("DeepSeek call failed: ${res.code}", res.code, text.take(2000))
            val o = contractJson.parseToJsonElement(text).jsonObject
            val content = o["choices"]?.let { contractJson.decodeFromJsonElement(kotlinx.serialization.builtins.ListSerializer(kotlinx.serialization.json.JsonObject.serializer()), it) }
                ?.firstOrNull()?.get("message")?.jsonObject?.get("content")?.jsonPrimitive?.contentOrNull
                ?: throw ModelException("DeepSeek reply had no message content", res.code, text.take(2000))
            val usage = o["usage"]?.jsonObject
            val prompt = usage?.get("prompt_tokens")?.jsonPrimitive?.intOrNull ?: 0
            val completion = usage?.get("completion_tokens")?.jsonPrimitive?.intOrNull ?: 0
            ModelReply(
                text = content,
                promptTokens = prompt,
                completionTokens = completion,
                costUsd = prompt / 1e6 * usdPerMillionPrompt + completion / 1e6 * usdPerMillionCompletion,
                latencyMs = System.currentTimeMillis() - started,
            )
        }
    }
}
