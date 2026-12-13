package com.personalhub.hermesclient.data

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

class DirectConnection(val endpoint: String, val model: String, val key: String) {
    companion object {
        fun parse(base: String, model: String, input: String, previous: DirectConnection?): DirectConnection {
            val url = base.trim().trimEnd('/').removeSuffix("/chat/completions").toHttpUrlOrNull()
            require(url != null && url.isHttps && url.username.isEmpty() && url.password.isEmpty() &&
                url.query == null && url.fragment == null) { "请填写有效的 HTTPS Base URL" }
            val address = url.toString().trimEnd('/')
            val key = input.trim().ifBlank { previous?.takeIf { it.endpoint == address }?.key.orEmpty() }
            require(key.isNotEmpty() && key.all { it.code in 33..126 }) {
                "请填写 API Key，更换端点需重新输入"
            }
            require(model.isNotBlank()) { "请填写模型 ID" }
            return DirectConnection(address, model.trim(), key)
        }
    }
}
