package com.personalhub.hermesclient.data

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.CookieJar
import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

internal class GatewayRpcException(val method: String, error: JSONObject?) :
    IllegalStateException("$method 错误: ${error?.optString("message").orEmpty()}") {
    val code = error?.optInt("code") ?: 0
    val reason = error?.optJSONObject("data")?.optString("reason").orEmpty()
        .ifBlank { error?.optString("message").orEmpty() }
}

/**
 * Minimal client for the Hermes gateway JSON-RPC WebSocket (/api/ws).
 *
 * Wire protocol (identical to the desktop): newline-free JSON frames both ways —
 * request `{"jsonrpc":"2.0","id","method","params"}`, response `{"jsonrpc":"2.0","id","result"|"error"}`,
 * events `{"type","session_id","seq","payload"}`.
 *
 * IMPORTANT: approval and clarify prompts travel as *canonical events*
 * (``approval.request`` / ``clarify.request``, event ``type`` field) on the gateway
 * WebSocket, NOT as server->client JSON-RPC request frames.  The server publishes them
 * through ``PendingControls.publish()`` and the gateway delivers them on the subscribed
 * session-event stream; they do NOT require a ``client.capabilities`` advertisement.
 * A socket relayed through ``OldPromptWire`` translates them only for older clients
 * that have marked themselves old; a current client receives every event unchanged.
 *
 * The ``approval.request`` / ``clarify.request`` events are handled in ChatViewModel's
 * ``publishEvent``, which opens the existing InteractionPrompt card, and the user answers
 * through ``approval.respond`` / ``clarify.respond`` RPCs.
 */
class GatewayApi(val base: String, cookieJar: CookieJar, dns: Dns = Dns.SYSTEM, private val profile: String = "") {

    private val client = OkHttpClient.Builder()
        .cookieJar(cookieJar)
        .followRedirects(false)
        .dns(dns)
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(15, TimeUnit.SECONDS)
        .build()

    private var ws: WebSocket? = null
    private val idSeq = AtomicLong(1)
    private val pending = ConcurrentHashMap<String, CompletableDeferred<JSONObject>>()
    private val _events = MutableSharedFlow<JSONObject>(extraBufferCapacity = 2048)
    val events: SharedFlow<JSONObject> = _events
    private val closed = CompletableDeferred<String>()
    val disconnected: Deferred<String> get() = closed
    val isConnected: Boolean get() = ws != null && !closed.isCompleted

    /** Open this connection with a single-use ticket. */
    suspend fun connect(ticket: String): String? {
        val url = (base.trimEnd('/') + "/api/ws").toHttpUrl().newBuilder()
            .addQueryParameter("ticket", ticket)
            .build()
        val req = Request.Builder().url(url).build()
        val opened = CompletableDeferred<Boolean>()
        val socket = client.newWebSocket(req, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                opened.complete(true)
            }

            override fun onMessage(webSocket: WebSocket, text: String) = handleFrame(webSocket, text)

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                val message = response?.let { "Dashboard WebSocket 连接失败（HTTP ${it.code}）" }
                    ?: "Dashboard WebSocket 连接中断（${t.javaClass.simpleName}）"
                markClosed(message)
                opened.complete(false)
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
                markClosed("Dashboard WebSocket 已关闭（$code）")
                opened.complete(false)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                markClosed("Dashboard WebSocket 已关闭（$code）")
                opened.complete(false)
            }
        })
        return try {
            when (withTimeoutOrNull(15_000) { opened.await() }) {
                null -> return "Dashboard WebSocket 连接超时"
                false -> return closed.await()
                true -> if (closed.isCompleted) return closed.await()
            }
            ws = socket
            null
        } finally {
            if (ws !== socket) socket.cancel()
        }
    }

    private fun markClosed(msg: String) {
        closed.complete(msg)
        pending.values.forEach { it.completeExceptionally(IllegalStateException(msg)) }
    }

    private fun handleFrame(socket: WebSocket, text: String) {
        val json = try { JSONObject(text) } catch (e: Exception) { return }
        val id = json.optString("id")
        if (id.isNotEmpty() && (json.has("result") || json.has("error"))) {
            pending.remove(id)?.complete(json)
            return
        }
        val method = json.optString("method")
        if (method == "event") {
            // JSON-RPC notification `{method:"event", params:{type, session_id, payload}}`.
            json.optJSONObject("params")?.let { publishEvent(socket, it) }
            return
        }
        if (method.isNotEmpty()) {
            // Server→client request (approval/clarify/sudo). We did not advertise support, so
            // answer -32601 defensively; the server treats it as an immediate fail-closed answer.
            if (id.isNotEmpty()) {
                val err = JSONObject().apply {
                    put("jsonrpc", "2.0"); put("id", id)
                    put("error", JSONObject().apply { put("code", -32601); put("message", "unsupported") })
                }
                socket.send(err.toString())
            }
            return
        }
        // Bare event (some transports) with top-level type.
        if (json.optString("type").isNotEmpty()) publishEvent(socket, json)
    }

    private fun publishEvent(socket: WebSocket, event: JSONObject) {
        val owner = event.textOrEmpty("profile")
        if (profile.isNotBlank() && owner.isNotBlank() && owner != profile) return
        if (!_events.tryEmit(event)) {
            markClosed("实时事件缓冲已满，正在补读服务器状态")
            socket.cancel()
        }
    }

    suspend fun request(method: String, params: JSONObject = JSONObject(), timeoutMs: Long = 60_000): JSONObject {
        val id = "a" + idSeq.getAndIncrement()
        val d = CompletableDeferred<JSONObject>()
        pending[id] = d
        val res = try {
            check(!closed.isCompleted) { "WS 已关闭" }
            val socket = ws ?: throw IllegalStateException("WS 未连接")
            val routed = if (profile.isBlank() || method.startsWith("profiles.")) params else JSONObject(params.toString()).put("profile", profile)
            val frame = JSONObject().apply {
                put("jsonrpc", "2.0"); put("id", id); put("method", method); put("params", routed)
            }
            if (!socket.send(frame.toString())) throw IllegalStateException("WS 发送失败")
            withTimeout(timeoutMs) { d.await() }
        } catch (e: TimeoutCancellationException) {
            throw IllegalStateException("$method 响应超时", e)
        } finally {
            pending.remove(id)
        }
        if (res.has("error")) {
            throw GatewayRpcException(method, res.optJSONObject("error"))
        }
        return res.optJSONObject("result") ?: JSONObject()
    }

    fun close() {
        ws?.close(1000, null)
        ws = null
        markClosed("WS 已关闭")
    }
}
