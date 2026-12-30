package com.voicepilot

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

enum class BrainAction {
    TAP_NODE, TYPE_TEXT, SWIPE, BACK, DONE, UNKNOWN
}

data class BrainResponse(
    val action: BrainAction = BrainAction.UNKNOWN,
    val index: Int = -1,
    val text: String? = null,
    val direction: String? = null
)

/**
 * Sends the user goal plus the current accessibility node list to an LLM (NVIDIA NIM or OpenRouter)
 * and parses a strict JSON action response.
 */
class BrainClient(
    private val okHttpClient: OkHttpClient,
    private val apiKey: String,
    private val model: String,
    private val baseUrl: String, // e.g. "https://integrate.api.nvidia.com/v1" or "https://openrouter.ai/api/v1"
    private val accessibilityService: PilotAccessibilityService?
) {

    private val JSON = "application/json; charset=utf-8".toMediaType()

    /**
     * Sends [goal] to the LLM along with [PilotAccessibilityService.getNodeListString()]
     * and returns a structured [BrainResponse].
     */
    suspend fun sendGoal(goal: String): BrainResponse {
        val nodeList = accessibilityService?.getNodeListString() ?: ""
        val prompt = buildPrompt(goal, nodeList)
        val body = buildRequestBody(prompt)

        val request = Request.Builder()
            .url("$baseUrl/chat/completions")
            .header("Authorization", "Bearer $apiKey")
            .header("Content-Type", "application/json")
            .post(body)
            .build()

        return withContext(Dispatchers.IO) {
            val response = okHttpClient.newCall(request).execute()
            val responseBody = response.body?.string() ?: ""
            parseResponse(responseBody)
        }
    }

    private fun buildPrompt(goal: String, nodeList: String): String {
        return """
            You are a UI automation agent. Output ONLY a strict JSON object with no extra text.
            Available actions:
            - tap_node: {"action":"tap_node","index":<number>}
            - type_text: {"action":"type_text","index":<number>,"text":"<string>"}
            - swipe: {"action":"swipe","direction":"<up|down|left|right>"}
            - back: {"action":"back"}
            - done: {"action":"done"}

            Current goal: $goal

            Accessible nodes (index, label, center coordinates):
            $nodeList

            Respond with exactly one JSON object:
        """.trimIndent()
    }

    private fun buildRequestBody(prompt: String): RequestBody {
        val json = JSONObject()
        json.put("model", model)
        json.put("messages", JSONArray().put(
            JSONObject().put("role", "user").put("content", prompt)
        ))
        json.put("temperature", 0.1)
        json.put("max_tokens", 600)
        return json.toString().toRequestBody(JSON)
    }

    private fun parseResponse(body: String): BrainResponse {
        val content = try {
            JSONObject(body)
                .getJSONArray("choices")
                .getJSONObject(0)
                .getJSONObject("message")
                .getString("content")
        } catch (e: Exception) {
            return BrainResponse(action = BrainAction.UNKNOWN)
        }
        val jsonStr = extractJsonObject(content)
        return try {
            val obj = JSONObject(jsonStr)
            val action = when (obj.optString("action", "").lowercase()) {
                "tap_node" -> BrainAction.TAP_NODE
                "type_text" -> BrainAction.TYPE_TEXT
                "swipe" -> BrainAction.SWIPE
                "back" -> BrainAction.BACK
                "done" -> BrainAction.DONE
                else -> BrainAction.UNKNOWN
            }
            BrainResponse(
                action = action,
                index = obj.optInt("index", -1),
                text = if (obj.has("text") && !obj.isNull("text")) obj.optString("text") else null,
                direction = if (obj.has("direction") && !obj.isNull("direction")) obj.optString("direction") else null
            )
        } catch (e: Exception) {
            BrainResponse(action = BrainAction.UNKNOWN)
        }
    }

    /** Pulls the first {...} block out of the response, stripping markdown fences if present. */
    private fun extractJsonObject(text: String): String {
        val cleaned = text.trim()
        val start = cleaned.indexOf('{')
        val end = cleaned.lastIndexOf('}')
        return if (start != -1 && end != -1 && end > start) {
            cleaned.substring(start, end + 1)
        } else {
            cleaned
        }
    }
}