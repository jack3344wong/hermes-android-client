package com.personalhub.hermesclient.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Secure storage for the server base URL and the Bearer API key.
 * Backed by EncryptedSharedPreferences (Android Keystore, AES256).
 * The key is never logged or written to plain storage.
 */
class HermesConfig(context: Context) {

    private val masterKey = MasterKey.Builder(context)
        .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
        .build()

    private val prefs: SharedPreferences = EncryptedSharedPreferences.create(
        context,
        "hermes_secure_prefs",
        masterKey,
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )

    var selectedProfile: String
        get() = prefs.getString("server_profile", "").orEmpty()
        set(value) = prefs.edit().putString("server_profile", value).apply()

    internal val encryptedStore get() = prefs

    var baseUrl: String
        get() = prefs.getString(KEY_URL, "") ?: ""
        set(value) = prefs.edit().putString(KEY_URL, value.trim()).apply()

    var apiKey: String
        get() = prefs.getString(KEY_KEY, "") ?: ""
        set(value) = prefs.edit().putString(KEY_KEY, value.trim()).apply()

    /** Dashboard (8443) basic-auth username. Configured by the user. */
    var dashUser: String
        get() = prefs.getString(KEY_DASH_USER, "") ?: ""
        set(value) = prefs.edit().putString(KEY_DASH_USER, value.trim()).apply()

    /** Dashboard (8443) basic-auth password — the one set during dashboard setup. */
    var dashPass: String
        get() = prefs.getString(KEY_DASH_PASS, "") ?: ""
        set(value) = prefs.edit().putString(KEY_DASH_PASS, value).apply()

    /**
     * Save the username together with any newly typed password, then read both back.
     * The password field is allowed to be empty: an empty input keeps the stored password,
     * so a user who only edits other fields never overwrites the credential with a blank value.
     * Returns false when the encrypted store did not return what was just written.
     */
    suspend fun saveDashboardCredentials(username: String, passwordInput: String): Boolean =
        withContext(Dispatchers.IO) {
            val user = username.trim()
            val editor = prefs.edit().putString(KEY_DASH_USER, user)
            if (passwordInput.isNotEmpty()) editor.putString(KEY_DASH_PASS, passwordInput)
            editor.commit() && dashUser == user && (passwordInput.isEmpty() || dashPass == passwordInput)
        }

    var dashboardUrl: String
        get() = prefs.getString("dash_url", "").orEmpty()
        set(value) = prefs.edit().putString("dash_url", value.trim()).apply()

    var wireguardIp: String
        get() = prefs.getString("wg_ip", "").orEmpty()
        set(value) = prefs.edit().putString("wg_ip", value.trim()).apply()

    val isConfigured: Boolean
        get() = apiKey.isNotBlank() && baseUrl.isNotBlank()

    /**
     * 局域网直连开关：true = 把服务器域名解析到内网 IP，走局域网，
     * false 使用系统 DNS 或用户填写的 VPN 地址。
     */
    var lanMode: Boolean
        get() = prefs.getBoolean(KEY_LAN_MODE, false)
        set(value) = prefs.edit().putBoolean(KEY_LAN_MODE, value).apply()

    /** 服务器的内网 IP，仅在 [lanMode] 打开时用于替换域名解析。 */
    var lanIp: String
        get() = prefs.getString(KEY_LAN_IP, "") ?: ""
        set(value) = prefs.edit().putString(KEY_LAN_IP, value.trim()).apply()

    /** [baseUrl] 里的主机名；局域网模式只对这个域名做解析替换，其它请求不受影响。 */
    val serverHost: String
        get() = try { java.net.URI(baseUrl).host ?: "" } catch (e: Exception) { "" }

    val isDashConfigured: Boolean
        get() = dashUser.isNotBlank() && dashPass.isNotBlank() && dashboardUrl.isNotBlank()

    companion object {
        private const val KEY_URL = "base_url"
        private const val KEY_KEY = "api_key"
        private const val KEY_DASH_USER = "dash_user"
        private const val KEY_DASH_PASS = "dash_pass"
        private const val KEY_LAN_MODE = "lan_mode"
        private const val KEY_LAN_IP = "lan_ip"
    }
}
