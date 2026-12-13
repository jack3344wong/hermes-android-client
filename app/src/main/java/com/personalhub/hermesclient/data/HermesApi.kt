package com.personalhub.hermesclient.data

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class ChatMessageReq(val role: String, val content: String)

/**
 * Talks to the Hermes OpenAI-compatible API server over the tailnet.
 * Parses the SSE stream, distinguishing standard OpenAI chunks (have "choices")
 * from Hermes tool events (have "tool"/"toolCallId", no "choices").
 */
class HermesApi(private val config: HermesConfig) {

    private val client = OkHttpClient.Builder()
            .dns(LanDns(config))
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS) // streaming: no read timeout
            .followRedirects(false)
            .retryOnConnectionFailure(false)
            .build()

    private val directClient by lazy {
        client.newBuilder().dns(okhttp3.Dns.SYSTEM).followRedirects(false)
            .readTimeout(180, TimeUnit.SECONDS).build()
    }

    private val jsonMediaType = "application/json".toMediaType()

    /** Stream a chat turn. Emits [StreamEvent]s; always terminates with Done or Error. */
    fun streamChat(messages: List<ChatMessageReq>, sessionId: String? = null, agent: DirectConnection? = null): Flow<StreamEvent> = flow {
        val url = (agent?.endpoint ?: config.baseUrl).trimEnd('/') + "/chat/completions"
        val arr = JSONArray()
        messages.forEach { m ->
            arr.put(JSONObject().apply { put("role", m.role); put("content", m.content) })
        }
        val bodyJson = JSONObject().apply {
            put("model", agent?.model ?: "hermes-agent")
            put("stream", true)
            put("messages", arr)
        }
        val reqBuilder = Request.Builder()
            .url(url)
            .addHeader("Authorization", "Bearer ${agent?.key ?: config.apiKey}")
            .addHeader("Accept", "text/event-stream")
            .post(bodyJson.toString().toRequestBody(jsonMediaType))
        if (!sessionId.isNullOrBlank()) reqBuilder.addHeader("X-Hermes-Session-Id", sessionId)
        val request = reqBuilder.build()

        val call = (if (agent == null) client else directClient).newCall(request)
        coroutineScope {
            val cancelCall = launch(start = CoroutineStart.UNDISPATCHED) {
                try {
                    awaitCancellation()
                } finally {
                    call.cancel()
                }
            }
            try {
                call.execute().use { resp ->
                    if (!resp.isSuccessful) {
                        val detail = if (agent == null) resp.peekBody(200).string() else "请检查端点、密钥、模型和额度"
                        emit(StreamEvent.Error("HTTP ${resp.code}: $detail"))
                        return@coroutineScope
                    }
                    resp.header("X-Hermes-Session-Id")?.takeIf { it.isNotBlank() }?.let {
                        emit(StreamEvent.SessionId(it))
                    }
                    val source = resp.body?.source()
                    if (source == null) {
                        emit(StreamEvent.Error("空响应体"))
                        return@coroutineScope
                    }
                    var finished = false
                    while (true) {
                        val line = source.readUtf8Line() ?: break
                        if (!line.startsWith("data:")) continue
                        val payload = line.removePrefix("data:").trim()
                        if (payload.isEmpty()) continue
                        if (payload == "[DONE]") {
                            finished = true
                            break
                        }
                        val json = try { JSONObject(payload) } catch (_: org.json.JSONException) { continue }
                        val error = json.optJSONObject("error")
                        if (error != null) {
                            emit(StreamEvent.Error(if (agent == null) error.optString("message") else "模型服务返回错误，请检查配置和额度"))
                            return@coroutineScope
                        }

                        if (json.has("choices")) {
                            val choice = json.optJSONArray("choices")?.optJSONObject(0) ?: continue
                            val delta = choice.optJSONObject("delta")
                            if (delta != null) {
                                if (!delta.isNull("reasoning_content")) {
                                    emit(StreamEvent.Reasoning(delta.optString("reasoning_content")))
                                }
                                if (!delta.isNull("content")) {
                                    emit(StreamEvent.Content(delta.optString("content")))
                                }
                            }
                            when (choice.optString("finish_reason")) {
                                "stop" -> {
                                    finished = true
                                    break
                                }
                                "content_filter", "tool_calls" -> {
                                    emit(StreamEvent.Error("模型未返回完整文本"))
                                    return@coroutineScope
                                }
                                "error", "length", "cancelled" -> {
                                    emit(StreamEvent.Error(when (choice.optString("finish_reason")) {
                                        "length" -> "服务器达到本轮执行上限"
                                        "cancelled" -> "服务器已中断本轮任务"
                                        else -> "服务器执行失败"
                                    }))
                                    return@coroutineScope
                                }
                            }
                        } else if (json.has("tool") || json.has("toolCallId")) {
                            val tool = json.optString("tool")
                            val id = json.optString("toolCallId")
                            val status = json.optString("status")
                            if (status == "running") {
                                emit(StreamEvent.ToolStart(tool, json.optString("emoji"), json.optString("label"), id))
                            } else {
                                emit(StreamEvent.ToolEnd(id, status))
                            }
                        }
                    }
                    emit(if (finished) StreamEvent.Done else StreamEvent.Error("连接提前结束，服务器未确认本轮完成"))
                }
            } catch (e: java.io.IOException) {
                emit(StreamEvent.Error("网络错误: ${e.message ?: e.javaClass.simpleName}"))
            } finally {
                cancelCall.cancel()
            }
        }
    }.flowOn(Dispatchers.IO)

    /** GET /v1/models with the key. Returns null on success, or an error string. */
    suspend fun testConnection(): String? = withContext(Dispatchers.IO) {
        try {
            val url = config.baseUrl.trimEnd('/') + "/models"
            val request = Request.Builder().url(url)
                .addHeader("Authorization", "Bearer ${config.apiKey}")
                .get().build()
            val call = client.newCall(request)
            call.timeout().timeout(20, TimeUnit.SECONDS)
            call.execute().use { resp ->
                if (resp.isSuccessful) null
                else "HTTP ${resp.code} ${resp.message}"
            }
        } catch (e: Exception) {
            "连接失败: ${e.message ?: e.javaClass.simpleName}"
        }
    }
}
