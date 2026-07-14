package com.jarvis.assistant.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/** Simple result wrapper so callers don't need to catch exceptions everywhere. */
sealed class LlmResult {
    data class Success(val text: String) : LlmResult()
    data class Failure(val message: String) : LlmResult()
}

/**
 * Reserved integration point for deep, LLM-based UI reasoning.
 *
 * [CommandParser] handles the fixed local vocabulary ("open X", "click Y", "tap X Y")
 * instantly and offline. Everything else — ambiguous phrasing, multi-step requests,
 * "find the button that looks like a trash can" style reasoning over the actual screen
 * content — should eventually be routed here to a Gemini Flash or Claude model that can
 * look at the parsed accessibility tree (or a screenshot) and decide what to do.
 *
 * Nothing here calls a real endpoint yet — [reasonAboutScreen] is a stub so the app builds
 * and runs standalone. To wire it up:
 *   1. Add your API key (do NOT hardcode it — read it from BuildConfig / an encrypted
 *      local store / a backend proxy you control).
 *   2. Point [endpoint] at the Gemini `generateContent` REST endpoint or the Claude
 *      `/v1/messages` endpoint.
 *   3. Build the request body for that provider's schema and parse its response shape.
 *   4. Have CommandExecutor call this for [com.jarvis.assistant.intentengine.Command.NeedsDeepReasoning]
 *      instead of just logging "not understood".
 */
class LlmApiClient(
    private var apiKey: String? = null,
    private var endpoint: String = GEMINI_FLASH_ENDPOINT
) {
    companion object {
        const val GEMINI_FLASH_ENDPOINT =
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-1.5-flash:generateContent"
        const val CLAUDE_ENDPOINT = "https://api.anthropic.com/v1/messages"
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    fun configure(apiKey: String, endpoint: String = GEMINI_FLASH_ENDPOINT) {
        this.apiKey = apiKey
        this.endpoint = endpoint
    }

    fun isConfigured(): Boolean = !apiKey.isNullOrBlank()

    /**
     * Sends [screenContext] (e.g. a serialized accessibility node tree or a description of
     * what's on screen) plus the [userUtterance] Jarvis couldn't parse locally, and expects
     * back a short natural-language or structured-JSON instruction describing what to do.
     *
     * Currently a stub: returns [LlmResult.Failure] with a clear "not configured" message
     * until [configure] has been called with a real key. This keeps the rest of the app
     * (and the build) fully functional with zero external dependencies out of the box.
     */
    suspend fun reasonAboutScreen(
        userUtterance: String,
        screenContext: String
    ): LlmResult = withContext(Dispatchers.IO) {
        val key = apiKey
        if (key.isNullOrBlank()) {
            return@withContext LlmResult.Failure(
                "LLM reasoning not configured — call LlmApiClient.configure(apiKey) to enable " +
                    "Gemini/Claude-powered fallback for: \"$userUtterance\""
            )
        }

        try {
            // NOTE: this body shape matches neither provider exactly — it's a placeholder.
            // Swap in the real Gemini `contents[]` schema or Claude `messages[]` schema here.
            val json = """
                {
                  "prompt": ${escapeJson(userUtterance)},
                  "context": ${escapeJson(screenContext)}
                }
            """.trimIndent()

            val request = Request.Builder()
                .url(endpoint)
                .addHeader("Authorization", "Bearer $key")
                .addHeader("Content-Type", "application/json")
                .post(json.toRequestBody("application/json".toMediaType()))
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext LlmResult.Failure("LLM call failed: HTTP ${response.code}")
                }
                val body = response.body?.string().orEmpty()
                LlmResult.Success(body)
            }
        } catch (e: Exception) {
            LlmResult.Failure("LLM call threw: ${e.message}")
        }
    }

    private fun escapeJson(s: String): String {
        val escaped = s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n")
        return "\"$escaped\""
    }
}
