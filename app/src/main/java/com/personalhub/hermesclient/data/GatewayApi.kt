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

/**
 * Minimal client for the Hermes gateway JSON-RPC WebSocket (/api/ws).
 *
 * Wire protocol (identical to the desktop): newline-free JSON frames both ways —
 * request `{"jsonrpc":"2.0","id","method","params"}`, response `{"jsonrpc":"2.0","id","result"|"error"}`,
 * events `{"type","session_id","seq","payload"}`.
 *
 * IMPORTANT: this client does NOT advertise `client.capabilities{server_requests:true}`.
 * The server therefore fails approval/clarify prompts closed IMMEDIATELY (no 300s hang):
 * dangerous tools are denied, normal tools run. Approval cards are a later stage.
 */
class GatewayApi(val base: String, cookieJar: CookieJar, dns: Dns = Dns.SYSTEM) {

    private val client = OkHttpClient.Builder()
        .cookieJar(cookieJar)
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
            json.optJSONObject("params")?.let { _events.tryEmit(it) }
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
        if (json.optString("type").isNotEmpty()) _events.tryEmit(json)
    }

    suspend fun request(method: String, params: JSONObject = JSONObject(), timeoutMs: Long = 60_000): JSONObject {
        val id = "a" + idSeq.getAndIncrement()
        val d = CompletableDeferred<JSONObject>()
        pending[id] = d
        val res = try {
            check(!closed.isCompleted) { "WS 已关闭" }
            val socket = ws ?: throw IllegalStateException("WS 未连接")
            val frame = JSONObject().apply {
                put("jsonrpc", "2.0"); put("id", id); put("method", method); put("params", params)
            }
            if (!socket.send(frame.toString())) throw IllegalStateException("WS 发送失败")
            withTimeout(timeoutMs) { d.await() }
        } catch (e: TimeoutCancellationException) {
            throw IllegalStateException("$method 响应超时", e)
        } finally {
            pending.remove(id)
        }
        if (res.has("error")) {
            val err = res.optJSONObject("error")
            throw IllegalStateException("$method 错误: ${err?.optString("message") ?: res.opt("error")}")
        }
        return res.optJSONObject("result") ?: JSONObject()
    }

    fun close() {
        ws?.close(1000, null)
        ws = null
        markClosed("WS 已关闭")
    }
}
