package com.personalhub.hermesclient.ui.chat

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.personalhub.hermesclient.data.ChatMessageReq
import com.personalhub.hermesclient.data.DirectConnection
import com.personalhub.hermesclient.data.HermesApi
import com.personalhub.hermesclient.data.HermesConfig
import com.personalhub.hermesclient.data.StreamEvent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.json.JSONArray

class DirectViewModel(app: Application) : AndroidViewModel(app) {
    private val config = HermesConfig(app)
    private val prefs = config.encryptedStore
    private val api = HermesApi(config)
    private var job: Job? = null
    var connection by mutableStateOf(prefs.getString("direct.url", null)?.let {
        DirectConnection(it, prefs.getString("direct.model", "").orEmpty(), prefs.getString("direct.key", "").orEmpty())
    })
        private set
    var active by mutableStateOf(connection != null && prefs.getBoolean("direct.active", false))
        private set
    var draft by mutableStateOf("")
    private var nextId = 0L
    private fun message(role: String, text: String, streaming: Boolean = false, error: String? = null) =
        MessageUi(nextId++, role, text, "", emptyList(), streaming, error)

    var messages by mutableStateOf(restore())
        private set
    val busy get() = messages.lastOrNull()?.streaming == true

    private fun restore(): List<MessageUi> {
        val rows = JSONArray(prefs.getString("direct.history", "[]"))
        return List(rows.length()) { index ->
            val row = rows.getJSONArray(index)
            message(row.getString(0), row.getString(1), error = row.optString(2).ifEmpty { null })
        }
    }

    fun useServer() {
        active = false
        prefs.edit().putBoolean("direct.active", false).apply()
    }

    fun useDirect(value: DirectConnection) {
        check(!busy)
        val edit = prefs.edit()
        if (connection?.endpoint != value.endpoint || connection?.key != value.key) {
            messages = emptyList()
            nextId = 0L
            draft = ""
            edit.remove("direct.history")
        }
        connection = value
        active = true
        edit.putString("direct.url", value.endpoint).putString("direct.model", value.model)
            .putString("direct.key", value.key).putBoolean("direct.active", true).apply()
    }

    fun clear(forget: Boolean = false) {
        if (busy) return
        messages = emptyList()
        nextId = 0L
        draft = ""
        val edit = prefs.edit().remove("direct.history")
        if (forget) {
            connection = null
            active = false
            edit.remove("direct.url").remove("direct.model").remove("direct.key").remove("direct.active")
        }
        edit.apply()
    }

    fun stop() {
        job?.cancel()
        if (busy) finish("已停止")
    }

    private fun finish(error: String?) {
        val last = messages.last()
        messages = messages.dropLast(1) + last.copy(streaming = false, error = error)
        val rows = JSONArray()
        messages.forEach { rows.put(JSONArray(listOf(it.role, it.text, it.error.orEmpty()))) }
        prefs.edit().putString("direct.history", rows.toString()).apply()
    }

    fun send() {
        val agent = connection ?: return
        val question = draft.trim()
        if (busy || question.isEmpty()) return
        val context = messages.chunked(2).filter { it.size == 2 && it.last().error == null }
            .flatten().map { ChatMessageReq(it.role, it.text) } + ChatMessageReq("user", question)
        draft = ""
        val user = message("user", question)
        val reply = message("assistant", "", streaming = true)
        messages = messages + user + reply
        job = viewModelScope.launch {
            var failure: String? = null
            try {
                api.streamChat(context, agent = agent).collect { event ->
                    if (messages.lastOrNull()?.id != reply.id || !busy) return@collect
                    val last = messages.last()
                    when (event) {
                        is StreamEvent.Content -> messages = messages.dropLast(1) + last.copy(text = last.text + event.text)
                        is StreamEvent.Error -> failure = event.message
                        else -> Unit
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                failure = "无法完成请求，请检查连接与模型配置"
            }
            if (messages.lastOrNull()?.id == reply.id && busy) {
                finish(failure ?: if (messages.last().text.isBlank()) "服务未返回文本" else null)
            }
        }
    }
}
